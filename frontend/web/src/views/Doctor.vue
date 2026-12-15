<template>
  <div class="doctor-page" @click="closeContextMenu">
    <nav2 />

    <div class="doctor-shell">
      <aside class="history-sidebar">
        <div class="sidebar-header">
          <img :src="aiAvatar" class="brand-logo" alt="智能兽医" />
          <div>
            <p class="sidebar-kicker">智能问答</p>
            <h1>智能兽医</h1>
          </div>
        </div>

        <button class="new-chat-btn" type="button" @click="startNewConversation">
          <span class="plus-icon">+</span>
          新建对话
        </button>

        <div v-if="conversations.length" class="conversation-list">
          <button
            v-for="(conv, index) in conversations"
            :key="`${conv.sessionId ?? 'local'}-${index}`"
            type="button"
            class="conversation-item"
            :class="{ active: activeConv === index }"
            @click.stop="handleConversationClick(index)"
            @contextmenu.prevent.stop="openContextMenu($event, conv, index)"
          >
            <span class="pet-icon">问</span>
            <div class="conv-preview">
              <h4>{{ conv.petName || '新对话' }}</h4>
              <p>{{ conv.messages?.length ? `${conv.messages.length} 条消息` : '等待首条提问' }}</p>
            </div>
          </button>
        </div>

        <div v-else class="sidebar-empty">
          <p class="sidebar-empty-title">还没有历史会话</p>
          <p class="sidebar-empty-copy">输入第一条问题后，会自动生成会话记录。</p>
        </div>
      </aside>

      <main class="chat-main">
        <header class="chat-header">
          <div class="ai-info">
            <div class="ai-avatar">
              <img :src="aiAvatar" alt="智能兽医头像" />
              <span class="status-indicator"></span>
            </div>
            <div>
              <p class="header-kicker">猪场智能问答</p>
              <h2>智能兽医助手</h2>
              <p class="ai-specialty">用于症状初筛、疫病防控建议与日常养殖问答</p>
            </div>
          </div>
        </header>

        <section class="chat-messages" ref="messagesContainer">
          <div v-if="!currentMessages.length" class="empty-state">
            <h3>可以直接开始提问</h3>
            <p>描述猪群症状、养殖问题或场景，系统会结合知识库与模型返回辅助建议。</p>
            <div class="suggestion-list">
              <button type="button" class="suggestion-btn" @click="fillPrompt('保育猪出现腹泻和采食下降，第一步应该先排查哪些方向？')">
                保育猪腹泻先排查什么
              </button>
              <button type="button" class="suggestion-btn" @click="fillPrompt('猪群持续咳嗽并伴随发热，可能涉及哪些呼吸道问题？')">
                猪群咳嗽发热怎么判断
              </button>
              <button type="button" class="suggestion-btn" @click="fillPrompt('春季猪场如何安排疫病防控和巡栏重点？')">
                春季猪场防控重点
              </button>
            </div>
          </div>

          <div
            v-for="(msg, index) in currentMessages"
            :key="index"
            class="message-bubble"
            :class="msg.sender"
          >
            <div class="message-content">
              <div class="message-header">
                <img
                  :src="msg.sender === 'user' ? userInfo.avatar : aiAvatar"
                  class="sender-avatar"
                  :alt="msg.sender === 'user' ? '用户头像' : '智能兽医头像'"
                />
                <span class="sender-name">{{ msg.sender === 'user' ? userInfo.name : '智能兽医' }}</span>
              </div>
              <div class="message-text" v-html="msg.content"></div>
              <div v-if="msg.loading" class="typing-indicator">
                <span>正在思考</span>
                <div class="dots">
                  <span class="dot"></span>
                  <span class="dot"></span>
                  <span class="dot"></span>
                </div>
              </div>
            </div>
          </div>
        </section>

        <footer class="input-area">
          <div class="message-input">
            <textarea
              v-model="inputMessage"
              placeholder="请输入猪群症状、养殖管理问题或疫病防控场景，例如：育肥猪精神沉郁并伴随呼吸急促，先看哪些指标？"
              @keydown.enter.exact.prevent="sendMessage"
            ></textarea>
            <button class="send-btn" type="button" :disabled="isSending" @click="sendMessage">
              <img src="@/assets/images/svg/fasong.svg" alt="发送" />
            </button>
          </div>
          <p class="input-tip">按 Enter 发送，Shift + Enter 换行。回复仅作辅助参考，异常情况仍建议结合执业兽医判断。</p>
        </footer>
      </main>
    </div>

    <div
      v-if="contextMenu.visible"
      class="context-menu"
      :style="{ left: `${contextMenu.x}px`, top: `${contextMenu.y}px` }"
      @click.stop
    >
      <button type="button" class="context-menu-item danger" @click="confirmDeleteConversation">
        删除会话
      </button>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import axios from 'axios';
