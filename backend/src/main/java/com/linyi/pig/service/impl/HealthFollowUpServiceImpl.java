package com.linyi.pig.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pig.entity.HealthCase;
import com.linyi.pig.entity.HealthEvent;
import com.linyi.pig.entity.vo.health.HealthCaseDetailVo;
import com.linyi.pig.entity.vo.health.HealthDecisionResultVo;
import com.linyi.pig.entity.vo.health.HealthEventPayloadVo;
import com.linyi.pig.entity.vo.health.HealthFollowUpCreateVo;
import com.linyi.pig.entity.vo.health.HealthStateVo;
import com.linyi.pig.exception.LinyiException;
import com.linyi.pig.mapper.HealthCaseMapper;
import com.linyi.pig.mapper.HealthEventMapper;
import com.linyi.pig.service.HealthCaseService;
import com.linyi.pig.service.HealthDecisionService;
import com.linyi.pig.service.HealthFollowUpService;
import com.linyi.pig.service.HealthInformationExtractionService;
import com.linyi.pig.service.RiskAssessmentService;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class HealthFollowUpServiceImpl implements HealthFollowUpService {

    private static final Pattern INCREMENTAL_AFFECTED = Pattern.compile("(?:新增|增加|又有)(?:了)?\\s*(\\d+)\\s*头[^，。；]{0,10}(?:发病|出现症状|不舒服)");
    private static final Pattern INCREMENTAL_DEATH = Pattern.compile("(?:新增|增加|又有)(?:了)?\\s*(\\d+)\\s*头[^，。；]{0,8}(?:死亡|死了)");
    private static final Pattern EXPLICIT_AFFECTED = Pattern.compile("(\\d+)\\s*头[^，。；]{0,10}(?:发病|出现症状|不舒服)");
    private static final Pattern EXPLICIT_DEATH = Pattern.compile("(\\d+)\\s*头[^，。；]{0,8}(?:死亡|死了)");

    private final HealthCaseMapper healthCaseMapper;
    private final HealthEventMapper healthEventMapper;
    private final HealthInformationExtractionService extractionService;
    private final RiskAssessmentService riskAssessmentService;
    private final HealthDecisionService healthDecisionService;
    private final HealthCaseService healthCaseService;
    private final ObjectMapper objectMapper;

    public HealthFollowUpServiceImpl(HealthCaseMapper healthCaseMapper,
                                     HealthEventMapper healthEventMapper,
                                     HealthInformationExtractionService extractionService,
                                     RiskAssessmentService riskAssessmentService,
                                     HealthDecisionService healthDecisionService,
                                     HealthCaseService healthCaseService,
                                     ObjectMapper objectMapper) {
        this.healthCaseMapper = healthCaseMapper;
        this.healthEventMapper = healthEventMapper;
        this.extractionService = extractionService;
        this.riskAssessmentService = riskAssessmentService;
        this.healthDecisionService = healthDecisionService;
        this.healthCaseService = healthCaseService;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public HealthCaseDetailVo append(HealthFollowUpCreateVo createVo) {
        validate(createVo);
        HealthCase healthCase = loadOwnedCase(createVo.getCaseId());
        HealthEvent previousEvent = loadLatestEvent(healthCase.getId());
        HealthEventPayloadVo previous = readPayload(previousEvent.getPayloadJson());
        HealthStateVo currentState = toState(healthCase, previous);
        String description = createVo.getChangeDescription().trim();
        HealthStateVo extracted = extractionService.extract(currentState, description);

        ensureRuleCounts(extracted, description);
        HealthEventPayloadVo merged = merge(previous, extracted, description);
        updateCaseBasics(healthCase, extracted);
        validateCounts(merged, healthCase.getTotalCount());

        Date now = new Date();
        HealthEvent followUp = HealthEvent.builder()
                .caseId(healthCase.getId())
                .eventType("FOLLOW_UP")
                .eventTime(now)
                .payloadJson(writePayload(merged))
                .createdAt(now)
                .build();
        if (healthEventMapper.insert(followUp) <= 0) {
            LinyiException.cast("后续健康记录保存失败");
        }

        // Both services now target the latest event. Their database writes join
        // this transaction, so an RAG/model failure rolls back the new event too.
        riskAssessmentService.assess(healthCase.getId());
        HealthDecisionResultVo decision = healthDecisionService.generate(healthCase.getId());
        healthCaseMapper.update(null, new LambdaUpdateWrapper<HealthCase>()
                .eq(HealthCase::getId, healthCase.getId())
                .eq(HealthCase::getUserId, currentUserId())
                .set(HealthCase::getLatestSummary, decision.getHealthSummary())
                .set(HealthCase::getUpdatedAt, decision.getGeneratedAt()));
        return healthCaseService.getMyCaseDetail(healthCase.getId());
    }

    private HealthEventPayloadVo merge(HealthEventPayloadVo previous, HealthStateVo extracted,
                                       String description) {
        Integer oldAffected = previous.getAffectedCount();
        Integer oldDeath = previous.getDeathCount();
        Integer affected = mergeCount(oldAffected, extracted.getAffectedCount(), description, INCREMENTAL_AFFECTED);
        Integer death = mergeCount(oldDeath, extracted.getDeathCount(), description, INCREMENTAL_DEATH);
        return HealthEventPayloadVo.builder()
                .affectedCount(affected)
                .deathCount(death)
                .temperature(valueOrPrevious(extracted.getTemperature(), previous.getTemperature()))
                .feedIntakeChange(valueOrPrevious(extracted.getAppetiteChange(), previous.getFeedIntakeChange()))
                .vomiting(valueOrPrevious(extracted.getVomiting(), previous.getVomiting()))
                .medication(valueOrPrevious(extracted.getMedicationHistory(), previous.getMedication()))
                .symptomDescription(appendDescription(previous.getSymptomDescription(), description))
                .symptomDuration(valueOrPrevious(extracted.getDuration(), previous.getSymptomDuration()))
                .additionalInfo(previous.getAdditionalInfo())
                .diarrhea(valueOrPrevious(extracted.getDiarrhea(), previous.getDiarrhea()))
                .respiratorySymptoms(valueOrPrevious(extracted.getRespiratorySymptoms(), previous.getRespiratorySymptoms()))
                .neurologicalSymptoms(valueOrPrevious(extracted.getNeurologicalSymptoms(), previous.getNeurologicalSymptoms()))
                .otherSymptoms(mergeSymptoms(previous.getOtherSymptoms(), extracted.getOtherSymptoms()))
                .followUpRound(previous.getFollowUpRound())
                .informationCollectionCompleted(previous.getInformationCollectionCompleted())
                .followUpAnswers(previous.getFollowUpAnswers())
                .changeDescription(description)
                .affectedCountChange(difference(affected, oldAffected))
                .deathCountChange(difference(death, oldDeath))
                .build();
    }

    private Integer mergeCount(Integer previous, Integer extracted, String text, Pattern incrementalPattern) {
        if (extracted == null) return previous;
        if (incrementalPattern.matcher(text).find()) return safe(previous) + extracted;
        return extracted;
    }

    private void ensureRuleCounts(HealthStateVo extracted, String text) {
        Integer affectedIncrement = firstNumber(INCREMENTAL_AFFECTED, text);
        Integer deathIncrement = firstNumber(INCREMENTAL_DEATH, text);
        if (affectedIncrement != null) {
            // Increment semantics come from the user's exact words, never from a
            // model-calculated cumulative value.
            extracted.setAffectedCount(affectedIncrement);
        } else if (extracted.getAffectedCount() == null) {
            extracted.setAffectedCount(firstNumber(EXPLICIT_AFFECTED, text));
        }
        if (deathIncrement != null) {
            extracted.setDeathCount(deathIncrement);
        } else if (extracted.getDeathCount() == null) {
            extracted.setDeathCount(firstNumber(EXPLICIT_DEATH, text));
        }
        String compact = text.replaceAll("\\s+", "");
        if (extracted.getDeathCount() == null && containsAny(compact, "没有死亡", "无死亡", "未出现死亡", "0头死亡")) {
            extracted.setDeathCount(0);
        }
    }

    private void updateCaseBasics(HealthCase healthCase, HealthStateVo extracted) {
        boolean changed = false;
        if (extracted.getTotalCount() != null) {
            healthCase.setTotalCount(extracted.getTotalCount());
            changed = true;
        }
        if (StringUtils.isNotBlank(extracted.getAgeStage())) {
            healthCase.setAgeStage(extracted.getAgeStage());
            changed = true;
        }
        if (changed) {
            healthCaseMapper.updateById(healthCase);
        }
    }

    private void validateCounts(HealthEventPayloadVo payload, Integer totalCount) {
        if (totalCount == null || totalCount < 0) LinyiException.cast("存栏数量无效");
        if (payload.getAffectedCount() != null
                && (payload.getAffectedCount() < 0 || payload.getAffectedCount() > totalCount)) {
            LinyiException.cast("合并后的发病数量不能小于 0 或大于存栏数量");
        }
        if (payload.getDeathCount() != null
                && (payload.getDeathCount() < 0 || payload.getDeathCount() > totalCount)) {
            LinyiException.cast("合并后的死亡数量不能小于 0 或大于存栏数量");
        }
    }

    private HealthCase loadOwnedCase(Long caseId) {
        HealthCase healthCase = healthCaseMapper.selectOne(new LambdaQueryWrapper<HealthCase>()
                .eq(HealthCase::getId, caseId)
                .eq(HealthCase::getUserId, currentUserId()));
        if (healthCase == null) LinyiException.cast("健康病例不存在或无权访问");
        return healthCase;
    }

    private HealthEvent loadLatestEvent(Long caseId) {
        HealthEvent event = healthEventMapper.selectOne(new LambdaQueryWrapper<HealthEvent>()
                .eq(HealthEvent::getCaseId, caseId)
                .orderByDesc(HealthEvent::getEventTime)
                .orderByDesc(HealthEvent::getId)
                .last("LIMIT 1"));
        if (event == null) LinyiException.cast("健康病例缺少健康事件");
        return event;
    }

    private HealthStateVo toState(HealthCase healthCase, HealthEventPayloadVo payload) {
        return HealthStateVo.builder()
                .ageStage(healthCase.getAgeStage()).totalCount(healthCase.getTotalCount())
                .affectedCount(payload.getAffectedCount()).deathCount(payload.getDeathCount())
                .temperature(payload.getTemperature()).appetiteChange(payload.getFeedIntakeChange())
                .diarrhea(payload.getDiarrhea()).vomiting(payload.getVomiting())
                .respiratorySymptoms(payload.getRespiratorySymptoms())
                .neurologicalSymptoms(payload.getNeurologicalSymptoms())
                .duration(payload.getSymptomDuration()).medicationHistory(payload.getMedication())
                .otherSymptoms(payload.getOtherSymptoms()).build();
    }

    private void validate(HealthFollowUpCreateVo createVo) {
        if (createVo == null || createVo.getCaseId() == null) LinyiException.cast("病例 ID 不能为空");
        if (StringUtils.isBlank(createVo.getChangeDescription())) LinyiException.cast("本次病情变化不能为空");
        if (createVo.getChangeDescription().trim().length() > 2000) LinyiException.cast("本次病情变化不能超过 2000 字");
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
            throw new LinyiException("后续健康记录序列化失败");
        }
    }

    private Integer currentUserId() {
        return Integer.valueOf(StpUtil.getLoginId().toString());
    }

    private Integer firstNumber(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? Integer.valueOf(matcher.group(1)) : null;
    }

    private int safe(Integer value) {
        return value == null ? 0 : value;
    }

    private Integer difference(Integer current, Integer previous) {
        return current == null ? null : current - safe(previous);
    }

    private <T> T valueOrPrevious(T value, T previous) {
        return value == null ? previous : value;
    }

    private String appendDescription(String previous, String current) {
        return StringUtils.isBlank(previous) ? current : previous + "\n随访：" + current;
    }

    private List<String> mergeSymptoms(List<String> previous, List<String> extracted) {
        LinkedHashSet<String> values = new LinkedHashSet<>();
        if (previous != null) values.addAll(previous);
        if (extracted != null) values.addAll(extracted);
        return values.isEmpty() ? null : new ArrayList<>(values);
    }

    private boolean containsAny(String value, String... candidates) {
        for (String candidate : candidates) if (value.contains(candidate)) return true;
        return false;
    }
}
