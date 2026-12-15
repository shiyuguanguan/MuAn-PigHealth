package com.linyi.pig.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pig.entity.HealthCase;
import com.linyi.pig.entity.HealthEvent;
import com.linyi.pig.entity.vo.health.HealthCompletionAnswerVo;
import com.linyi.pig.entity.vo.health.HealthCompletionResultVo;
import com.linyi.pig.entity.vo.health.HealthConversationCompletionVo;
import com.linyi.pig.entity.vo.health.HealthEventPayloadVo;
import com.linyi.pig.entity.vo.health.HealthStateVo;
import com.linyi.pig.exception.LinyiException;
import com.linyi.pig.mapper.HealthCaseMapper;
import com.linyi.pig.mapper.HealthEventMapper;
import com.linyi.pig.service.HealthInformationCompletionService;
import com.linyi.pig.service.HealthInformationExtractionService;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
public class HealthInformationCompletionServiceImpl implements HealthInformationCompletionService {

    private static final int MAX_FOLLOW_UP_ROUNDS = 2;

    private final HealthCaseMapper healthCaseMapper;
    private final HealthEventMapper healthEventMapper;
    private final HealthInformationExtractionService extractionService;
    private final ObjectMapper objectMapper;

    public HealthInformationCompletionServiceImpl(HealthCaseMapper healthCaseMapper,
                                                  HealthEventMapper healthEventMapper,
                                                  HealthInformationExtractionService extractionService,
                                                  ObjectMapper objectMapper) {
        this.healthCaseMapper = healthCaseMapper;
        this.healthEventMapper = healthEventMapper;
        this.extractionService = extractionService;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public HealthCompletionResultVo start(Long caseId) {
        CaseContext context = loadOwnedContext(caseId);
        normalizeCompletionMetadata(context.payload());
        if (Boolean.TRUE.equals(context.payload().getInformationCollectionCompleted())
                || context.payload().getFollowUpRound() >= MAX_FOLLOW_UP_ROUNDS) {
            return buildResult(context.healthCase(), context.payload());
        }
        HealthStateVo currentState = toState(context.healthCase(), context.payload());
        HealthStateVo extracted = extractionService.extract(currentState, context.payload().getSymptomDescription());
        mergeState(context.healthCase(), context.payload(), currentState, extracted, false);
        HealthCompletionResultVo result = buildResult(context.healthCase(), context.payload());
        persist(context);
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public HealthCompletionResultVo answer(HealthCompletionAnswerVo answerVo) {
        if (answerVo == null || answerVo.getCaseId() == null) {
            LinyiException.cast("病例 ID 不能为空");
        }
        if (StringUtils.isBlank(answerVo.getAnswer())) {
            LinyiException.cast("请填写补充回答");
        }

        CaseContext context = loadOwnedContext(answerVo.getCaseId());
        normalizeCompletionMetadata(context.payload());
        if (Boolean.TRUE.equals(context.payload().getInformationCollectionCompleted())
                || context.payload().getFollowUpRound() >= MAX_FOLLOW_UP_ROUNDS) {
            context.payload().setInformationCollectionCompleted(true);
            persist(context);
            return buildResult(context.healthCase(), context.payload());
        }

        appendAnswer(context.payload(), answerVo.getAnswer().trim());
        context.payload().setFollowUpRound(context.payload().getFollowUpRound() + 1);

        if (isUnableToProvide(answerVo.getAnswer())) {
            context.payload().setInformationCollectionCompleted(true);
            persist(context);
            return buildResult(context.healthCase(), context.payload());
        }

        HealthStateVo currentState = toState(context.healthCase(), context.payload());
        HealthStateVo extracted = extractionService.extract(currentState, answerVo.getAnswer());
        mergeState(context.healthCase(), context.payload(), currentState, extracted, true);
        HealthCompletionResultVo result = buildResult(context.healthCase(), context.payload());
        persist(context);
        return result;
    }

    @Override
    public HealthCompletionResultVo completeConversation(HealthConversationCompletionVo completionVo) {
        if (completionVo == null || StringUtils.isBlank(completionVo.getText())) {
            LinyiException.cast("请填写健康描述或补充回答");
        }

        int round = completionVo.getFollowUpRound() == null
                ? 0 : Math.max(0, Math.min(completionVo.getFollowUpRound(), MAX_FOLLOW_UP_ROUNDS));
        HealthStateVo currentState = copyState(completionVo.getHealthState());
        boolean isAnswer = Boolean.TRUE.equals(completionVo.getAnswer());
        if (round >= MAX_FOLLOW_UP_ROUNDS) {
            return buildConversationResult(currentState, round, true);
        }
        if (isAnswer && round < MAX_FOLLOW_UP_ROUNDS) {
            round++;
        }

        if (isAnswer && isUnableToProvide(completionVo.getText())) {
            return buildConversationResult(currentState, round, true);
        }
        HealthStateVo extracted = isAnswer
                ? extractionService.extractAnswer(currentState, completionVo.getText().trim(),
                completionVo.getPendingFields(), completionVo.getPendingQuestions(),
                completionVo.getPendingQuestionTargets())
                : extractionService.extract(currentState, completionVo.getText().trim());
        HealthStateVo merged = mergeConversationState(currentState, extracted, isAnswer);
        return buildConversationResult(merged, round, false);
    }

    private HealthStateVo copyState(HealthStateVo state) {
        if (state == null) {
            return new HealthStateVo();
        }
        return HealthStateVo.builder()
                .ageStage(state.getAgeStage())
                .totalCount(state.getTotalCount())
                .affectedCount(state.getAffectedCount())
                .deathCount(state.getDeathCount())
                .temperature(state.getTemperature())
                .appetiteChange(state.getAppetiteChange())
                .diarrhea(state.getDiarrhea())
                .vomiting(state.getVomiting())
                .respiratorySymptoms(state.getRespiratorySymptoms())
                .neurologicalSymptoms(state.getNeurologicalSymptoms())
                .duration(state.getDuration())
                .medicationHistory(state.getMedicationHistory())
                .otherSymptoms(state.getOtherSymptoms() == null
                        ? null : new ArrayList<>(state.getOtherSymptoms()))
                .build();
    }

    private HealthStateVo mergeConversationState(HealthStateVo current, HealthStateVo extracted,
                                                  boolean allowExplicitUpdate) {
        if (extracted == null) {
            return current;
        }
        if (shouldMerge(current.getAgeStage(), extracted.getAgeStage(), allowExplicitUpdate)) current.setAgeStage(extracted.getAgeStage());
        if (shouldMerge(current.getTotalCount(), extracted.getTotalCount(), allowExplicitUpdate)) current.setTotalCount(extracted.getTotalCount());
        if (shouldMerge(current.getAffectedCount(), extracted.getAffectedCount(), allowExplicitUpdate)) current.setAffectedCount(extracted.getAffectedCount());
        if (shouldMerge(current.getDeathCount(), extracted.getDeathCount(), allowExplicitUpdate)) current.setDeathCount(extracted.getDeathCount());
        if (shouldMerge(current.getTemperature(), extracted.getTemperature(), allowExplicitUpdate)) current.setTemperature(extracted.getTemperature());
        if (shouldMerge(current.getAppetiteChange(), extracted.getAppetiteChange(), allowExplicitUpdate)) current.setAppetiteChange(extracted.getAppetiteChange());
        if (shouldMerge(current.getDiarrhea(), extracted.getDiarrhea(), allowExplicitUpdate)) current.setDiarrhea(extracted.getDiarrhea());
        if (shouldMerge(current.getVomiting(), extracted.getVomiting(), allowExplicitUpdate)) current.setVomiting(extracted.getVomiting());
        if (shouldMerge(current.getRespiratorySymptoms(), extracted.getRespiratorySymptoms(), allowExplicitUpdate)) current.setRespiratorySymptoms(extracted.getRespiratorySymptoms());
        if (shouldMerge(current.getNeurologicalSymptoms(), extracted.getNeurologicalSymptoms(), allowExplicitUpdate)) current.setNeurologicalSymptoms(extracted.getNeurologicalSymptoms());
        if (shouldMerge(current.getDuration(), extracted.getDuration(), allowExplicitUpdate)) current.setDuration(extracted.getDuration());
        if (shouldMerge(current.getMedicationHistory(), extracted.getMedicationHistory(), allowExplicitUpdate)) current.setMedicationHistory(extracted.getMedicationHistory());
        current.setOtherSymptoms(mergeSymptoms(current.getOtherSymptoms(), extracted.getOtherSymptoms()));
        return current;
    }

    private HealthCompletionResultVo buildConversationResult(HealthStateVo state, int round,
                                                              boolean forceCompleted) {
        List<String> missingFields = selectRelevantMissingFields(state);
        boolean completed = forceCompleted || round >= MAX_FOLLOW_UP_ROUNDS || missingFields.isEmpty();
        List<ConversationQuestion> conversationQuestions = completed
                ? List.of() : buildConversationQuestions(missingFields);
        List<String> questions = conversationQuestions.stream().map(ConversationQuestion::text).toList();
        List<List<String>> questionTargets = conversationQuestions.stream()
                .map(ConversationQuestion::targets).toList();
        return HealthCompletionResultVo.builder()
                .healthState(state)
                .missingFields(missingFields)
                .questions(questions)
                .questionTargets(questionTargets)
                .questionText(completed ? "当前关键信息已基本收集完成。" : combineQuestions(questions))
                .followUpRound(round)
                .maxFollowUpRounds(MAX_FOLLOW_UP_ROUNDS)
                .completed(completed)
                .build();
    }

    private CaseContext loadOwnedContext(Long caseId) {
        if (caseId == null) {
            LinyiException.cast("病例 ID 不能为空");
        }
        Integer userId = Integer.valueOf(StpUtil.getLoginId().toString());
        HealthCase healthCase = healthCaseMapper.selectOne(new LambdaQueryWrapper<HealthCase>()
                .eq(HealthCase::getId, caseId)
                .eq(HealthCase::getUserId, userId));
        if (healthCase == null) {
            LinyiException.cast("健康病例不存在或无权访问");
        }
        HealthEvent healthEvent = healthEventMapper.selectOne(new LambdaQueryWrapper<HealthEvent>()
                .eq(HealthEvent::getCaseId, caseId)
                .orderByDesc(HealthEvent::getEventTime)
                .orderByDesc(HealthEvent::getId)
                .last("LIMIT 1"));
        if (healthEvent == null) {
            LinyiException.cast("健康病例缺少健康事件");
        }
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

    private void mergeState(HealthCase healthCase, HealthEventPayloadVo payload,
                            HealthStateVo current, HealthStateVo extracted, boolean allowExplicitUpdate) {
        if (extracted == null) return;

        if (shouldMerge(current.getAgeStage(), extracted.getAgeStage(), allowExplicitUpdate)) {
            healthCase.setAgeStage(extracted.getAgeStage());
            healthCase.setUpdatedAt(new Date());
        }
        if (current.getTotalCount() == null && extracted.getTotalCount() != null) {
            healthCase.setTotalCount(extracted.getTotalCount());
            healthCase.setUpdatedAt(new Date());
        }
        if (shouldMerge(current.getAffectedCount(), extracted.getAffectedCount(), allowExplicitUpdate)) payload.setAffectedCount(extracted.getAffectedCount());
        if (shouldMerge(current.getDeathCount(), extracted.getDeathCount(), allowExplicitUpdate)) payload.setDeathCount(extracted.getDeathCount());
        if (shouldMerge(current.getTemperature(), extracted.getTemperature(), allowExplicitUpdate)) payload.setTemperature(extracted.getTemperature());
        if (shouldMerge(current.getAppetiteChange(), extracted.getAppetiteChange(), allowExplicitUpdate)) payload.setFeedIntakeChange(extracted.getAppetiteChange());
        if (shouldMerge(current.getDiarrhea(), extracted.getDiarrhea(), allowExplicitUpdate)) payload.setDiarrhea(extracted.getDiarrhea());
        if (shouldMerge(current.getVomiting(), extracted.getVomiting(), allowExplicitUpdate)) payload.setVomiting(extracted.getVomiting());
        if (shouldMerge(current.getRespiratorySymptoms(), extracted.getRespiratorySymptoms(), allowExplicitUpdate)) payload.setRespiratorySymptoms(extracted.getRespiratorySymptoms());
        if (shouldMerge(current.getNeurologicalSymptoms(), extracted.getNeurologicalSymptoms(), allowExplicitUpdate)) payload.setNeurologicalSymptoms(extracted.getNeurologicalSymptoms());
        if (shouldMerge(current.getDuration(), extracted.getDuration(), allowExplicitUpdate)) payload.setSymptomDuration(extracted.getDuration());
        if (shouldMerge(current.getMedicationHistory(), extracted.getMedicationHistory(), allowExplicitUpdate)) payload.setMedication(extracted.getMedicationHistory());
        payload.setOtherSymptoms(mergeSymptoms(current.getOtherSymptoms(), extracted.getOtherSymptoms()));
    }

    private boolean shouldMerge(Object current, Object extracted, boolean allowExplicitUpdate) {
        return extracted != null && (current == null || allowExplicitUpdate);
    }

    private List<String> mergeSymptoms(List<String> current, List<String> extracted) {
        Set<String> merged = new LinkedHashSet<>();
        if (current != null) merged.addAll(current);
        if (extracted != null) merged.addAll(extracted);
        return merged.isEmpty() ? null : new ArrayList<>(merged);
    }

    private HealthCompletionResultVo buildResult(HealthCase healthCase, HealthEventPayloadVo payload) {
        normalizeCompletionMetadata(payload);
        HealthStateVo state = toState(healthCase, payload);
        List<String> missingFields = selectRelevantMissingFields(state);
        boolean completed = Boolean.TRUE.equals(payload.getInformationCollectionCompleted())
                || payload.getFollowUpRound() >= MAX_FOLLOW_UP_ROUNDS
                || missingFields.isEmpty();
        if (completed) {
            payload.setInformationCollectionCompleted(true);
        }
        List<String> questions = completed ? List.of() : buildQuestions(missingFields);
        return HealthCompletionResultVo.builder()
                .caseId(healthCase.getId())
                .healthState(state)
                .missingFields(missingFields)
                .questions(questions)
                .questionText(completed ? "当前关键信息已基本收集完成。" : combineQuestions(questions))
                .followUpRound(payload.getFollowUpRound())
                .maxFollowUpRounds(MAX_FOLLOW_UP_ROUNDS)
                .completed(completed)
                .build();
    }

    private List<String> selectRelevantMissingFields(HealthStateVo state) {
        List<String> missing = new ArrayList<>();
        if (Boolean.TRUE.equals(state.getDiarrhea()) && state.getVomiting() == null) missing.add("vomiting");
        if (state.getTemperature() == null) missing.add("temperature");
        if (state.getDeathCount() == null) missing.add("deathCount");
        if (state.getAffectedCount() == null) missing.add("affectedCount");
        if (StringUtils.isBlank(state.getDuration())) missing.add("duration");
        if (!Boolean.TRUE.equals(state.getDiarrhea()) && state.getRespiratorySymptoms() == null) missing.add("respiratorySymptoms");
        return missing;
    }

    private List<String> buildQuestions(List<String> fields) {
        return fields.stream().limit(2).map(field -> switch (field) {
            case "vomiting" -> "是否有仔猪出现呕吐？";
            case "temperature" -> "当前体温大约多少？";
            case "deathCount" -> "目前是否已经出现死亡，死亡多少头？";
            case "affectedCount" -> "目前大约有多少头发病？";
            case "duration" -> "这些症状已经持续多久？";
            case "respiratorySymptoms" -> "是否有咳嗽、喘气或呼吸困难？";
            default -> "请补充当前健康信息。";
        }).toList();
    }

    private List<ConversationQuestion> buildConversationQuestions(List<String> fields) {
        Set<String> remaining = new LinkedHashSet<>(fields);
        List<ConversationQuestion> questions = new ArrayList<>();
        if (remaining.remove("vomiting")) {
            questions.add(new ConversationQuestion("是否有仔猪出现呕吐？", List.of("vomiting")));
        }
        if (remaining.remove("deathCount")) {
            questions.add(new ConversationQuestion(
                    "目前是否已经出现死亡？如有请说明死亡头数。", List.of("deathCount")));
        }
        if (remaining.contains("temperature") && remaining.contains("duration")) {
            questions.add(new ConversationQuestion(
                    "当前体温是多少？症状大约持续多久？", List.of("temperature", "duration")));
            remaining.remove("deathCount");
            remaining.remove("temperature");
            remaining.remove("duration");
        } else if (remaining.remove("temperature")) {
            questions.add(new ConversationQuestion("当前体温大约多少？", List.of("temperature")));
        } else if (remaining.remove("duration")) {
            questions.add(new ConversationQuestion("这些症状已经持续多久？", List.of("duration")));
        }
        for (String field : remaining) {
            if (questions.size() >= 3) break;
            questions.add(switch (field) {
                case "affectedCount" -> new ConversationQuestion(
                        "目前大约有多少头发病？", List.of("affectedCount"));
                case "respiratorySymptoms" -> new ConversationQuestion(
                        "是否有咳嗽、喘气或呼吸困难？", List.of("respiratorySymptoms"));
                default -> new ConversationQuestion("请补充当前健康信息。", List.of(field));
            });
        }
        return questions.stream().limit(3).toList();
    }

    private String combineQuestions(List<String> questions) {
        String countText = questions.size() == 1 ? "一个"
                : questions.size() == 2 ? "两个" : questions.size() + "个";
        return "目前还需要确认" + countText + "关键信息："
                + String.join(" ", questions);
    }

    private void normalizeCompletionMetadata(HealthEventPayloadVo payload) {
        if (payload.getFollowUpRound() == null) payload.setFollowUpRound(0);
        if (payload.getInformationCollectionCompleted() == null) payload.setInformationCollectionCompleted(false);
    }

    private void appendAnswer(HealthEventPayloadVo payload, String answer) {
        List<String> answers = payload.getFollowUpAnswers() == null
                ? new ArrayList<>() : new ArrayList<>(payload.getFollowUpAnswers());
        answers.add(answer);
        payload.setFollowUpAnswers(answers);
    }

    private boolean isUnableToProvide(String answer) {
        String compact = answer.replaceAll("\\s+", "");
        return compact.matches(".*(不知道|不清楚|无法提供|没法提供|暂时无法|不了解|不确定).*"
        );
    }

    private void persist(CaseContext context) {
        context.healthEvent().setPayloadJson(writePayload(context.payload()));
        // MySQL may report 0 affected rows when the extracted result contains only nulls
        // and payload_json is therefore unchanged. The event was loaded in this transaction,
        // so this is a valid no-op rather than a persistence failure.
        healthEventMapper.updateById(context.healthEvent());
        if (context.healthCase().getUpdatedAt() != null) {
            healthCaseMapper.updateById(context.healthCase());
        }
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
            throw new LinyiException("健康事件数据序列化失败");
        }
    }

    private record CaseContext(HealthCase healthCase, HealthEvent healthEvent, HealthEventPayloadVo payload) {
    }

    private record ConversationQuestion(String text, List<String> targets) {
    }
}