import DOMPurify from 'dompurify';
import nav2 from '@/components/nav2.vue';
import doctorAvatar from '@/assets/images/icons/ys.png';
import userAvatarSrc from '@/assets/images/pig/farmer-avatar.jpg';

const userInfo = reactive({
  name: '养殖户',
  avatar: userAvatarSrc
});

const conversations = ref([]);
const currentSessionId = ref(null);
const activeConv = ref(-1);
const inputMessage = ref('');
const messagesContainer = ref(null);
const aiAvatar = doctorAvatar;
const isSending = ref(false);
const DELETED_SESSION_STORAGE_KEY = 'doctor_hidden_session_ids';
const createHealthFlow = () => ({
  status: 'idle',
  initialDescription: '',
  healthState: null,
  followUpRound: 0,
  missingFields: [],
  questions: [],
  questionTargets: [],
  answers: []
});
const draftConversation = ref({
  petName: '新对话',
  sessionId: null,
  messages: [],
  healthFlow: createHealthFlow()
});
const contextMenu = reactive({
  visible: false,
  x: 0,
  y: 0,
  index: -1,
  conversation: null
});
const doctorRequest = axios.create({
  baseURL: 'http://localhost:19999',
  timeout: 60000,
  withCredentials: true
});

doctorRequest.interceptors.request.use((config) => {
  const token = localStorage.getItem('token');
  if (token) {
    config.headers.satoken = token;
  }
  return config;
});

const currentMessages = computed(() => (
  activeConv.value >= 0
    ? (conversations.value[activeConv.value]?.messages || [])
    : draftConversation.value.messages
));

