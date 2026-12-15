package com.linyi.pig.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pig.entity.HealthCase;
import com.linyi.pig.entity.HealthEvent;
import com.linyi.pig.entity.vo.health.HealthDecisionResultVo;
import com.linyi.pig.entity.vo.health.HealthEventPayloadVo;
import com.linyi.pig.entity.vo.health.HealthKnowledgeSourceVo;
import com.linyi.pig.entity.vo.health.RiskAssessmentResultVo;
import com.linyi.pig.exception.LinyiException;
import com.linyi.pig.mapper.HealthCaseMapper;
import com.linyi.pig.mapper.HealthEventMapper;
import com.linyi.pig.service.HealthDecisionService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.ollama.api.OllamaOptions;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.math.BigDecimal;
import java.math.RoundingMode;

@Slf4j
@Service
public class HealthDecisionServiceImpl implements HealthDecisionService {

    private static final int MAX_KNOWLEDGE_CHUNKS = 5;
    private static final Map<String, String> SOURCE_DISPLAY_NAMES = Map.of(
            "1.docx", "生猪健康养殖及常见病的防治",
            "2.txt", "常见猪病症状与防治要点",
            "3 (1).pdf", "浅析生猪饲养管理与疾病防治措施",
            "3 (2).pdf", "生猪疾病防治资料（扫描版）",
            "4.md", "生猪饲养管理与疾病防治技术要点"
    );
    private static final String DISCLAIMER =
            "本结果用于健康管理辅助，不构成疾病确诊、处方或用药剂量建议；请结合现场检查、实验室检测和执业兽医意见处理。";

    private final HealthCaseMapper healthCaseMapper;
    private final HealthEventMapper healthEventMapper;
    private final VectorStore vectorStore;
    private final ChatClient chatClient;
    private final ObjectMapper objectMapper;

    @Value("${ai.ollama.chat.options.model:qwen2.5:7b}")
    private String modelName;

