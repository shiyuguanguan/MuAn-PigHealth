package com.linyi.pig.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pig.entity.vo.health.HealthStateVo;
import com.linyi.pig.service.HealthInformationExtractionService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.ollama.api.OllamaOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
public class HealthInformationExtractionServiceImpl implements HealthInformationExtractionService {

    private static final Pattern TEMPERATURE_PATTERN = Pattern.compile("(?<!\\d)([2-4]\\d(?:\\.\\d+)?)\\s*(?:℃|°C|度)", Pattern.CASE_INSENSITIVE);
    private static final Pattern AFFECTED_PATTERN = Pattern.compile("(\\d+)\\s*头[^，。；]{0,8}(?:发病|出现症状|不舒服)");
    private static final Pattern SYMPTOM_AFFECTED_PATTERN = Pattern.compile(
            "(\\d+)\\s*头[^，。；]{0,8}(?:出现|发生)[^，。；]{0,8}(?:腹泻|拉稀|水样便|呕吐|咳嗽|喘气|发热|高热)");
    private static final Pattern DIRECT_SYMPTOM_AFFECTED_PATTERN = Pattern.compile(
            "(\\d+)\\s*头\\s*(?:腹泻|拉稀|水样便|呕吐|咳嗽|喘气|发热|高热)");
    private static final Pattern TOTAL_COUNT_PATTERN = Pattern.compile("(?:存栏|共计|一共)\\s*(\\d+)\\s*头?");
    private static final Pattern SHORTHAND_TOTAL_COUNT_PATTERN = Pattern.compile(
            "(?:日龄(?:仔猪|猪仔|猪)?|哺乳猪|保育猪|育肥猪)[，,]\\s*(\\d+)\\s*头(?:[，,])");
    private static final Pattern DEATH_PATTERN = Pattern.compile("(\\d+)\\s*头[^，。；]{0,5}(?:死亡|死了)");
    private static final Pattern DURATION_PATTERN = Pattern.compile("(?:持续|已经|有)\\s*(\\d+)\\s*(天|日|小时|周)");
    private static final Pattern AGE_PATTERN = Pattern.compile(
            "(\\d+\\s*日龄(?:仔猪|猪仔|猪)?|(?:哺乳|保育|育肥|后备|妊娠|哺乳母)猪)");

    private final ChatClient chatClient;
    private final ObjectMapper objectMapper;

    @Value("${ai.ollama.chat.options.model:qwen2.5:7b}")
    private String modelName;