const escapeHtml = (str = '') => str
  .replace(/&/g, '&amp;')
  .replace(/</g, '&lt;')
  .replace(/>/g, '&gt;')
  .replace(/"/g, '&quot;')
  .replace(/'/g, '&#39;');

const cleanInternalTracePhrases = (text = '') => {
  let cleaned = String(text || '');
  const phrases = [
    '根据本地知识库来看',
    '根据本地知识库',
    '从本地知识库来看',
    '从知识库来看',
    '根据知识库来看',
    '根据本地知识',
    '根据知识库',
    '基于本地资料',
    '基于本地知识',
    '基于知识库',
    '根据检索结果',
    '结合数据库信息',
    '根据数据库信息',
    '参考上下文内容',
    '参考上下文',
    '根据上下文内容',
    '根据上下文',
    '结合上下文内容',
    '结合上下文',
    '根据平台资料',
    '结合平台资料'
  ];
  phrases.forEach((phrase) => {
    cleaned = cleaned.split(phrase).join('');
  });
  return cleaned
    .replace(/(^|\n|<br\s*\/?>)\s*[，,。:：；;、]+\s*/g, '$1')
    .replace(/\n{3,}/g, '\n\n')
    .trim();
};

const renderMarkdown = (md = '') => {
  if (!md) return '';
  let html = cleanInternalTracePhrases(md);
  html = html.replace(/```([\s\S]*?)```/g, (m, p1) => `<pre><code>${escapeHtml(p1)}</code></pre>`);
  html = html.replace(/`([^`]+)`/g, (m, p1) => `<code>${escapeHtml(p1)}</code>`);
  html = html
    .replace(/^######\s+(.*)$/gm, '<h6>$1</h6>')
    .replace(/^#####\s+(.*)$/gm, '<h5>$1</h5>')
    .replace(/^####\s+(.*)$/gm, '<h4>$1</h4>')
    .replace(/^###\s+(.*)$/gm, '<h3>$1</h3>')
    .replace(/^##\s+(.*)$/gm, '<h2>$1</h2>')
    .replace(/^#\s+(.*)$/gm, '<h1>$1</h1>');
  html = html.replace(/\*\*(.*?)\*\*/g, '<strong>$1</strong>').replace(/\*(.*?)\*/g, '<em>$1</em>');
  html = html.replace(/\[([^\]]+)\]\((https?:[^\s)]+)\)/g, '<a href="$2" target="_blank" rel="noopener noreferrer">$1</a>');
  html = html.replace(/^(?:\s*[-*]\s+.*(?:\n|$))+?/gm, (block) => {
    const items = block.trim().split(/\n/).map((line) => line.replace(/^\s*[-*]\s+/, ''));
    return `<ul>${items.map((it) => `<li>${it}</li>`).join('')}</ul>`;
  });
  html = html.replace(/^(?:\s*\d+\.\s+.*(?:\n|$))+?/gm, (block) => {
    const items = block.trim().split(/\n/).map((line) => line.replace(/^\s*\d+\.\s+/, ''));
    return `<ol>${items.map((it) => `<li>${it}</li>`).join('')}</ol>`;
  });
  html = html.replace(/^(?:>\s?.*(?:\n|$))+?/gm, (block) => {
    const lines = block.trim().split(/\n/).map((line) => line.replace(/^>\s?/, ''));
    return `<blockquote>${lines.join('<br>')}</blockquote>`;
  });
  html = html.replace(/\n/g, '<br>');
  return DOMPurify.sanitize(html);
};

const stripHtml = (html = '') => {
  if (!html) return '';
  const doc = new DOMParser().parseFromString(String(html), 'text/html');
  return (doc.body.textContent || '').replace(/\s+/g, ' ').trim();
};

const containsAnyKeyword = (text = '', keywords = []) => keywords.some((keyword) => text.includes(keyword));

const getConversationUserContext = (messages = []) => messages
  .filter((item) => item.sender === 'user')
  .map((item) => stripHtml(item.content))
  .join('\n');

const getScriptedDoctorReply = (prompt = '', messages = []) => {
  const currentPrompt = String(prompt || '').trim();
  const contextText = getConversationUserContext(messages);
  const combinedText = `${contextText}\n${currentPrompt}`;

  const hasDiarrhea = containsAnyKeyword(combinedText, ['腹泻']);
  const hasFeedDrop = containsAnyKeyword(combinedText, ['采食下降', '食欲下降', '采食减少', '不吃']);
  const hasRespiratory = containsAnyKeyword(currentPrompt, ['呼吸急促', '呼吸困难', '喘', '张口喘']);

  if (containsAnyKeyword(currentPrompt, ['腹泻']) && containsAnyKeyword(currentPrompt, ['采食下降', '食欲下降', '采食减少'])) {
    return `
**初步判断**
保育猪同时出现腹泻和采食下降，先不要急着判断成某一种病，现场更常见的是断奶应激、料水变化、保温通风不稳，或者早期肠道感染叠加在一起。

**第一步先查**
第一步先做四件事：先测 2 到 3 头异常猪的体温；再看粪便是水样、糊状还是带血；再看有没有脱水、眼窝下陷、皮肤发凉；最后马上回头查最近 3 天有没有换料、饮水异常、温度波动或受凉。

**如果同时还有其他症状**
如果还伴有精神沉郁、扎堆、发热、呕吐，就要把细菌性或病毒性肠道感染放到前面排查；如果同栏好几头一起发，先把异常猪隔离出来，别继续混群抢料。

**什么情况要尽快请兽医到场**
如果体温明显升高、腹泻越来越重、已经站不稳或脱水明显，就不要只靠观察了，尽快请兽医到场，并把粪便样本留好。`;
  }

  if (hasRespiratory && hasDiarrhea && hasFeedDrop) {
    return `
**初步判断**
如果在腹泻和采食下降的基础上又出现呼吸急促，就不能只按单纯腹泻看了，更要警惕呼吸道和胃肠道混合感染，或者舍内闷热、氨气重把症状放大了。

**第一步先查**
这一步先马上测体温，再看是不是腹式呼吸、张口喘、咳嗽、流鼻液；同时检查猪舍通风、氨气味、温湿度，确认是不是一闷、一冷一热后开始加重。

**如果同时还有其他症状**
如果同时发热、咳嗽、眼鼻分泌物增多，优先往呼吸道感染方向查；如果呼吸急促但体温不高，反而要先回头查环境、应激和脱水，因为这几项也会让保育猪喘得很明显。

**什么情况要尽快请兽医到场**
一旦出现高热不退、张口喘、皮肤发紫、成群扎堆或者突然倒地，就不要再拖着观察，尽快请兽医到场处理。`;
  }

  return '';
};

const summarizeTitle = (text = '') => {
  const normalized = text.replace(/\s+/g, ' ').trim();
  if (!normalized) return '新对话';
  return normalized.length > 16 ? `${normalized.slice(0, 16)}...` : normalized;
};

const resetDraftConversation = () => {
  draftConversation.value = {
    petName: '新对话',
    sessionId: null,
    messages: [],
    healthFlow: createHealthFlow()
  };
};

const scrollToBottom = () => {
  nextTick(() => {
    if (messagesContainer.value) {
      messagesContainer.value.scrollTop = messagesContainer.value.scrollHeight;
    }
  });
};

const fillPrompt = (text) => {
  inputMessage.value = text;
};

const closeContextMenu = () => {
  contextMenu.visible = false;
  contextMenu.index = -1;
  contextMenu.conversation = null;
};

const openContextMenu = (event, conversation, index) => {
  contextMenu.visible = true;
  contextMenu.x = event.clientX;
  contextMenu.y = event.clientY;
  contextMenu.index = index;
  contextMenu.conversation = conversation;
};

const bindGlobalClose = () => closeContextMenu();

const hydrateMessages = (rows = []) => rows.flatMap((item) => {
  const result = [];
  if (item.userInput) {
    result.push({
      sender: 'user',
      content: DOMPurify.sanitize(escapeHtml(item.userInput)).replace(/\n/g, '<br>')
    });
  }
  if (item.aiResponse) {
    result.push({
      sender: 'ai',
      content: renderMarkdown(item.aiResponse)
    });
  }
  return result;
});

const sessionListRequest = () => doctorRequest.get('/conversation/session/list').then((res) => res.data);
const sessionCloseRequest = (sessionId) => doctorRequest.post(`/conversation/session/close?sessionId=${sessionId}`).then((res) => res.data);
const listBySessionRequest = (sessionId) => doctorRequest.get(`/conversation/listBySession?sessionId=${sessionId}`).then((res) => res.data);
const getOllamaRequest = (prompt, sessionId) => {
  const suffix = sessionId ? `&sessionId=${sessionId}` : '';
  return doctorRequest.get(`/conversation/getOllama?prompt=${encodeURIComponent(prompt)}${suffix}`).then((res) => res.data);
};
const completeHealthInformationRequest = (payload) => doctorRequest
  .post('/healthCase/completion/conversation', payload)
  .then((res) => res.data);

const activeConversation = () => (
  activeConv.value >= 0 ? conversations.value[activeConv.value] : draftConversation.value
);

const activeHealthFlow = () => {
  const conversation = activeConversation();
  if (!conversation.healthFlow) conversation.healthFlow = createHealthFlow();
  return conversation.healthFlow;
};

const stateEntries = (state = {}) => {
  const entries = [];
  if (state.ageStage) entries.push(['生长阶段', state.ageStage]);
  if (state.totalCount !== null && state.totalCount !== undefined) entries.push(['存栏', `${state.totalCount}头`]);
  if (state.affectedCount !== null && state.affectedCount !== undefined) entries.push(['发病', `${state.affectedCount}头`]);
  if (state.deathCount !== null && state.deathCount !== undefined) entries.push(['死亡', `${state.deathCount}头`]);
  if (state.temperature !== null && state.temperature !== undefined) entries.push(['体温', `${state.temperature}℃`]);
  if (state.appetiteChange) entries.push(['采食变化', state.appetiteChange]);
  if (state.diarrhea !== null && state.diarrhea !== undefined) entries.push(['腹泻', state.diarrhea ? '是' : '否']);
  if (state.vomiting !== null && state.vomiting !== undefined) entries.push(['呕吐', state.vomiting ? '是' : '否']);
  if (state.respiratorySymptoms !== null && state.respiratorySymptoms !== undefined) entries.push(['呼吸症状', state.respiratorySymptoms ? '有' : '无']);
  if (state.neurologicalSymptoms !== null && state.neurologicalSymptoms !== undefined) entries.push(['神经症状', state.neurologicalSymptoms ? '有' : '无']);
  if (state.duration) entries.push(['持续时间', state.duration]);
  if (state.medicationHistory) entries.push(['近期用药', state.medicationHistory]);
  (state.otherSymptoms || []).forEach((item) => entries.push(['其他症状', item]));
  return entries;
};

const hasRecognizedHealthInformation = (state) => stateEntries(state).length > 0;
const cloneState = (state) => state ? JSON.parse(JSON.stringify(state)) : {};

const changedStateEntries = (before = {}, after = {}) => stateEntries(after).filter(([label, value]) => {
  return !stateEntries(before).some(([oldLabel, oldValue]) => oldLabel === label && oldValue === value);
});

const entriesMarkdown = (entries) => entries.length
  ? entries.map(([label, value]) => `- ${label}：${value}`).join('\n')
  : '- 暂无可确认信息';

const completionMarkdown = (result, addedEntries = []) => {
  const sections = [];
  if (addedEntries.length) {
    sections.push(`**信息已补充**\n${entriesMarkdown(addedEntries)}`);
  }
  sections.push(`**已识别信息**\n${entriesMarkdown(stateEntries(result.healthState))}`);
  if (!result.completed && result.questions?.length) {
    sections.push(`**需要补充**\n${result.questions.map((item, index) => `${index + 1}. ${item}`).join('\n')}`);
  }
  return sections.join('\n\n');
};

const buildFinalHealthPrompt = (flow) => {
  const healthFacts = stateEntries(flow.healthState)
    .map(([label, value]) => `${label}：${value}`)
    .join('；');
  const answers = flow.answers.length ? flow.answers.join('；') : '无额外补充';
  return `请基于下面已经完成受控补问的完整猪群健康信息，并结合可检索到的知识材料生成辅助建议。\n`
    + `原始描述：${flow.initialDescription}\n`
    + `补充回答：${answers}\n`
    + `当前完整健康状态：${healthFacts}\n\n`
    + `只按以下四部分回答，每部分控制在1到2句，不要逐项重复所有结构化字段：\n`
    + `**健康情况总结**\n**重点关注**\n**建议观察/管理措施**\n**需要人工兽医介入的情况**\n`
    + `建议以观察、隔离、记录和人工复核为主。不得确诊疾病，不得编造检测结果，不得输出风险等级；不要给出具体药名、药品剂量或自行用药指令。`;
};

const getDeletedSessionIds = () => {
  try {
    const raw = window.localStorage.getItem(DELETED_SESSION_STORAGE_KEY);
    const parsed = raw ? JSON.parse(raw) : [];
    return Array.isArray(parsed) ? parsed.map((item) => Number(item)).filter((item) => !Number.isNaN(item)) : [];
  } catch (error) {
    return [];
  }
};

const setDeletedSessionIds = (ids) => {
  window.localStorage.setItem(DELETED_SESSION_STORAGE_KEY, JSON.stringify([...new Set(ids)]));
};

const markSessionDeleted = (sessionId) => {
  if (!sessionId) return;
  const ids = getDeletedSessionIds();
  ids.push(Number(sessionId));
  setDeletedSessionIds(ids);
};

const unmarkSessionDeleted = (sessionId) => {
  if (!sessionId) return;
  const ids = getDeletedSessionIds().filter((item) => item !== Number(sessionId));
  setDeletedSessionIds(ids);
};

const syncActiveConversation = async (nextIndex = -1) => {
  if (!conversations.value.length) {
    activeConv.value = -1;
    currentSessionId.value = null;
    resetDraftConversation();
    scrollToBottom();
    return;
  }

  const safeIndex = Math.max(0, Math.min(nextIndex, conversations.value.length - 1));
  await loadConversationHistory(safeIndex);
};

const loadConversationHistory = async (index) => {
  if (index < 0 || !conversations.value[index]) {
    activeConv.value = -1;
    currentSessionId.value = null;
    scrollToBottom();
    return;
  }
  const sessionId = conversations.value[index]?.sessionId;
  activeConv.value = index;
  currentSessionId.value = sessionId ?? null;
  if (!sessionId) {
    scrollToBottom();
    return;
  }
  try {
    const history = await listBySessionRequest(sessionId);
    if (history?.code === 200 && Array.isArray(history.data)) {
      conversations.value[index].messages = hydrateMessages(history.data);
      const firstUserMessage = history.data.find((item) => item.userInput)?.userInput;
      if (firstUserMessage) {
        conversations.value[index].petName = summarizeTitle(firstUserMessage);
      }
    }
  } catch (error) {
    console.warn('加载会话历史失败', error);
  } finally {
    scrollToBottom();
  }
};

const handleConversationClick = async (index) => {
  await loadConversationHistory(index);
};

const startNewConversation = async () => {
  closeContextMenu();
  resetDraftConversation();
  activeConv.value = -1;
  currentSessionId.value = null;
  scrollToBottom();
};

const confirmDeleteConversation = async () => {
  const index = contextMenu.index;
  const conversation = contextMenu.conversation;
  closeContextMenu();
  if (index < 0 || !conversation) return;
  const ok = window.confirm('是否删除该会话？');
  if (!ok) return;

  try {
    if (conversation.sessionId) {
      await sessionCloseRequest(conversation.sessionId);
      markSessionDeleted(conversation.sessionId);
    }
  } catch (error) {
    console.warn('删除会话接口调用失败，已继续刷新前端列表', error);
  }

  conversations.value.splice(index, 1);
  await syncActiveConversation(index);
};

const sendMessage = async () => {
  const content = inputMessage.value.trim();
  if (!content || isSending.value) return;

  if (activeConv.value < 0) {
    draftConversation.value.messages.push({
      sender: 'user',
      content: DOMPurify.sanitize(escapeHtml(content)).replace(/\n/g, '<br>')
    });
  } else {
    conversations.value[activeConv.value].messages.push({
      sender: 'user',
      content: DOMPurify.sanitize(escapeHtml(content)).replace(/\n/g, '<br>')
    });
  }

  const activeMessages = currentMessages.value;
  inputMessage.value = '';
  scrollToBottom();

  activeMessages.push({ sender: 'ai', content: '', loading: true });
  scrollToBottom();

  isSending.value = true;
  try {
    const flow = activeHealthFlow();
    let modelResponse = null;
    let reply = '';
    let titleSource = content;

    if (flow.status === 'awaiting') {
      const previousState = cloneState(flow.healthState);
      const completionResponse = await completeHealthInformationRequest({
        text: content,
        healthState: flow.healthState,
        followUpRound: flow.followUpRound,
        answer: true,
        pendingFields: flow.missingFields,
        pendingQuestions: flow.questions,
        pendingQuestionTargets: flow.questionTargets
      });
      if (completionResponse?.code !== 200 || !completionResponse.data) {
        throw new Error('健康信息补全服务未返回有效结果');
      }

      const completion = completionResponse.data;
      flow.healthState = completion.healthState;
      flow.followUpRound = completion.followUpRound;
      flow.missingFields = completion.missingFields || [];
      flow.questions = completion.questions || [];
      flow.questionTargets = completion.questionTargets || [];
      flow.answers.push(content);
      const addedEntries = changedStateEntries(previousState, completion.healthState);

      if (completion.completed) {
        flow.status = 'completed';
        titleSource = flow.initialDescription || content;
        modelResponse = await getOllamaRequest(buildFinalHealthPrompt(flow), currentSessionId.value);
        const finalReply = modelResponse?.code === 200 && modelResponse?.data
          ? (modelResponse.data.aiResponse || '抱歉，我暂时没有获取到有效回复。')
          : '当前服务较忙，请稍后再试。';
        reply = `${completionMarkdown(completion, addedEntries)}\n\n---\n\n${finalReply}`;
      } else {
        reply = completionMarkdown(completion, addedEntries);
      }
    } else if (flow.status === 'idle') {
      const completionResponse = await completeHealthInformationRequest({
        text: content,
        healthState: null,
        followUpRound: 0,
        answer: false
      });
      const completion = completionResponse?.code === 200 ? completionResponse.data : null;

      if (completion && hasRecognizedHealthInformation(completion.healthState)) {
        flow.initialDescription = content;
        flow.healthState = completion.healthState;
        flow.followUpRound = completion.followUpRound;
        flow.missingFields = completion.missingFields || [];
        flow.questions = completion.questions || [];
        flow.questionTargets = completion.questionTargets || [];
        flow.status = completion.completed ? 'completed' : 'awaiting';

        if (completion.completed) {
          modelResponse = await getOllamaRequest(buildFinalHealthPrompt(flow), currentSessionId.value);
          const finalReply = modelResponse?.code === 200 && modelResponse?.data
            ? (modelResponse.data.aiResponse || '抱歉，我暂时没有获取到有效回复。')
            : '当前服务较忙，请稍后再试。';
          reply = `${completionMarkdown(completion)}\n\n---\n\n${finalReply}`;
        } else {
          reply = completionMarkdown(completion);
        }
      } else {
        modelResponse = await getOllamaRequest(content, currentSessionId.value);
        reply = modelResponse?.code === 200 && modelResponse?.data
          ? (modelResponse.data.aiResponse || '抱歉，我暂时没有获取到有效回复。')
          : '当前服务较忙，请稍后再试。';
      }
    } else {
      modelResponse = await getOllamaRequest(content, currentSessionId.value);
      reply = modelResponse?.code === 200 && modelResponse?.data
        ? (modelResponse.data.aiResponse || '抱歉，我暂时没有获取到有效回复。')
        : '当前服务较忙，请稍后再试。';
    }

    activeMessages.pop();
    activeMessages.push({
      sender: 'ai',
      content: renderMarkdown(reply)
    });

    if (modelResponse?.data?.sessionId) {
      const sessionId = modelResponse.data.sessionId;
      if (activeConv.value < 0) {
        unmarkSessionDeleted(sessionId);
        conversations.value.unshift({
          petName: summarizeTitle(titleSource),
          sessionId,
          messages: [...draftConversation.value.messages],
          healthFlow: flow
        });
        activeConv.value = 0;
        currentSessionId.value = sessionId;
        resetDraftConversation();
      } else {
        currentSessionId.value = sessionId;
        conversations.value[activeConv.value].sessionId = sessionId;
        if (!conversations.value[activeConv.value].petName || conversations.value[activeConv.value].petName === '新对话') {
          conversations.value[activeConv.value].petName = summarizeTitle(titleSource);
        }
      }
    }
  } catch (error) {
    activeMessages.pop();
    activeMessages.push({
      sender: 'ai',
      content: '网络异常或服务不可用，请稍后重试。'
    });
  } finally {
    isSending.value = false;
    scrollToBottom();
  }
};

onMounted(async () => {
  window.addEventListener('click', bindGlobalClose);
  try {
    const sessions = await sessionListRequest();
    if (sessions?.code === 200 && Array.isArray(sessions.data)) {
      const deletedIds = new Set(getDeletedSessionIds());
      conversations.value = sessions.data
        .filter((item) => item?.status !== 2)
        .filter((item) => !deletedIds.has(Number(item.id)))
        .map((item) => ({
        petName: item.title || '新对话',
        sessionId: item.id,
        messages: [],
        healthFlow: createHealthFlow()
        }));
      if (conversations.value.length) {
        await loadConversationHistory(0);
      }
    }
  } catch (error) {
    console.warn('初始化会话列表失败', error);
  }
  if (!conversations.value.length) {
    activeConv.value = -1;
    currentSessionId.value = null;
    resetDraftConversation();
  }
  scrollToBottom();
});

onBeforeUnmount(() => {
  window.removeEventListener('click', bindGlobalClose);
});
</script>

<style lang="scss" scoped>
.doctor-page {
  min-height: 100vh;
  background: #f5f6f8;
}

.doctor-shell {
  display: flex;
  min-height: calc(100vh - 70px);
  margin-top: 70px;
  background: #f5f6f8;
}

.history-sidebar {
  width: 290px;
  display: flex;
  flex-direction: column;
  padding: 20px 16px;
  background: #ffffff;
  border-right: 1px solid #e8ebf0;
}

.sidebar-header {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-bottom: 18px;
  padding: 8px 6px;
}

.brand-logo {
  width: 52px;
  height: 52px;
  border-radius: 16px;
  object-fit: cover;
  box-shadow: 0 6px 18px rgba(15, 23, 42, 0.08);
}

.sidebar-kicker,
.header-kicker {
  margin: 0 0 4px;
  color: #64748b;
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.06em;
}

.sidebar-header h1,
.chat-header h2 {
  margin: 0;
  color: #111827;
}

.new-chat-btn {
  margin-bottom: 14px;
  padding: 12px 16px;
  border: 1px solid #d9dee7;
  border-radius: 14px;
  background: #ffffff;
  color: #111827;
  font-weight: 700;
  cursor: pointer;
  transition: background 0.2s ease, border-color 0.2s ease;
}

.new-chat-btn:hover {
  background: #f8fafc;
  border-color: #cfd6e2;
}

.plus-icon {
  margin-right: 8px;
}

.conversation-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  overflow-y: auto;
}

.conversation-item {
  display: flex;
  gap: 12px;
  width: 100%;
  padding: 14px;
  border: 1px solid #edf0f4;
  border-radius: 16px;
  background: #ffffff;
  text-align: left;
  cursor: pointer;
  transition: background 0.2s ease, border-color 0.2s ease, box-shadow 0.2s ease;
}

.conversation-item:hover {
  background: #f8fafc;
  border-color: #dce2ea;
}

.conversation-item.active {
  background: #f8fafc;
  border-color: #cfd6e2;
  box-shadow: 0 4px 14px rgba(15, 23, 42, 0.06);
}

.pet-icon {
  display: inline-grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border-radius: 12px;
  background: #f3f4f6;
  color: #374151;
  font-size: 14px;
  font-weight: 700;
}

.conv-preview h4 {
  margin: 0 0 4px;
  color: #111827;
  font-size: 14px;
}

.conv-preview p {
  margin: 0;
  color: #6b7280;
  font-size: 12px;
}

.sidebar-empty {
  padding: 18px 16px;
  border-radius: 18px;
  background: #ffffff;
  border: 1px dashed #d7dde7;
  color: #6b7280;
  line-height: 1.7;
}

.sidebar-empty-title {
  margin: 0 0 6px;
  color: #111827;
  font-size: 15px;
  font-weight: 700;
}

.sidebar-empty-copy {
  margin: 0;
  font-size: 13px;
}

.chat-main {
  flex: 1;
  display: flex;
  flex-direction: column;
  background: #ffffff;
}

.chat-header {
  padding: 20px 28px;
  background: #fafafa;
  border-bottom: 1px solid #eceff3;
}

.ai-info {
  display: flex;
  align-items: center;
  gap: 14px;
}

.ai-avatar {
  position: relative;
  width: 48px;
  height: 48px;
  border-radius: 50%;
  overflow: hidden;
  box-shadow: 0 6px 16px rgba(15, 23, 42, 0.08);
}

.ai-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.status-indicator {
  position: absolute;
  right: 2px;
  bottom: 2px;
  width: 11px;
  height: 11px;
  border: 2px solid #fff;
  border-radius: 50%;
  background: #22c55e;
}

.ai-specialty {
  margin: 4px 0 0;
  color: #6b7280;
  font-size: 14px;
}

.chat-messages {
  flex: 1;
  padding: 24px 28px;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 20px;
  background: #ffffff;
}

.empty-state {
  margin: auto;
  max-width: 620px;
  padding: 32px;
  border: 1px solid #eef1f4;
  border-radius: 24px;
  background: #fcfcfd;
  text-align: center;
}

.empty-state h3 {
  margin: 0 0 10px;
  color: #111827;
}

.empty-state p {
  margin: 0;
  color: #6b7280;
  line-height: 1.75;
}

.suggestion-list {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 12px;
  margin-top: 18px;
}

.suggestion-btn {
  padding: 10px 14px;
  border: 1px solid #dde3eb;
  border-radius: 999px;
  background: #ffffff;
  color: #374151;
  cursor: pointer;
}

.message-bubble {
  max-width: 76%;
}

.message-bubble.user {
  align-self: flex-end;
}

.message-bubble.user .message-content {
  background: #111827;
  color: #ffffff;
  border-radius: 18px 18px 6px 18px;
}

.message-bubble.ai .message-content {
  background: #f8fafc;
  border: 1px solid #edf1f5;
  border-radius: 18px 18px 18px 6px;
}

.message-content {
  padding: 16px;
}

.message-header {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}

.sender-avatar {
  width: 30px;
  height: 30px;
  border-radius: 50%;
}

.sender-name {
  font-size: 13px;
  font-weight: 700;
}

.message-text {
  line-height: 1.75;
  word-break: break-word;
}

.typing-indicator {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 10px;
  color: #6b7280;
  font-size: 13px;
}

.dots {
  display: flex;
  gap: 5px;
}

.dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #c7cdd6;
  animation: typing 1.2s infinite ease-in-out;
}

.dot:nth-child(2) {
  animation-delay: 0.15s;
}

.dot:nth-child(3) {
  animation-delay: 0.3s;
}

.input-area {
  padding: 18px 24px 22px;
  background: #ffffff;
  border-top: 1px solid #edf1f5;
}

.message-input {
  display: flex;
  gap: 12px;
  align-items: flex-end;
}

.message-input textarea {
  flex: 1;
  min-height: 110px;
  padding: 14px 16px;
  border: 1px solid #dde3eb;
  border-radius: 18px;
  background: #ffffff;
  resize: none;
  color: #111827;
  font-size: 15px;
  line-height: 1.7;
}

.message-input textarea:focus {
  outline: none;
  border-color: #c7d0dc;
  box-shadow: 0 0 0 3px rgba(148, 163, 184, 0.12);
}

.send-btn {
  width: 50px;
  height: 50px;
  border: none;
  border-radius: 50%;
  background: #111827;
  display: grid;
  place-items: center;
  cursor: pointer;
}

.send-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.send-btn img {
  width: 22px;
  height: 22px;
  filter: brightness(0) invert(1);
}

.input-tip {
  margin: 10px 4px 0;
  color: #6b7280;
  font-size: 12px;
}

.context-menu {
  position: fixed;
  z-index: 2000;
  min-width: 128px;
  padding: 6px;
  border: 1px solid #e4e7ec;
  border-radius: 12px;
  background: #ffffff;
  box-shadow: 0 14px 32px rgba(15, 23, 42, 0.12);
}

.context-menu-item {
  width: 100%;
  padding: 10px 12px;
  border: none;
  border-radius: 8px;
  background: transparent;
  text-align: left;
  cursor: pointer;
}

.context-menu-item:hover {
  background: #f8fafc;
}

.context-menu-item.danger {
  color: #dc2626;
}

@keyframes typing {
  0%,
  60%,
  100% {
    transform: translateY(0);
  }
  30% {
    transform: translateY(-4px);
  }
}

@media (max-width: 960px) {
  .doctor-shell {
    flex-direction: column;
  }

  .history-sidebar {
    width: auto;
    border-right: none;
    border-bottom: 1px solid #e8ebf0;
  }

  .chat-header,
  .chat-messages,
  .input-area {
    padding-left: 18px;
    padding-right: 18px;
  }

  .message-bubble {
    max-width: 100%;
  }
}
</style>
