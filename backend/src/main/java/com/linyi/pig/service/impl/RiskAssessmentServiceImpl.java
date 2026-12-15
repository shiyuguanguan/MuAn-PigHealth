package com.linyi.pig.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pig.entity.HealthCase;
import com.linyi.pig.entity.HealthEvent;
import com.linyi.pig.entity.vo.health.HealthEventPayloadVo;
import com.linyi.pig.entity.vo.health.HealthStateVo;
import com.linyi.pig.entity.vo.health.RiskAssessmentResultVo;
import com.linyi.pig.exception.LinyiException;
import com.linyi.pig.mapper.HealthCaseMapper;
import com.linyi.pig.mapper.HealthEventMapper;
import com.linyi.pig.service.RiskAssessmentService;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

@Service
public class RiskAssessmentServiceImpl implements RiskAssessmentService {

    private static final BigDecimal NORMAL_TEMPERATURE_MIN = new BigDecimal("38.7");
    private static final BigDecimal NORMAL_TEMPERATURE_MAX = new BigDecimal("39.8");
    private static final String RULE_VERSION = "BATCH3_RULES_V1";
    private static final String DISCLAIMER =
            "本结果仅为基于当前录入信息的辅助分级，不是疾病诊断，也未经过临床准确率验证；出现死亡、快速恶化或无法判断时应及时由兽医核实。";

    private final HealthCaseMapper healthCaseMapper;
    private final HealthEventMapper healthEventMapper;
    private final ObjectMapper objectMapper;

