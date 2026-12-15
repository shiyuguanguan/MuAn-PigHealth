package com.linyi.pig.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pig.entity.HealthCase;
import com.linyi.pig.entity.HealthEvent;
import com.linyi.pig.entity.vo.health.HealthCaseCreateVo;
import com.linyi.pig.entity.vo.health.HealthCaseDetailVo;
import com.linyi.pig.entity.vo.health.HealthEventPayloadVo;
import com.linyi.pig.entity.vo.health.HealthEventTimelineVo;
import com.linyi.pig.exception.LinyiException;
import com.linyi.pig.mapper.HealthCaseMapper;
import com.linyi.pig.mapper.HealthEventMapper;
import com.linyi.pig.service.HealthCaseService;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;

@Service
public class HealthCaseServiceImpl extends ServiceImpl<HealthCaseMapper, HealthCase>
        implements HealthCaseService {

    private final HealthEventMapper healthEventMapper;
    private final ObjectMapper objectMapper;

    public HealthCaseServiceImpl(HealthEventMapper healthEventMapper, ObjectMapper objectMapper) {
        this.healthEventMapper = healthEventMapper;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public HealthCaseDetailVo createInitialEvent(HealthCaseCreateVo createVo) {
        validate(createVo);

        Date now = new Date();
        Integer userId = currentUserId();
        String caseName = StringUtils.isBlank(createVo.getCaseName())
                ? createVo.getPenName().trim() + "健康病例"
                : createVo.getCaseName().trim();

        HealthCase healthCase = HealthCase.builder()
                .userId(userId)
                .caseName(caseName)
                .penName(createVo.getPenName().trim())
                .ageStage(StringUtils.trimToNull(createVo.getAgeStage()))
                .totalCount(createVo.getTotalCount())
                .status("ACTIVE")
                .createdAt(now)
                .updatedAt(now)
                .build();
        if (!this.save(healthCase)) {
            LinyiException.cast("健康病例保存失败");
        }

        HealthEventPayloadVo payload = HealthEventPayloadVo.builder()
                .affectedCount(createVo.getAffectedCount())
                .deathCount(createVo.getDeathCount())
                .temperature(createVo.getTemperature())
                .feedIntakeChange(StringUtils.trimToNull(createVo.getFeedIntakeChange()))
                .vomiting(createVo.getVomiting())
                .medication(StringUtils.trimToNull(createVo.getMedication()))
                .symptomDescription(createVo.getSymptomDescription().trim())
                .symptomDuration(StringUtils.trimToNull(createVo.getSymptomDuration()))
                .additionalInfo(StringUtils.trimToNull(createVo.getAdditionalInfo()))
                .followUpRound(0)
                .informationCollectionCompleted(false)
                .build();

        HealthEvent healthEvent = HealthEvent.builder()
                .caseId(healthCase.getId())
                .eventType("INITIAL")
                .eventTime(now)
                .payloadJson(writePayload(payload))
                .createdAt(now)
                .build();
        if (healthEventMapper.insert(healthEvent) <= 0) {
            LinyiException.cast("健康事件保存失败");
        }

        return HealthCaseDetailVo.builder()
                .healthCase(healthCase)
                .firstEvent(healthEvent)
                .payload(payload)
                .riskAssessment(payload.getRiskAssessment())
                .healthDecision(payload.getHealthDecision())
                .latestEvent(healthEvent)
                .timeline(List.of(HealthEventTimelineVo.builder().event(healthEvent).payload(payload).build()))
                .build();
    }

    @Override
    public HealthCaseDetailVo getMyCaseDetail(Long caseId) {
        if (caseId == null) {
            LinyiException.cast("病例 ID 不能为空");
        }
        HealthCase healthCase = this.getOne(new LambdaQueryWrapper<HealthCase>()
                .eq(HealthCase::getId, caseId)
                .eq(HealthCase::getUserId, currentUserId()));
        if (healthCase == null) {
            LinyiException.cast("健康病例不存在或无权访问");
        }

        HealthEvent firstEvent = healthEventMapper.selectOne(new LambdaQueryWrapper<HealthEvent>()
                .eq(HealthEvent::getCaseId, caseId)
                .eq(HealthEvent::getEventType, "INITIAL")
                .orderByAsc(HealthEvent::getId)
                .last("LIMIT 1"));
        if (firstEvent == null) {
            LinyiException.cast("健康病例缺少初始事件");
        }

        List<HealthEvent> events = healthEventMapper.selectList(new LambdaQueryWrapper<HealthEvent>()
                .eq(HealthEvent::getCaseId, caseId)
                .orderByAsc(HealthEvent::getEventTime)
                .orderByAsc(HealthEvent::getId));
        HealthEvent latestEvent = events.get(events.size() - 1);
        HealthEventPayloadVo latestPayload = readPayload(latestEvent.getPayloadJson());
        List<HealthEventTimelineVo> timeline = events.stream()
                .map(event -> HealthEventTimelineVo.builder()
                        .event(event)
                        .payload(readPayload(event.getPayloadJson()))
                        .build())
                .toList();
        return HealthCaseDetailVo.builder()
                .healthCase(healthCase)
                .firstEvent(firstEvent)
                .latestEvent(latestEvent)
                .timeline(timeline)
                .payload(latestPayload)
                .riskAssessment(latestPayload.getRiskAssessment())
                .healthDecision(latestPayload.getHealthDecision())
                .build();
    }

    @Override
    public List<HealthCase> listMyCases() {
        return this.list(new LambdaQueryWrapper<HealthCase>()
                .eq(HealthCase::getUserId, currentUserId())
                .orderByDesc(HealthCase::getCreatedAt));
    }

    private Integer currentUserId() {
        return Integer.valueOf(StpUtil.getLoginId().toString());
    }

    private void validate(HealthCaseCreateVo createVo) {
        if (createVo == null) {
            LinyiException.cast("健康事件信息不能为空");
        }
        if (StringUtils.isBlank(createVo.getPenName())) {
            LinyiException.cast("栏舍/猪群名称不能为空");
        }
        if (StringUtils.isBlank(createVo.getSymptomDescription())) {
            LinyiException.cast("症状描述不能为空");
        }
        if (createVo.getTotalCount() == null || createVo.getTotalCount() < 0) {
            LinyiException.cast("存栏数量不能小于 0");
        }
        if (createVo.getAffectedCount() == null || createVo.getAffectedCount() < 0) {
            LinyiException.cast("发病数量不能小于 0");
        }
        if (createVo.getDeathCount() == null || createVo.getDeathCount() < 0) {
            LinyiException.cast("死亡数量不能小于 0");
        }
        if (createVo.getAffectedCount() > createVo.getTotalCount()) {
            LinyiException.cast("发病数量不能大于存栏数量");
        }
        if (createVo.getDeathCount() > createVo.getTotalCount()) {
            LinyiException.cast("死亡数量不能大于存栏数量");
        }
    }

    private String writePayload(HealthEventPayloadVo payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException exception) {
            throw new LinyiException("健康事件数据序列化失败");
        }
    }

    private HealthEventPayloadVo readPayload(String payloadJson) {
        try {
            return objectMapper.readValue(payloadJson, HealthEventPayloadVo.class);
        } catch (JsonProcessingException exception) {
            throw new LinyiException("健康事件数据解析失败");
        }
    }
}
