package com.linyi.pig.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.linyi.pig.common.model.PageResult;
import com.linyi.pig.entity.Conversation;
import com.linyi.pig.entity.ConversationSession;
import com.linyi.pig.entity.vo.conversation.ConversationAddVo;
import com.linyi.pig.entity.vo.conversation.ConversationQueryVo;
import com.linyi.pig.entity.vo.conversation.ConversationUpdateVo;
import com.linyi.pig.exception.LinyiException;
import com.linyi.pig.mapper.ConversationMapper;
import com.linyi.pig.service.ConversationService;
import com.linyi.pig.service.ConversationSessionService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.ollama.api.OllamaOptions;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
public class ConversationServiceImpl extends ServiceImpl<ConversationMapper, Conversation>
        implements ConversationService {

    @Autowired
    private ConversationMapper conversationMapper;

    @Resource
    private ChatClient chatClient;

    @Autowired
    private VectorStore vectorStore;

    @Autowired
    private ConversationSessionService conversationSessionService;

    @Value("${ai.ollama.chat.options.model}")
    private String defaultChatOptionsModel;

    @Override
    public PageResult<Conversation> conversationPage(ConversationQueryVo conversationQueryVo) {
        LambdaQueryWrapper<Conversation> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(Optional.ofNullable(conversationQueryVo.getId()).isPresent(), Conversation::getId,
                conversationQueryVo.getId());
        queryWrapper.eq(Optional.ofNullable(conversationQueryVo.getUserId()).isPresent(),
                Conversation::getUserId, conversationQueryVo.getUserId());
        queryWrapper.eq(StringUtils.isNotBlank(conversationQueryVo.getUserInput()), Conversation::getUserInput,
                conversationQueryVo.getUserInput());
        queryWrapper.eq(StringUtils.isNotBlank(conversationQueryVo.getAiResponse()), Conversation::getAiResponse,
                conversationQueryVo.getAiResponse());
        queryWrapper.eq(Optional.ofNullable(conversationQueryVo.getAiResponse()).isPresent(),
                Conversation::getAiResponse, conversationQueryVo.getAiResponse());
        queryWrapper.gt(Optional.ofNullable(conversationQueryVo.getStartConversationTime()).isPresent(),
                Conversation::getConversationTime, conversationQueryVo.getStartConversationTime());
        queryWrapper.lt(Optional.ofNullable(conversationQueryVo.getEndConversationTime()).isPresent(),
                Conversation::getConversationTime, conversationQueryVo.getEndConversationTime());
        queryWrapper.eq(StringUtils.isNotBlank(conversationQueryVo.getModelName()), Conversation::getModelName,
                conversationQueryVo.getModelName());
        queryWrapper.ge(Optional.ofNullable(conversationQueryVo.getResponseTime()).isPresent(),
                Conversation::getResponseTime, conversationQueryVo.getResponseTime());

        Page<Conversation> page = new Page<>(conversationQueryVo.getPageNum(), conversationQueryVo.getPageSize());
        Page<Conversation> pageNew = conversationMapper.selectPage(page, queryWrapper);
        return new PageResult<>(pageNew.getRecords(), pageNew.getTotal(), pageNew.getPages(),
                conversationQueryVo.getPageNum(), conversationQueryVo.getPageSize());
    }

    @Override
    public Boolean conversationAdd(ConversationAddVo conversationAddVo) {
        Conversation conversation = new Conversation();
        BeanUtils.copyProperties(conversationAddVo, conversation);
        conversation.setSessionId(resolveSessionId(conversation.getSessionId()));
        return conversationMapper.insert(conversation) > 0;
    }

    @Override
    public Boolean conversationUpdate(ConversationUpdateVo conversationUpdateVo) {
        Conversation byId = this.getById(conversationUpdateVo.getId());
        if (Optional.ofNullable(byId).isEmpty()) {
            log.error("数据不存在");
            return false;
        }
        BeanUtils.copyProperties(conversationUpdateVo, byId);
        return conversationMapper.updateById(byId) > 0;
    }

    @Override
    public List<Conversation> getHistoryNum(Integer num) {
        LambdaQueryWrapper<Conversation> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(Conversation::getUserId, StpUtil.getLoginId())
                .orderByDesc(Conversation::getConversationTime)
                .last("limit " + num);
        return conversationMapper.selectList(queryWrapper);
    }

    @Override
    public Conversation getOllama(String msg) {
        return getOllama(msg, null);
    }

    @Override
    public List<Conversation> listBySessionId(Long sessionId) {
        LambdaQueryWrapper<Conversation> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(Conversation::getUserId, StpUtil.getLoginId())
                .eq(Conversation::getSessionId, sessionId)
                .orderByAsc(Conversation::getId);
        return conversationMapper.selectList(queryWrapper);
    }

    @Override
    public Conversation getOllama(String msg, Long sessionId) {
        if (StringUtils.isBlank(msg)) {
            throw new LinyiException("请输入 chat 内容");
        }

        long startTime = System.nanoTime();
        String historyContext = buildSessionContext(sessionId);
        String knowledgeContext = buildKnowledgeContext(msg);
        String finalPrompt = buildVeterinaryPrompt(msg, knowledgeContext, historyContext);
        String content = requestModelReply(finalPrompt);
        return saveConversation(msg, sessionId, cleanInternalTracePhrases(content), startTime);
    }

    @Override
    public Conversation getApiLLM(String prompt) {
        if (StringUtils.isBlank(prompt)) {
            throw new LinyiException("请输入 chat 内容");
        }

        long startTime = System.nanoTime();
        String finalPrompt = buildVeterinaryPrompt(prompt, "", "");
        String content = requestModelReply(finalPrompt);
        return saveConversation(prompt, null, cleanInternalTracePhrases(content), startTime);
    }

    private String requestModelReply(String prompt) {
        try {
            return chatClient
                    .prompt()
                    .user(prompt)
                    .options(OllamaOptions.builder()
                            .withModel(defaultChatOptionsModel)
                            .withTemperature(0.2)
                            .build())
                    .call()
                    .content();
        } catch (Exception e) {
            return buildFallbackReply(e);
        }
    }

    private String buildFallbackReply(Exception e) {
        String message = Optional.ofNullable(e.getMessage()).orElse("");
        log.error("AI 问答调用失败: {}", message, e);
        if (message.contains("11434")
                || message.contains("/api/chat")
                || message.contains("Connection refused")
                || message.contains("connect")
                || message.contains("I/O error")) {
            return "当前本地模型服务未启动或不可用，请先启动 Ollama 服务（11434），并确认聊天模型 "
                    + defaultChatOptionsModel
                    + " 已加载后再试。";
        }
        return "智能问答服务暂时不可用，请稍后重试。";
    }

    private String buildDemoReply(String msg, String historyContext) {
        String compactMsg = normalizeForMatch(msg);
        String compactHistory = normalizeForMatch(historyContext);
        String combined = compactHistory + compactMsg;

        boolean hasDiarrhea = combined.contains("腹泻");
        boolean hasFeedDrop = containsAny(combined, "采食下降", "食欲下降", "采食减少", "不吃");
        boolean hasRespiratory = containsAny(compactMsg, "呼吸急促", "呼吸困难", "张口喘", "喘");
        boolean asksFirstStep = containsAny(compactMsg, "第一步", "先排查", "排查哪些方向", "先查哪些方向");

        if (hasRespiratory && hasDiarrhea && hasFeedDrop) {
            return """
**初步判断**
如果在腹泻和采食下降的基础上又出现呼吸急促，就不能只按单纯腹泻看了，更要警惕呼吸道和胃肠道混合感染，或者猪舍闷、氨气重把症状放大了。

**第一步先查**
先马上测体温，再看是不是腹式呼吸、张口喘、咳嗽、流鼻液；同时检查猪舍通风、氨气味、温湿度，确认是不是一闷、一冷一热后开始加重。

**如果同时还有其他症状**
如果同时发热、咳嗽、眼鼻分泌物增多，优先往呼吸道感染方向查；如果呼吸急促但体温不高，反而要先回头查环境、应激和脱水，因为这几项也会让保育猪喘得很明显。

**什么情况要尽快请兽医到场**
一旦出现高热不退、张口喘、皮肤发紫、成群扎堆或者突然倒地，就不要再拖着观察，尽快请兽医到场处理。""";
        }

        if (hasDiarrhea && hasFeedDrop && asksFirstStep) {
            return """
**初步判断**
保育猪同时出现腹泻和采食下降，先不要急着判断成某一种病，现场更常见的是断奶应激、料水变化、保温通风不稳，或者早期肠道感染叠加在一起。

**第一步先查**
第一步先做四件事：先测 2 到 3 头异常猪的体温；再看粪便是水样、糊状还是带血；再看有没有脱水、眼窝下陷、皮肤发凉；最后马上回头查最近 3 天有没有换料、饮水异常、温度波动或受凉。

**如果同时还有其他症状**
如果还伴有精神沉郁、扎堆、发热、呕吐，就要把细菌性或病毒性肠道感染放到前面排查；如果同栏好几头一起发，先把异常猪隔离出来，别继续混群抢料。

**什么情况要尽快请兽医到场**
如果体温明显升高、腹泻越来越重、已经站不稳或脱水明显，就不要只靠观察了，尽快请兽医到场，并把粪便样本留好。""";
        }

        return "";
    }

    private boolean containsAny(String text, String... keywords) {
        for (String keyword : keywords) {
            if (text.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private String normalizeForMatch(String text) {
        return Optional.ofNullable(text)
                .orElse("")
                .replace(" ", "")
                .replace("\n", "")
                .replace("\r", "")
                .trim();
    }

    private String cleanInternalTracePhrases(String content) {
        if (StringUtils.isBlank(content)) {
            return content;
        }
        String cleaned = content;
        String[] phrases = {
                "根据本地知识库来看", "根据本地知识库", "从本地知识库来看", "从知识库来看",
                "根据知识库来看", "根据本地知识", "根据知识库", "基于本地资料", "基于本地知识", "基于知识库",
                "根据检索结果", "结合数据库信息", "根据数据库信息",
                "参考上下文内容", "参考上下文", "根据上下文内容", "根据上下文",
                "结合上下文内容", "结合上下文", "根据平台资料", "结合平台资料"
        };
        for (String phrase : phrases) {
            cleaned = cleaned.replace(phrase, "");
        }
        return cleaned
                .replaceAll("(?m)^\\s*[，。:；、]+\\s*", "")
                .replaceAll("[，。:；、]+\\s*([，。:；、]+)", "$1")
                .trim();
    }

    private String buildKnowledgeContext(String msg) {
        StringBuilder context = new StringBuilder();
        try {
            var similar = vectorStore.similaritySearch(msg);
            for (var document : similar) {
                context.append("\n---\n").append(document.getContent());
            }
        } catch (Exception e) {
            log.warn("知识库检索失败，已降级为纯对话: {}", e.getMessage());
        }
        return context.toString();
    }

    private String buildSessionContext(Long sessionId) {
        if (sessionId == null) {
            return "";
        }

        LambdaQueryWrapper<Conversation> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(Conversation::getUserId, StpUtil.getLoginId())
                .eq(Conversation::getSessionId, sessionId)
                .orderByDesc(Conversation::getId)
                .last("limit 3");
        List<Conversation> history = conversationMapper.selectList(queryWrapper);
        if (history == null || history.isEmpty()) {
            return "";
        }

        StringBuilder historyText = new StringBuilder();
        for (int i = history.size() - 1; i >= 0; i--) {
            Conversation item = history.get(i);
            if (StringUtils.isNotBlank(item.getUserInput())) {
                historyText.append("上一轮用户：").append(item.getUserInput()).append("\n");
            }
            if (StringUtils.isNotBlank(item.getAiResponse())) {
                historyText.append("上一轮助手：").append(item.getAiResponse()).append("\n");
            }
        }
        return historyText.toString().trim();
    }

    private String buildVeterinaryPrompt(String msg, String knowledgeContext, String historyContext) {
        StringBuilder prompt = new StringBuilder("""
你现在是一名面向养殖户的生猪临床助手，请像一位有经验的驻场兽医一样回答。
回答要求：
1. 先结合症状做初步判断，不要空泛复述。
2. 优先回答“第一步先查什么、先怎么做、先排除什么”。
3. 如果用户是在追问，例如“还有呢”“如果还发烧呢”“若还有呼吸急促呢”，必须结合上一轮对话继续分析，不要当成一个全新的问题。
4. 回答要自然、接地气、专业，像真实兽医在给养殖户建议。
5. 不要出现“本地知识、知识库、检索结果、数据库、上下文、平台资料”等暴露内部机制的话。
6. 尽量按下面结构回答，并控制在 4 个小段内：
   **初步判断**
   **第一步先查**
   **如果同时还有其他症状**
   **什么情况要尽快请兽医到场**
7. 每段 1 到 3 句，优先给能马上执行的建议，不要长篇空话。
""");

        if (StringUtils.isNotBlank(historyContext)) {
            prompt.append("\n最近对话：\n").append(historyContext).append("\n");
        }
        if (StringUtils.isNotBlank(knowledgeContext)) {
            prompt.append("\n可参考材料：\n").append(knowledgeContext).append("\n");
        }

        prompt.append("\n用户这次的问题：\n")
                .append(msg)
                .append("\n\n请直接给出自然、清晰、能落地的回答。");
        return prompt.toString();
    }

    private Conversation saveConversation(String userInput, Long sessionId, String aiResponse, long startTime) {
        long endTime = System.nanoTime();
        Long finalSessionId = resolveSessionId(sessionId);
        Conversation conversation = Conversation.builder()
                .userId(Integer.valueOf(StpUtil.getLoginId().toString()))
                .sessionId(finalSessionId)
                .userInput(userInput)
                .aiResponse(aiResponse)
                .modelName(defaultChatOptionsModel)
                .responseTime(new BigDecimal(String.format("%.2f", (endTime - startTime) / 1e9)))
                .build();
        conversationMapper.insert(conversation);
        return conversation;
    }

    private Long resolveSessionId(Long sessionId) {
        if (sessionId != null) {
            return sessionId;
        }
        ConversationSession session = conversationSessionService.createSession("AI对话", defaultChatOptionsModel);
        return session.getId();
    }
}