    public HealthDecisionServiceImpl(HealthCaseMapper healthCaseMapper,
                                     HealthEventMapper healthEventMapper,
                                     VectorStore vectorStore,
                                     ChatClient chatClient,
                                     ObjectMapper objectMapper) {
        this.healthCaseMapper = healthCaseMapper;
        this.healthEventMapper = healthEventMapper;
        this.vectorStore = vectorStore;
        this.chatClient = chatClient;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public HealthDecisionResultVo generate(Long caseId) {
        CaseContext context = loadOwnedContext(caseId);
        RiskAssessmentResultVo risk = context.payload().getRiskAssessment();
        if (risk == null) {
            LinyiException.cast("请先完成健康风险研判");
        }

        String query = buildRetrievalQuery(context.healthCase(), context.payload(), risk);
        List<Document> documents = retrieveKnowledge(query);
        String knowledgeContext = buildKnowledgeContext(documents);
        List<HealthKnowledgeSourceVo> sources = extractSources(documents);
        log.info("健康辅助决策RAG检索完成，病例: {}，命中片段: {}，可展示来源: {}，查询长度: {}",
                caseId, documents.size(), sources.size(), query.length());

        String prompt = buildPrompt(context.healthCase(), context.payload(), risk, knowledgeContext);
        HealthDecisionResultVo generated = requestStructuredDecision(prompt);
        applySafetyGuards(generated);
        generated.setCaseId(caseId);
        generated.setRiskLevel(risk.getRiskLevel());
        generated.setHealthSummary(buildFactualSummary(context.healthCase(), context.payload(), risk));
        generated.setSources(sources);
        generated.setKnowledgeRetrieved(!documents.isEmpty());
        generated.setModelName(modelName);
        generated.setDisclaimer(DISCLAIMER);
        generated.setGeneratedAt(new Date());

        // Re-generation replaces only the saved decision on the latest event.
        // Earlier event history and the current event's health facts remain untouched.
        context.payload().setHealthDecision(generated);
        healthEventMapper.update(null, new LambdaUpdateWrapper<HealthEvent>()
                .eq(HealthEvent::getId, context.healthEvent().getId())
                .set(HealthEvent::getPayloadJson, writePayload(context.payload()))
                .set(HealthEvent::getAiSummary, generated.getHealthSummary())
                .set(HealthEvent::getAiAdvice, String.join("\n", generated.getRecommendedActions())));
        log.info("健康辅助决策已由真实模型生成并保存，病例: {}，模型: {}", caseId, modelName);
        return generated;
    }

    private List<Document> retrieveKnowledge(String query) {
        try {
            List<Document> similar = vectorStore.similaritySearch(query);
            if (similar == null || similar.isEmpty()) return List.of();
            return similar.stream()
                    .filter(document -> document != null && StringUtils.isNotBlank(document.getContent()))
                    .limit(MAX_KNOWLEDGE_CHUNKS)
                    .toList();
        } catch (Exception exception) {
            throw modelUnavailable("RAG 检索失败", exception);
        }
    }

    private HealthDecisionResultVo requestStructuredDecision(String prompt) {
        try {
            String first = requestModel(prompt);
            HealthDecisionResultVo parsed = parseDecision(first);
            if (parsed != null) return parsed;
            log.warn("健康辅助决策首次输出结构不合格: {}", abbreviate(first));

            String retry = requestModel(prompt + """

                    上一次输出格式不合格。请重新根据上述事实生成，且严格套用文末 JSON 骨架。
                    """);
            parsed = parseDecision(retry);
            if (parsed != null) return parsed;
            log.warn("健康辅助决策重试输出结构仍不合格: {}", abbreviate(retry));
            throw new LinyiException("辅助决策模型输出无法解析，请重试");
        } catch (LinyiException exception) {
            throw exception;
        } catch (Exception exception) {
            throw modelUnavailable("辅助决策模型调用失败", exception);
        }
    }

    private String requestModel(String prompt) {
        return chatClient.prompt()
                .user(prompt)
                .options(OllamaOptions.builder()
                        .withModel(modelName)
                        .withFormat("json")
                        .withTemperature(0.1)
                        .build())
                .call()
                .content();
    }

    private String buildRetrievalQuery(HealthCase healthCase, HealthEventPayloadVo payload,
                                       RiskAssessmentResultVo risk) {
        return """
                生猪健康资料检索。生长阶段：%s；存栏：%s；发病：%s；死亡：%s；体温：%s；
                采食变化：%s；腹泻：%s；呕吐：%s；呼吸症状：%s；神经症状：%s；持续时间：%s；
                其他症状：%s；症状描述：%s；当前规则风险：%s；风险原因：%s。
                请检索与这些已知症状、鉴别关注方向、现场观察和需要兽医介入条件相关的养猪健康资料。
                """.formatted(
                value(healthCase.getAgeStage()), value(healthCase.getTotalCount()), value(payload.getAffectedCount()),
                value(payload.getDeathCount()), value(payload.getTemperature()), value(payload.getFeedIntakeChange()),
                booleanValue(payload.getDiarrhea()), booleanValue(payload.getVomiting()),
                booleanValue(payload.getRespiratorySymptoms()), booleanValue(payload.getNeurologicalSymptoms()),
                value(payload.getSymptomDuration()), value(payload.getOtherSymptoms()),
                value(payload.getSymptomDescription()), value(risk.getRiskLevel()), value(risk.getReasons()));
    }

    private String buildKnowledgeContext(List<Document> documents) {
        if (documents.isEmpty()) return "未检索到有效知识片段。";
        StringBuilder context = new StringBuilder();
        for (int i = 0; i < documents.size(); i++) {
            context.append("\n[知识片段 ").append(i + 1).append("]\n")
                    .append(documents.get(i).getContent());
        }
        return context.toString();
    }

    private String buildPrompt(HealthCase healthCase, HealthEventPayloadVo payload,
                               RiskAssessmentResultVo risk, String knowledgeContext) {
        return """
                你是生猪健康管理辅助分析员。请根据“病例事实”“已保存风险结果”和“实际检索知识片段”生成结构化辅助决策。

                强制要求：
                1. 风险等级只能原样使用已保存值，不得修改或重新分级。
                2. 只能写“需要关注的疾病方向”，不得确诊，不得编造检测结果。
                3. 不得给出药品剂量，不得声称建议已由兽医验证。
                3.1 不得建议“试用”具体药物、疫苗或治疗方案，优先给出隔离、复测、环境检查、留样和就医建议。
                4. 知识片段不足时明确说明需要进一步核实，不得编造文献、指南、文件名或页码。
                5. 输出必须是单个合法 JSON，不要 Markdown，不要额外解释。
                6. JSON 字段固定为：
                   healthSummary(string), attentionDirections(string[]), recommendedActions(string[]),
                   monitoringItems(string[]), veterinarianTriggers(string[])。
                7. 每个数组保持 1 到 5 项，内容简洁、可执行。
                8. 必须聚焦当前健康事件，不要将一般性长期免疫计划当作当前症状的处置结论。

                病例事实：
                %s

                已保存风险结果：
                %s

                实际检索知识片段：
                %s

                必须严格使用以下 JSON 骨架，所有值用中文：
                attentionDirections 只写需要由兽医进一步鉴别的疾病或病因方向，必须明确“非确诊”。
                recommendedActions 只写隔离、复测、环境/料水检查、留样和联系兽医，严禁药物、疫苗或具体治疗建议。
                {"healthSummary":"","attentionDirections":[""],"recommendedActions":[""],"monitoringItems":[""],"veterinarianTriggers":[""]}
                """.formatted(writeJson(Map.ofEntries(
                        Map.entry("ageStage", value(healthCase.getAgeStage())),
                        Map.entry("totalCount", value(healthCase.getTotalCount())),
                        Map.entry("affectedCount", value(payload.getAffectedCount())),
                        Map.entry("deathCount", value(payload.getDeathCount())),
                        Map.entry("temperature", value(payload.getTemperature())),
                        Map.entry("appetiteChange", value(payload.getFeedIntakeChange())),
                        Map.entry("diarrhea", value(payload.getDiarrhea())),
                        Map.entry("vomiting", value(payload.getVomiting())),
                        Map.entry("respiratorySymptoms", value(payload.getRespiratorySymptoms())),
                        Map.entry("neurologicalSymptoms", value(payload.getNeurologicalSymptoms())),
                        Map.entry("duration", value(payload.getSymptomDuration())),
                        Map.entry("medication", value(payload.getMedication())),
                        Map.entry("otherSymptoms", value(payload.getOtherSymptoms())),
                        Map.entry("symptomDescription", value(payload.getSymptomDescription())),
                        Map.entry("additionalInfo", value(payload.getAdditionalInfo()))
                )), writeJson(risk), knowledgeContext);
    }

    private String buildFactualSummary(HealthCase healthCase, HealthEventPayloadVo payload,
                                       RiskAssessmentResultVo risk) {
        List<String> facts = new ArrayList<>();
        facts.add(value(healthCase.getAgeStage()) + "，存栏 " + value(healthCase.getTotalCount()) + " 头");
        if (payload.getAffectedCount() != null) {
            String affected = "发病 " + payload.getAffectedCount() + " 头";
            if (healthCase.getTotalCount() != null && healthCase.getTotalCount() > 0) {
                affected += "（" + BigDecimal.valueOf(payload.getAffectedCount())
                        .multiply(BigDecimal.valueOf(100))
                        .divide(BigDecimal.valueOf(healthCase.getTotalCount()), 1, RoundingMode.HALF_UP)
                        .stripTrailingZeros().toPlainString() + "%）";
            }
            facts.add(affected);
        }
        if (payload.getDeathCount() != null) facts.add("死亡 " + payload.getDeathCount() + " 头");
        if (payload.getTemperature() != null) facts.add("体温 " + payload.getTemperature() + "℃");
        if (Boolean.TRUE.equals(payload.getDiarrhea())) facts.add("已确认腹泻");
        if (Boolean.TRUE.equals(payload.getVomiting())) facts.add("已确认呕吐");
        if (Boolean.TRUE.equals(payload.getRespiratorySymptoms())) facts.add("已确认呼吸症状");
        if (Boolean.TRUE.equals(payload.getNeurologicalSymptoms())) facts.add("已确认神经症状");
        if (StringUtils.isNotBlank(payload.getFeedIntakeChange())) facts.add("采食" + payload.getFeedIntakeChange());
        if (StringUtils.isNotBlank(payload.getSymptomDuration())) facts.add("持续" + payload.getSymptomDuration());
        String riskText = risk.getRiskLevel() == null ? "信息不足，尚无风险等级" : "规则风险等级为 " + risk.getRiskLevel();
        return String.join("；", facts) + "。" + riskText + "。";
    }

    private void applySafetyGuards(HealthDecisionResultVo result) {
        List<String> directions = filterUnsafeItems(result.getAttentionDirections());
        if (directions.isEmpty()) {
            directions.add("需由兽医结合检查鉴别感染性肠道问题与料水、环境或应激因素（非确诊）。");
        }
        result.setAttentionDirections(directions.stream()
                .map(item -> item.contains("非确诊") ? item : item + "（非确诊，需兽医进一步鉴别）")
                .limit(5)
                .toList());
        List<String> actions = filterUnsafeItems(result.getRecommendedActions());
        addIfMissing(actions, "暂时隔离异常猪只，记录同栏发病、死亡和症状变化。");
        addIfMissing(actions, "复测异常猪只体温，并检查脱水、粪便性状、呼吸和精神状态。");
        addIfMissing(actions, "检查近期料水变化、饮水供应、猪舍温湿度和通风，保留异常粪便样本供兽医核实。");
        result.setRecommendedActions(actions.stream().limit(5).toList());
        if (result.getMonitoringItems() == null || result.getMonitoringItems().isEmpty()) {
            result.setMonitoringItems(List.of("持续记录发病数、死亡数、体温、采食及腹泻或呕吐变化。"));
        }
        if (result.getVeterinarianTriggers() == null || result.getVeterinarianTriggers().isEmpty()) {
            result.setVeterinarianTriggers(List.of("死亡增加、症状快速扩散、持续高热、明显脱水，或出现呼吸和神经异常时尽快联系兽医。"));
        }
    }

    private List<String> filterUnsafeItems(List<String> items) {
        if (items == null) return new ArrayList<>();
        return items.stream()
                .filter(StringUtils::isNotBlank)
                .filter(item -> !containsAny(item, "治疗", "用药", "抗生素", "抗菌药", "缓泻", "药物", "剂量", "疫苗", "接种", "注射"))
                .limit(5)
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
    }

    private void addIfMissing(List<String> values, String item) {
        if (!values.contains(item)) values.add(item);
    }

    private HealthDecisionResultVo parseDecision(String output) {
        if (StringUtils.isBlank(output)) return null;
        try {
            JsonNode root = objectMapper.readTree(extractJsonObject(output));
            String summary = textValue(root, "healthSummary");
            List<String> directions = stringList(root, "attentionDirections");
            List<String> actions = stringList(root, "recommendedActions");
            List<String> monitoring = stringList(root, "monitoringItems");
            List<String> vetTriggers = stringList(root, "veterinarianTriggers");
            boolean hasModelContent = StringUtils.isNotBlank(summary) || !directions.isEmpty()
                    || !actions.isEmpty() || !monitoring.isEmpty() || !vetTriggers.isEmpty();
            if (!root.isObject() || !hasModelContent) return null;
            return HealthDecisionResultVo.builder()
                    .healthSummary(summary)
                    .attentionDirections(directions)
                    .recommendedActions(actions)
                    .monitoringItems(monitoring)
                    .veterinarianTriggers(vetTriggers)
                    .build();
        } catch (JsonProcessingException exception) {
            log.debug("健康辅助决策 JSON 解析失败: {}", exception.getMessage());
            return null;
        }
    }

    private List<HealthKnowledgeSourceVo> extractSources(List<Document> documents) {
        Map<String, HealthKnowledgeSourceVo> sources = new LinkedHashMap<>();
        for (Document document : documents) {
            String name = metadataText(document, "filename");
            if (StringUtils.isBlank(name)) name = metadataText(document, "source");
            if (StringUtils.isBlank(name)) continue;
            String sourceKey = name;
            String excerpt = sourceExcerpt(document.getContent());
            if (excerpt.length() > 180) excerpt = excerpt.substring(0, 180) + "…";
            String displayName = SOURCE_DISPLAY_NAMES.getOrDefault(name, name);
            sources.putIfAbsent(sourceKey, HealthKnowledgeSourceVo.builder()
                    .name(displayName)
                    .excerpt(excerpt)
                    .build());
        }
        return new ArrayList<>(sources.values());
    }

    private String sourceExcerpt(String content) {
        if (StringUtils.isBlank(content)) return "该来源暂未提取到可展示摘要。";
        long privateUseCharacters = content.chars()
                .filter(character -> character >= 0xE000 && character <= 0xF8FF)
                .count();
        if (privateUseCharacters >= 3 || content.indexOf('\uFFFD') >= 0) {
            return "该来源为扫描版资料，文本提取排版质量较低，请结合原始知识库文件核实。";
        }
        String excerpt = content.replaceAll("[\\uE000-\\uF8FF]", "")
                .replaceAll("\\s+", " ").trim();
        return StringUtils.isBlank(excerpt) ? "该来源暂未提取到可展示摘要。" : excerpt;
    }

    private String metadataText(Document document, String key) {
        Object value = document.getMetadata().get(key);
        return value == null ? null : value.toString().trim();
    }

    private CaseContext loadOwnedContext(Long caseId) {
        if (caseId == null) LinyiException.cast("病例 ID 不能为空");
        Integer userId = Integer.valueOf(StpUtil.getLoginId().toString());
        HealthCase healthCase = healthCaseMapper.selectOne(new LambdaQueryWrapper<HealthCase>()
                .eq(HealthCase::getId, caseId)
                .eq(HealthCase::getUserId, userId));
        if (healthCase == null) LinyiException.cast("健康病例不存在或无权访问");
        HealthEvent healthEvent = healthEventMapper.selectOne(new LambdaQueryWrapper<HealthEvent>()
                .eq(HealthEvent::getCaseId, caseId)
                .orderByDesc(HealthEvent::getEventTime)
                .orderByDesc(HealthEvent::getId)
                .last("LIMIT 1"));
        if (healthEvent == null) LinyiException.cast("健康病例缺少健康事件");
        return new CaseContext(healthCase, healthEvent, readPayload(healthEvent.getPayloadJson()));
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
            throw new LinyiException("辅助决策结果序列化失败");
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new LinyiException("辅助决策上下文序列化失败");
        }
    }