    public HealthInformationExtractionServiceImpl(ChatClient chatClient, ObjectMapper objectMapper) {
        this.chatClient = chatClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public HealthStateVo extract(HealthStateVo currentState, String text) {
        return extractInternal(currentState, text, List.of(), List.of(), List.of(), false);
    }

    @Override
    public HealthStateVo extractAnswer(HealthStateVo currentState, String text,
                                       List<String> pendingFields, List<String> pendingQuestions,
                                       List<List<String>> pendingQuestionTargets) {
        return extractInternal(currentState, text,
                pendingFields == null ? List.of() : pendingFields,
                pendingQuestions == null ? List.of() : pendingQuestions,
                pendingQuestionTargets == null ? List.of() : pendingQuestionTargets, true);
    }

    private HealthStateVo extractInternal(HealthStateVo currentState, String text,
                                          List<String> pendingFields, List<String> pendingQuestions,
                                          List<List<String>> pendingQuestionTargets,
                                          boolean answerContext) {
        if (StringUtils.isBlank(text)) {
            return new HealthStateVo();
        }

        String prompt = answerContext
                ? buildAnswerPrompt(currentState, text, pendingFields, pendingQuestions,
                pendingQuestionTargets)
                : buildPrompt(currentState, text);
        try {
            String firstOutput = requestModel(prompt);
            HealthStateVo parsed = parseAndValidate(firstOutput, currentState, text, pendingFields);
            if (parsed != null) {
                HealthStateVo completed = applyExplicitUnknowns(
                        fillMissingFromRules(parsed, extractByRules(text, currentState)), text);
                if (answerContext) applyQuestionTargetMapping(completed, text, pendingFields,
                        pendingQuestionTargets);
                log.info("健康信息抽取已使用真实 Ollama 模型，模型: {}", modelName);
                return completed;
            }

            String retryOutput = requestModel(buildRetryPrompt(firstOutput));
            parsed = parseAndValidate(retryOutput, currentState, text, pendingFields);
            if (parsed != null) {
                HealthStateVo completed = applyExplicitUnknowns(
                        fillMissingFromRules(parsed, extractByRules(text, currentState)), text);
                if (answerContext) applyQuestionTargetMapping(completed, text, pendingFields,
                        pendingQuestionTargets);
                log.info("健康信息抽取已在一次格式重试后使用真实 Ollama 模型，模型: {}", modelName);
                return completed;
            }
        } catch (Exception exception) {
            log.warn("健康信息模型抽取不可用，使用保守规则抽取: {}", exception.getMessage());
        }
        HealthStateVo fallback = extractByRules(text, currentState);
        if (answerContext) applyQuestionTargetMapping(fallback, text, pendingFields,
                pendingQuestionTargets);
        return fallback;
    }

    private HealthStateVo fillMissingFromRules(HealthStateVo model, HealthStateVo rules) {
        if (rules.getAgeStage() != null) {
            model.setAgeStage(rules.getAgeStage());
        }
        if (model.getTotalCount() == null) model.setTotalCount(rules.getTotalCount());
        if (model.getAffectedCount() == null) model.setAffectedCount(rules.getAffectedCount());
        if (model.getDeathCount() == null) model.setDeathCount(rules.getDeathCount());
        if (model.getTemperature() == null) model.setTemperature(rules.getTemperature());
        if (model.getAppetiteChange() == null) model.setAppetiteChange(rules.getAppetiteChange());
        if (model.getDiarrhea() == null) model.setDiarrhea(rules.getDiarrhea());
        if (model.getVomiting() == null) model.setVomiting(rules.getVomiting());
        if (model.getRespiratorySymptoms() == null) model.setRespiratorySymptoms(rules.getRespiratorySymptoms());
        if (model.getNeurologicalSymptoms() == null) model.setNeurologicalSymptoms(rules.getNeurologicalSymptoms());
        if (model.getDuration() == null) model.setDuration(rules.getDuration());
        if (model.getMedicationHistory() == null) model.setMedicationHistory(rules.getMedicationHistory());
        model.setOtherSymptoms(mergeSymptoms(model.getOtherSymptoms(), rules.getOtherSymptoms()));
        return model;
    }

    private HealthStateVo applyExplicitUnknowns(HealthStateVo result, String text) {
        String compact = text.replaceAll("\\s+", "");
        if (isUncertainSymptom(compact, List.of("腹泻", "拉稀", "水样便", "水样腹泻"))) {
            result.setDiarrhea(null);
        }
        if (isUncertainSymptom(compact, List.of("呕吐", "吐了"))) {
            result.setVomiting(null);
        }
        if (isUncertainSymptom(compact,
                List.of("咳嗽", "喘气", "气喘", "呼吸困难", "呼吸急促", "张口喘", "呼吸症状"))) {
            result.setRespiratorySymptoms(null);
        } else if (containsAny(compact, "咳嗽", "喘", "呼吸")) {
            // A single denied sign (for example, no cough) does not negate the
            // entire respiratory category. Constrain the model to source evidence.
            result.setRespiratorySymptoms(respiratoryBoolean(compact));
        }
        if (isUncertainSymptom(compact,
                List.of("抽搐", "转圈", "共济失调", "神经症状", "四肢划水"))) {
            result.setNeurologicalSymptoms(null);
        }
        return result;
    }

    private List<String> mergeSymptoms(List<String> model, List<String> rules) {
        Set<String> merged = new LinkedHashSet<>();
        if (model != null) model.stream().map(this::normalizeSymptom).forEach(merged::add);
        if (rules != null) rules.stream().map(this::normalizeSymptom).forEach(merged::add);
        return merged.isEmpty() ? null : new ArrayList<>(merged);
    }

    private String normalizeSymptom(String symptom) {
        if (symptom == null) return null;
        if (containsAny(symptom, "精神状态不好", "精神不好", "精神差", "精神沉郁", "精神不振")) {
            return "精神状态较差";
        }
        return symptom;
    }

    private String requestModel(String prompt) {
        return chatClient.prompt()
                .user(prompt)
                .options(OllamaOptions.builder()
                        .withModel(modelName)
                        .withTemperature(0.0)
                        .build())
                .call()
                .content();
    }

    private String buildPrompt(HealthStateVo currentState, String text) {
        return """
                你是生猪健康信息抽取器，只能抽取用户明确表达的信息，禁止诊断、推测或补全。
                无法判断的字段必须输出 null；UNKNOWN 也必须写成 null。
                只返回一个 JSON 对象，不要 Markdown，不要解释。字段固定为：
                ageStage(string|null), totalCount(integer|null), affectedCount(integer|null),
                deathCount(integer|null), temperature(number|null), appetiteChange(string|null),
                diarrhea(boolean|null), vomiting(boolean|null), respiratorySymptoms(boolean|null),
                neurologicalSymptoms(boolean|null), duration(string|null), medicationHistory(string|null),
                otherSymptoms(array|null)。
                “没有/未出现某症状”应抽取为 false；只有明确数量才抽取数量。
                否定单个呼吸表现（如“没有咳嗽”）不等于否定整个呼吸症状类别，
                此时 respiratorySymptoms 必须为 null；只有明确说“无呼吸症状”才为 false。
                “有N头呕吐”只表示 vomiting=true，不能把 N 写入 affectedCount；
                affectedCount 仅在文本明确说“发病N头/N头发病”时填写。

                当前已有信息（仅作上下文，不要原样重复到输出）：%s
                本次待抽取文本：%s
                """.formatted(writeJson(currentState), text);
    }

    private String buildAnswerPrompt(HealthStateVo currentState, String text,
                                     List<String> pendingFields, List<String> pendingQuestions,
                                     List<List<String>> pendingQuestionTargets) {
        return """
                你是生猪健康信息抽取器。下面文本是用户针对上一轮具体问题的补充回答，
                不是一段独立的新病例描述。必须结合待补字段、问题内容和问题顺序，理解省略主语的短回答。
                例如“是，37度”中的“是”应对应第一个是非问题，37度对应体温；
                “没有，0头，39.2℃”应结合问题顺序分别映射，不能因回答中省略症状名称而丢弃。
                只抽取用户本次明确回答的信息；无法确定的字段保持 null，不要重复输出当前已有字段。
                只返回单个合法 JSON，不要 Markdown 或解释。字段固定为：
                ageStage,totalCount,affectedCount,deathCount,temperature,appetiteChange,
                diarrhea,vomiting,respiratorySymptoms,neurologicalSymptoms,duration,medicationHistory,otherSymptoms。

                当前已有健康状态：%s
                上一轮待补字段：%s
                上一轮问题（按展示顺序）：%s
                每个问题对应的目标字段（与问题顺序严格一致）：%s
                用户本次回答：%s
                """.formatted(writeJson(currentState), writeJson(pendingFields),
                writeJson(pendingQuestions), writeJson(pendingQuestionTargets), text);
    }

    private String buildRetryPrompt(String invalidOutput) {
        return """
                上一次输出无法解析。请将下面内容修正成单个合法 JSON 对象。
                不得添加原内容没有的信息；无法判断写 null；不要代码块和解释。
                允许字段仅为 ageStage,totalCount,affectedCount,deathCount,temperature,appetiteChange,
                diarrhea,vomiting,respiratorySymptoms,neurologicalSymptoms,duration,medicationHistory,otherSymptoms。
                待修正内容：%s
                """.formatted(invalidOutput);
    }

    private HealthStateVo parseAndValidate(String output, HealthStateVo currentState, String sourceText,
                                           List<String> contextFields) {
        if (StringUtils.isBlank(output)) {
            return null;
        }
        String json = extractJsonObject(output);
        try {
            JsonNode root = objectMapper.readTree(json);
            if (!root.isObject()) {
                return null;
            }
            HealthStateVo result = new HealthStateVo();
            result.setAgeStage(textValue(root, "ageStage"));
            result.setTotalCount(integerValue(root, "totalCount"));
            result.setAffectedCount(integerValue(root, "affectedCount"));
            result.setDeathCount(integerValue(root, "deathCount"));
            result.setTemperature(decimalValue(root, "temperature"));
            result.setAppetiteChange(textValue(root, "appetiteChange"));
            result.setDiarrhea(booleanValue(root, "diarrhea"));
            result.setVomiting(booleanValue(root, "vomiting"));
            result.setRespiratorySymptoms(booleanValue(root, "respiratorySymptoms"));
            result.setNeurologicalSymptoms(booleanValue(root, "neurologicalSymptoms"));
            result.setDuration(textValue(root, "duration"));
            result.setMedicationHistory(textValue(root, "medicationHistory"));
            result.setOtherSymptoms(stringList(root, "otherSymptoms"));
            enforceSourceEvidence(result, sourceText, contextFields);
            validateRanges(result, currentState);
            return result;
        } catch (JsonProcessingException exception) {
            log.debug("健康信息 JSON 解析失败: {}", exception.getMessage());
            return null;
        }
    }

    private void enforceSourceEvidence(HealthStateVo result, String sourceText, List<String> contextFields) {
        String compact = sourceText.replaceAll("\\s+", "").toLowerCase();
        Set<String> allowed = new LinkedHashSet<>(contextFields == null ? List.of() : contextFields);
        if (!allowed.contains("ageStage") && !containsAny(compact, "日龄", "哺乳猪", "仔猪", "保育猪", "育肥猪", "母猪")) result.setAgeStage(null);
        if (!allowed.contains("totalCount") && !containsAny(compact, "存栏", "共计", "一共")
                && !SHORTHAND_TOTAL_COUNT_PATTERN.matcher(sourceText).find()) result.setTotalCount(null);
        if (!containsAny(compact, "发病", "出现症状", "不舒服")
                && !SYMPTOM_AFFECTED_PATTERN.matcher(sourceText).find()
                && !DIRECT_SYMPTOM_AFFECTED_PATTERN.matcher(sourceText).find()
                && !allowed.contains("affectedCount")) result.setAffectedCount(null);
        if (!allowed.contains("deathCount") && !containsAny(compact, "死亡", "死了")) result.setDeathCount(null);
        if (!allowed.contains("temperature") && !containsAny(compact, "体温", "℃", "°c", "度")) result.setTemperature(null);
        if (!allowed.contains("appetiteChange") && !containsAny(compact, "采食", "食欲", "不吃", "拒食")) result.setAppetiteChange(null);
        if (!allowed.contains("diarrhea") && !containsAny(compact, "腹泻", "拉稀", "水样便")) result.setDiarrhea(null);
        if (!allowed.contains("vomiting") && !containsAny(compact, "呕吐", "吐了")) result.setVomiting(null);
        if (!allowed.contains("respiratorySymptoms") && !containsAny(compact, "咳嗽", "喘", "呼吸")) result.setRespiratorySymptoms(null);
        if (!allowed.contains("neurologicalSymptoms") && !containsAny(compact, "抽搐", "转圈", "共济失调", "神经", "四肢划水")) result.setNeurologicalSymptoms(null);
        if (!allowed.contains("duration") && !containsAny(compact, "今天", "昨日", "昨天", "持续", "已经", "小时", "天", "日", "周")) result.setDuration(null);
        if (!allowed.contains("medicationHistory") && !containsAny(compact, "用药", "药", "注射", "喂了", "使用")) result.setMedicationHistory(null);
    }

    private void applyQuestionTargetMapping(HealthStateVo result, String text, List<String> pendingFields,
                                            List<List<String>> questionTargets) {
        if (pendingFields == null || pendingFields.isEmpty()) return;
        String[] parts = text.trim().split("[，,；;]");
        if (questionTargets != null && !questionTargets.isEmpty()) {
            for (int i = 0; i < questionTargets.size() && i < parts.length; i++) {
                StringBuilder answerPart = new StringBuilder(parts[i].trim());
                if (i == questionTargets.size() - 1) {
                    for (int j = i + 1; j < parts.length; j++) {
                        answerPart.append('，').append(parts[j].trim());
                    }
                }
                applyAnswerPart(result, answerPart.toString(), questionTargets.get(i));
            }
            return;
        }

        Boolean firstBoolean = parts.length == 0 ? null : yesNoValue(parts[0]);
        if (firstBoolean != null && pendingFields.contains("vomiting")) {
            result.setVomiting(firstBoolean);
        }
    }

    private void applyAnswerPart(HealthStateVo result, String answerPart, List<String> targets) {
        if (targets == null) return;
        String compact = answerPart.replaceAll("\\s+", "");
        for (String target : targets) {
            switch (target) {
                case "vomiting" -> {
                    Boolean value = yesNoValue(compact);
                    if (value != null) result.setVomiting(value);
                }
                case "respiratorySymptoms" -> {
                    Boolean value = yesNoValue(compact);
                    if (value != null) result.setRespiratorySymptoms(value);
                }
                case "deathCount" -> {
                    if (isNegativeAnswer(compact)) {
                        result.setDeathCount(0);
                    } else {
                        Matcher matcher = Pattern.compile("(?<![\\d.])(\\d+)\\s*头").matcher(compact);
                        if (matcher.find()) {
                            result.setDeathCount(Integer.valueOf(matcher.group(1)));
                        } else {
                            matcher = Pattern.compile("^(\\d+)$").matcher(compact);
                            if (matcher.find()) result.setDeathCount(Integer.valueOf(matcher.group(1)));
                        }
                    }
                }
                case "temperature" -> {
                    BigDecimal value = decimalMatch(TEMPERATURE_PATTERN, compact);
                    if (value == null && compact.matches("^(?:[2-4]\\d(?:\\.\\d+)?)$")) {
                        value = new BigDecimal(compact);
                    }
                    if (value != null) result.setTemperature(value);
                }
                case "duration" -> {
                    Matcher matcher = Pattern.compile("(\\d+)\\s*(天|日|小时|周)").matcher(compact);
                    if (matcher.find()) result.setDuration(matcher.group(1) + matcher.group(2));
                }
                default -> {
                    // Other fields continue to rely on model extraction and source-evidence rules.
                }
            }
        }
    }

    private Boolean yesNoValue(String value) {
        String compact = value == null ? "" : value.replaceAll("\\s+", "");
        if (isNegativeAnswer(compact)) return false;
        if (compact.matches(".*(?:是|有|有的|出现了|存在|呕吐).*")) return true;
        return null;
    }

    private boolean isNegativeAnswer(String value) {
        return value.matches(".*(?:否|没有|无|未出现|不存在|0头).*" );
    }

    private String extractJsonObject(String output) {
        String cleaned = output.trim()
                .replaceFirst("(?is)^```(?:json)?\\s*", "")
                .replaceFirst("(?is)\\s*```$", "");
        int start = cleaned.indexOf('{');
        int end = cleaned.lastIndexOf('}');
        return start >= 0 && end > start ? cleaned.substring(start, end + 1) : cleaned;
    }

    private void validateRanges(HealthStateVo result, HealthStateVo currentState) {
        if (result.getTotalCount() != null && result.getTotalCount() < 0) result.setTotalCount(null);
        if (result.getAffectedCount() != null && result.getAffectedCount() < 0) result.setAffectedCount(null);
        if (result.getDeathCount() != null && result.getDeathCount() < 0) result.setDeathCount(null);
        Integer total = result.getTotalCount() != null ? result.getTotalCount() : currentState.getTotalCount();
        if (total != null && result.getAffectedCount() != null && result.getAffectedCount() > total) result.setAffectedCount(null);
        if (total != null && result.getDeathCount() != null && result.getDeathCount() > total) result.setDeathCount(null);
        if (result.getTemperature() != null
                && (result.getTemperature().compareTo(BigDecimal.valueOf(20)) < 0
                || result.getTemperature().compareTo(BigDecimal.valueOf(50)) > 0)) {
            result.setTemperature(null);
        }
    }

    private HealthStateVo extractByRules(String text, HealthStateVo currentState) {
        HealthStateVo result = new HealthStateVo();
        String compact = text.replaceAll("\\s+", "");

        result.setAgeStage(firstGroup(AGE_PATTERN, text));
        Integer totalCount = integerMatch(TOTAL_COUNT_PATTERN, text);
        result.setTotalCount(totalCount != null
                ? totalCount : integerMatch(SHORTHAND_TOTAL_COUNT_PATTERN, text));
        Integer affectedCount = integerMatch(AFFECTED_PATTERN, text);
        if (affectedCount == null) affectedCount = integerMatch(SYMPTOM_AFFECTED_PATTERN, text);
        if (affectedCount == null) affectedCount = integerMatch(DIRECT_SYMPTOM_AFFECTED_PATTERN, text);
        result.setAffectedCount(affectedCount);
        result.setDeathCount(integerMatch(DEATH_PATTERN, text));
        if (containsAny(compact, "没有死亡", "无死亡", "未出现死亡", "目前没有死亡", "0头死亡")) result.setDeathCount(0);
        result.setTemperature(decimalMatch(TEMPERATURE_PATTERN, text));
        result.setDuration(durationValue(text, compact));
        result.setDiarrhea(symptomBoolean(compact,
                List.of("腹泻", "拉稀", "水样便", "水样腹泻"),
                List.of("没有腹泻", "无腹泻", "未腹泻", "不拉稀")));
        result.setVomiting(symptomBoolean(compact,
                List.of("呕吐", "吐了"),
                List.of("没有呕吐", "无呕吐", "未呕吐", "不呕吐")));
        result.setRespiratorySymptoms(respiratoryBoolean(compact));
        result.setNeurologicalSymptoms(symptomBoolean(compact,
                List.of("抽搐", "转圈", "共济失调", "神经症状", "四肢划水"),
                List.of("没有神经症状", "无神经症状", "未见神经症状")));
        result.setAppetiteChange(appetiteValue(compact));
        result.setMedicationHistory(medicationValue(text, compact));

        Set<String> otherSymptoms = new LinkedHashSet<>();
        if (containsAny(compact, "精神状态不好", "精神差", "精神沉郁", "精神不振")) otherSymptoms.add("精神状态较差");
        if (containsAny(compact, "脱水", "眼窝下陷")) otherSymptoms.add("脱水表现");
        if (containsAny(compact, "扎堆")) otherSymptoms.add("扎堆");
        if (containsAny(compact, "高热", "发热")) otherSymptoms.add("发热或高热表现");
        result.setOtherSymptoms(otherSymptoms.isEmpty() ? null : new ArrayList<>(otherSymptoms));
        validateRanges(result, currentState);
        return result;
    }

    private String durationValue(String text, String compact) {
        if (containsAny(compact, "今天开始", "今日开始", "今天出现")) return "1天";
        if (compact.matches(".*(?:今天|今日)(?:有)?\\d+头出现.*")) return "1天";
        Matcher matcher = DURATION_PATTERN.matcher(text);
        return matcher.find() ? matcher.group(1) + matcher.group(2) : null;
    }

    private String appetiteValue(String compact) {
        if (containsAny(compact, "基本不采食", "完全不吃", "拒食")) return "基本不采食";
        if (containsAny(compact, "采食明显下降", "食欲明显下降", "采食量大幅下降")) return "明显下降";
        if (containsAny(compact, "采食下降", "食欲下降", "采食减少")) return "轻微下降";
        if (containsAny(compact, "采食正常", "食欲正常", "采食无明显变化")) return "无明显变化";
        return null;
    }

    private String medicationValue(String text, String compact) {
        if (containsAny(compact, "暂未用药", "没有用药", "未用药", "无用药")) return "暂未用药";
        Matcher matcher = Pattern.compile("(?:用药|使用|喂了|注射了)[：:]?([^，。；]{1,80})").matcher(text);
        return matcher.find() ? matcher.group(1).trim() : null;
    }

    private Boolean symptomBoolean(String compact, List<String> positives, List<String> negatives) {
        if (containsAny(compact, negatives.toArray(String[]::new))) return false;
        if (isUncertainSymptom(compact, positives)) return null;
        if (containsAny(compact, positives.toArray(String[]::new))) return true;
        return null;
    }

    private Boolean respiratoryBoolean(String compact) {
        if (containsAny(compact, "无呼吸症状", "没有呼吸症状",
                "无呼吸道症状", "没有呼吸道症状")) {
            return false;
        }
        if (isUncertainSymptom(compact,
                List.of("咳嗽", "喘气", "气喘", "呼吸困难", "呼吸急促", "张口喘", "呼吸症状"))) {
            return null;
        }
        String remaining = compact;
        for (String denial : List.of("没有咳嗽", "无咳嗽", "不咳嗽", "未咳嗽",
                "没有喘气", "无喘气", "不喘气", "未喘气")) {
            remaining = remaining.replace(denial, "");
        }
        return containsAny(remaining, "咳嗽", "喘气", "气喘", "呼吸困难", "呼吸急促", "张口喘") ? true : null;
    }

    private boolean isUncertainSymptom(String compact, List<String> symptoms) {
        for (String symptom : symptoms) {
            if (containsAny(compact,
                    "不知道是否" + symptom, "不清楚是否" + symptom,
                    "不确定是否" + symptom, "无法确认是否" + symptom,
                    "是否" + symptom + "不知道", "是否" + symptom + "不清楚",
                    "是否" + symptom + "不确定", "是否" + symptom + "无法确认")) {
                return true;
            }
        }
        return false;
    }

    private boolean containsAny(String value, String... candidates) {
        for (String candidate : candidates) if (value.contains(candidate)) return true;
        return false;
    }

    private Integer integerMatch(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? Integer.valueOf(matcher.group(1)) : null;
    }

    private BigDecimal decimalMatch(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? new BigDecimal(matcher.group(1)) : null;
    }

    private String firstGroup(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? matcher.group(1).trim() : null;
    }

    private String textValue(JsonNode root, String field) {
        JsonNode value = root.get(field);
        if (value == null || value.isNull()) return null;
        String text = value.asText().trim();
        return text.isEmpty() || "unknown".equalsIgnoreCase(text) || "未知".equals(text) ? null : text;
    }

    private Integer integerValue(JsonNode root, String field) {
        JsonNode value = root.get(field);
        return value != null && value.isIntegralNumber() ? value.intValue() : null;
    }

    private BigDecimal decimalValue(JsonNode root, String field) {
        JsonNode value = root.get(field);
        return value != null && value.isNumber() ? value.decimalValue() : null;
    }

    private Boolean booleanValue(JsonNode root, String field) {
        JsonNode value = root.get(field);
        return value != null && value.isBoolean() ? value.booleanValue() : null;
    }

    private List<String> stringList(JsonNode root, String field) {
        JsonNode value = root.get(field);
        if (value == null || !value.isArray()) return null;
        List<String> items = new ArrayList<>();
        value.forEach(node -> {
            if (node.isTextual() && StringUtils.isNotBlank(node.asText())) items.add(node.asText().trim());
        });
        return items.isEmpty() ? null : items;
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            return "{}";
        }
    }
}