    public RiskAssessmentServiceImpl(HealthCaseMapper healthCaseMapper,
                                     HealthEventMapper healthEventMapper,
                                     ObjectMapper objectMapper) {
        this.healthCaseMapper = healthCaseMapper;
        this.healthEventMapper = healthEventMapper;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RiskAssessmentResultVo assess(Long caseId) {
        CaseContext context = loadOwnedContext(caseId);
        HealthStateVo state = toState(context.healthCase(), context.payload());
        RiskAssessmentResultVo result = evaluate(caseId, state);

        context.payload().setRiskAssessment(result);
        String payloadJson = writePayload(context.payload());
        healthEventMapper.update(null, new LambdaUpdateWrapper<HealthEvent>()
                .eq(HealthEvent::getId, context.healthEvent().getId())
                .set(HealthEvent::getPayloadJson, payloadJson)
                .set(HealthEvent::getRiskLevel, result.getRiskLevel()));
        healthCaseMapper.update(null, new LambdaUpdateWrapper<HealthCase>()
                .eq(HealthCase::getId, context.healthCase().getId())
                .eq(HealthCase::getUserId, currentUserId())
                .set(HealthCase::getCurrentRiskLevel, result.getRiskLevel())
                .set(HealthCase::getUpdatedAt, result.getAssessedAt()));
        return result;
    }

    private RiskAssessmentResultVo evaluate(Long caseId, HealthStateVo state) {
        List<String> missingFields = collectMissingFields(state);
        List<String> evidence = collectEvidence(state);
        List<String> reasons = new ArrayList<>();
        Date assessedAt = new Date();

        if (!hasUsablePopulationData(state)) {
            reasons.add("缺少可用的存栏、发病或死亡数据，无法进行基础比例判断。");
            return insufficient(caseId, reasons, evidence, missingFields, assessedAt);
        }

        int abnormalCount = abnormalSignalCount(state);
        if (abnormalCount == 0 && !canConfirmGreen(state)) {
            reasons.add("当前未见明确异常，但关键症状或体温仍未确认，不能将缺失值视为正常。");
            return insufficient(caseId, reasons, evidence, missingFields, assessedAt);
        }

        String level;
        if (canConfirmGreen(state)) {
            level = "GREEN";
            reasons.add("已确认的核心数据中未见发病、死亡、体温超出参考范围或已确认的主要症状。");
        } else if (isRed(state)) {
            level = "RED";
            addAbnormalReasons(state, reasons);
            reasons.add("死亡与群体过半发病、神经或呼吸异常同时出现，命中项目内紧急人工核实条件。");
        } else if (isOrange(state, abnormalCount)) {
            level = "ORANGE";
            addAbnormalReasons(state, reasons);
            reasons.add("存在死亡、群体过半发病、神经症状或多个异常信号并存，需要优先人工复核。");
        } else {
            level = "YELLOW";
            addAbnormalReasons(state, reasons);
            reasons.add("已确认至少一项异常，但未命中更高级别的组合条件。");
        }

        return RiskAssessmentResultVo.builder()
                .caseId(caseId)
                .assessmentStatus("ASSESSED")
                .riskLevel(level)
                .reasons(reasons)
                .mainEvidence(evidence)
                .missingFields(missingFields)
                .message(missingFields.isEmpty()
                        ? "已按当前信息完成规则分级。"
                        : "已完成辅助分级，但仍有重要信息缺失，建议补充或人工核实。")
                .ruleVersion(RULE_VERSION)
                .disclaimer(DISCLAIMER)
                .assessedAt(assessedAt)
                .build();
    }

    private RiskAssessmentResultVo insufficient(Long caseId, List<String> reasons, List<String> evidence,
                                                List<String> missingFields, Date assessedAt) {
        return RiskAssessmentResultVo.builder()
                .caseId(caseId)
                .assessmentStatus("INSUFFICIENT")
                .riskLevel(null)
                .reasons(reasons)
                .mainEvidence(evidence)
                .missingFields(missingFields)
                .message("信息不足，需补充或人工核实；当前不强行判定为绿色。")
                .ruleVersion(RULE_VERSION)
                .disclaimer(DISCLAIMER)
                .assessedAt(assessedAt)
                .build();
    }

    private boolean hasUsablePopulationData(HealthStateVo state) {
        return state.getTotalCount() != null && state.getTotalCount() > 0
                && state.getAffectedCount() != null && state.getAffectedCount() >= 0
                && state.getAffectedCount() <= state.getTotalCount()
                && state.getDeathCount() != null && state.getDeathCount() >= 0
                && state.getDeathCount() <= state.getTotalCount();
    }

    private boolean canConfirmGreen(HealthStateVo state) {
        return state.getAffectedCount() == 0
                && state.getDeathCount() == 0
                && isTemperatureNormal(state.getTemperature())
                && Boolean.FALSE.equals(state.getDiarrhea())
                && Boolean.FALSE.equals(state.getVomiting())
                && Boolean.FALSE.equals(state.getRespiratorySymptoms())
                && Boolean.FALSE.equals(state.getNeurologicalSymptoms())
                && "无明显变化".equals(state.getAppetiteChange());
    }

    private boolean isRed(HealthStateVo state) {
        if (state.getDeathCount() <= 0) return false;
        return isMajorityAffected(state)
                || Boolean.TRUE.equals(state.getNeurologicalSymptoms())
                || Boolean.TRUE.equals(state.getRespiratorySymptoms());
    }

    private boolean isOrange(HealthStateVo state, int abnormalCount) {
        return state.getDeathCount() > 0
                || isMajorityAffected(state)
                || Boolean.TRUE.equals(state.getNeurologicalSymptoms())
                || abnormalCount >= 3;
    }

    private boolean isMajorityAffected(HealthStateVo state) {
        return state.getAffectedCount() > 0
                && (long) state.getAffectedCount() * 2 >= state.getTotalCount();
    }

    private int abnormalSignalCount(HealthStateVo state) {
        int count = 0;
        if (state.getAffectedCount() != null && state.getAffectedCount() > 0) count++;
        if (state.getDeathCount() != null && state.getDeathCount() > 0) count++;
        if (isTemperatureAbnormal(state.getTemperature())) count++;
        if (Boolean.TRUE.equals(state.getDiarrhea())) count++;
        if (Boolean.TRUE.equals(state.getVomiting())) count++;
        if (Boolean.TRUE.equals(state.getRespiratorySymptoms())) count++;
        if (Boolean.TRUE.equals(state.getNeurologicalSymptoms())) count++;
        if (StringUtils.isNotBlank(state.getAppetiteChange())
                && !"无明显变化".equals(state.getAppetiteChange())) count++;
        return count;
    }

    private void addAbnormalReasons(HealthStateVo state, List<String> reasons) {
        if (state.getAffectedCount() != null && state.getAffectedCount() > 0) {
            reasons.add("当前有 " + state.getAffectedCount() + " 头发病，占存栏 " + ratioText(state.getAffectedCount(), state.getTotalCount()) + "。");
        }
        if (state.getDeathCount() != null && state.getDeathCount() > 0) {
            reasons.add("已确认死亡 " + state.getDeathCount() + " 头。");
        }
        if (isTemperatureAbnormal(state.getTemperature())) {
            reasons.add("体温 " + state.getTemperature() + "℃ 超出猪静息直肠温度参考范围 38.7–39.8℃。");
        }
        if (Boolean.TRUE.equals(state.getDiarrhea())) reasons.add("已确认存在腹泻。");
        if (Boolean.TRUE.equals(state.getVomiting())) reasons.add("已确认存在呕吐。");
        if (Boolean.TRUE.equals(state.getRespiratorySymptoms())) reasons.add("已确认存在呼吸症状。");
        if (Boolean.TRUE.equals(state.getNeurologicalSymptoms())) reasons.add("已确认存在神经症状。");
        if (StringUtils.isNotBlank(state.getAppetiteChange())
                && !"无明显变化".equals(state.getAppetiteChange())) {
            reasons.add("采食变化：" + state.getAppetiteChange() + "。");
        }
    }

    private List<String> collectEvidence(HealthStateVo state) {
        List<String> evidence = new ArrayList<>();
        if (state.getTotalCount() != null) evidence.add("存栏数：" + state.getTotalCount() + " 头");
        if (state.getAffectedCount() != null) evidence.add("发病数：" + state.getAffectedCount() + " 头");
        if (state.getDeathCount() != null) evidence.add("死亡数：" + state.getDeathCount() + " 头");
        if (state.getAffectedCount() != null && state.getTotalCount() != null && state.getTotalCount() > 0) {
            evidence.add("发病占比：" + ratioText(state.getAffectedCount(), state.getTotalCount()));
        }
        if (state.getTemperature() != null) evidence.add("体温：" + state.getTemperature() + "℃");
        if (state.getAppetiteChange() != null) evidence.add("采食变化：" + state.getAppetiteChange());
        addBooleanEvidence(evidence, "腹泻", state.getDiarrhea());
        addBooleanEvidence(evidence, "呕吐", state.getVomiting());
        addBooleanEvidence(evidence, "呼吸症状", state.getRespiratorySymptoms());
        addBooleanEvidence(evidence, "神经症状", state.getNeurologicalSymptoms());
        if (StringUtils.isNotBlank(state.getDuration())) evidence.add("持续时间：" + state.getDuration());
        return evidence;
    }

    private List<String> collectMissingFields(HealthStateVo state) {
        List<String> missing = new ArrayList<>();
        if (state.getTotalCount() == null || state.getTotalCount() <= 0) missing.add("有效存栏数");
        if (state.getAffectedCount() == null) missing.add("发病数量");
        if (state.getDeathCount() == null) missing.add("死亡数量");
        if (state.getTemperature() == null) missing.add("体温");
        if (state.getAppetiteChange() == null) missing.add("采食变化");
        if (state.getDiarrhea() == null) missing.add("是否腹泻");
        if (state.getVomiting() == null) missing.add("是否呕吐");
        if (state.getRespiratorySymptoms() == null) missing.add("是否存在呼吸症状");
        if (state.getNeurologicalSymptoms() == null) missing.add("是否存在神经症状");
        if (StringUtils.isBlank(state.getDuration())) missing.add("症状持续时间");
        return missing;
    }

    private void addBooleanEvidence(List<String> evidence, String label, Boolean value) {
        if (value != null) evidence.add(label + "：" + (value ? "是" : "否"));
    }

    private boolean isTemperatureNormal(BigDecimal temperature) {
        return temperature != null
                && temperature.compareTo(NORMAL_TEMPERATURE_MIN) >= 0
                && temperature.compareTo(NORMAL_TEMPERATURE_MAX) <= 0;
    }

    private boolean isTemperatureAbnormal(BigDecimal temperature) {
        return temperature != null && !isTemperatureNormal(temperature);
    }

    private String ratioText(int value, int total) {
        return BigDecimal.valueOf(value)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(total), 1, RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString() + "%";
    }

    private CaseContext loadOwnedContext(Long caseId) {
        if (caseId == null) LinyiException.cast("病例 ID 不能为空");
        HealthCase healthCase = healthCaseMapper.selectOne(new LambdaQueryWrapper<HealthCase>()
                .eq(HealthCase::getId, caseId)
                .eq(HealthCase::getUserId, currentUserId()));
        if (healthCase == null) LinyiException.cast("健康病例不存在或无权访问");
        HealthEvent healthEvent = healthEventMapper.selectOne(new LambdaQueryWrapper<HealthEvent>()
                .eq(HealthEvent::getCaseId, caseId)
                .orderByDesc(HealthEvent::getEventTime)
                .orderByDesc(HealthEvent::getId)
                .last("LIMIT 1"));
        if (healthEvent == null) LinyiException.cast("健康病例缺少健康事件");
        return new CaseContext(healthCase, healthEvent, readPayload(healthEvent.getPayloadJson()));
    }

    private HealthStateVo toState(HealthCase healthCase, HealthEventPayloadVo payload) {
        return HealthStateVo.builder()
                .ageStage(healthCase.getAgeStage())
                .totalCount(healthCase.getTotalCount())
                .affectedCount(payload.getAffectedCount())
                .deathCount(payload.getDeathCount())
                .temperature(payload.getTemperature())
                .appetiteChange(payload.getFeedIntakeChange())
                .diarrhea(payload.getDiarrhea())
                .vomiting(payload.getVomiting())
                .respiratorySymptoms(payload.getRespiratorySymptoms())
                .neurologicalSymptoms(payload.getNeurologicalSymptoms())
                .duration(payload.getSymptomDuration())
                .medicationHistory(payload.getMedication())
                .otherSymptoms(payload.getOtherSymptoms())
                .build();
    }

    private HealthEventPayloadVo readPayload(String json) {
        try {
            return objectMapper.readValue(json, HealthEventPayloadVo.class);
        } catch (JsonProcessingException exception) {
            throw new LinyiException("健康事件数据解析失败");
        }
    }

    private String writePayload(HealthEventPayloadVo payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException exception) {
            throw new LinyiException("风险评估结果序列化失败");
        }
    }

    private Integer currentUserId() {
        return Integer.valueOf(StpUtil.getLoginId().toString());
    }

    private record CaseContext(HealthCase healthCase, HealthEvent healthEvent, HealthEventPayloadVo payload) {
    }
}