    private String extractJsonObject(String output) {
        String cleaned = output.trim()
                .replaceFirst("(?is)^```(?:json)?\\s*", "")
                .replaceFirst("(?is)\\s*```$", "");
        int start = cleaned.indexOf('{');
        int end = cleaned.lastIndexOf('}');
        return start >= 0 && end > start ? cleaned.substring(start, end + 1) : cleaned;
    }

    private String textValue(JsonNode root, String field) {
        JsonNode value = root.get(field);
        return value != null && value.isTextual() && StringUtils.isNotBlank(value.asText())
                ? value.asText().trim() : null;
    }

    private List<String> stringList(JsonNode root, String field) {
        JsonNode value = root.get(field);
        if (value == null || value.isNull()) return new ArrayList<>();
        List<String> items = new ArrayList<>();
        if (value.isArray()) {
            value.forEach(node -> {
                if (node.isTextual() && StringUtils.isNotBlank(node.asText()) && items.size() < 5) {
                    items.add(node.asText().trim());
                }
            });
        } else if (value.isTextual() && StringUtils.isNotBlank(value.asText())) {
            items.add(value.asText().trim());
        }
        return items;
    }

    private String abbreviate(String value) {
        String normalized = StringUtils.defaultString(value).replaceAll("\\s+", " ").trim();
        return normalized.length() <= 1000 ? normalized : normalized.substring(0, 1000) + "...";
    }

    private LinyiException modelUnavailable(String prefix, Exception exception) {
        String detail = StringUtils.defaultString(exception.getMessage());
        log.error("{}: {}", prefix, detail, exception);
        if (containsAny(detail, "11434", "/api/chat", "/api/embed", "Connection refused", "connect", "I/O error")) {
            return new LinyiException(prefix + "：Ollama 服务不可用，请启动 11434 端口并确认模型已安装后重试");
        }
        return new LinyiException(prefix + "，请稍后重试");
    }

    private boolean containsAny(String text, String... values) {
        for (String value : values) if (text.contains(value)) return true;
        return false;
    }

    private String value(Object value) {
        return value == null ? "未知" : value.toString();
    }

    private String booleanValue(Boolean value) {
        return value == null ? "未知" : value ? "是" : "否";
    }

    private record CaseContext(HealthCase healthCase, HealthEvent healthEvent, HealthEventPayloadVo payload) {
    }
}
