<template>
  <div class="health-page">
    <nav1 :show-search="false" />
    <nav2 />

    <main class="page-content continuous-page">
      <section class="page-heading compact-heading">
        <div>
          <h1>连续健康事件管理</h1>
          <p>记录猪群从初始发病到当前状态的关键变化，持续更新风险与管理提醒。</p>
        </div>
        <div class="header-actions">
          <el-button plain @click="historyDrawerVisible = true">历史病例</el-button>
          <el-button type="success" @click="createDialogVisible = true">新增健康事件</el-button>
        </div>
      </section>

      <template v-if="selectedDetail">
        <section class="status-card core-card" :class="overviewRiskClass" v-loading="loadingDetail">
          <div class="status-heading">
            <div>
              <h2>{{ displayCaseTitle }}</h2>
              <p>{{ displayCaseSubtitle }}</p>
            </div>
            <span class="latest-time">更新于 {{ selectedDetail.latestEvent?.eventTime || selectedDetail.firstEvent.eventTime }}</span>
          </div>

          <div class="status-metrics">
            <div><span>存栏</span><strong>{{ displayValue(selectedDetail.healthCase.totalCount, '头') }}</strong></div>
            <div><span>当前发病</span><strong>{{ displayValue(selectedDetail.payload.affectedCount, '头') }}</strong></div>
            <div><span>发病率</span><strong>{{ affectedRate }}</strong></div>
            <div><span>当前体温</span><strong>{{ displayValue(selectedDetail.payload.temperature, '℃') }}</strong></div>
            <div class="status-risk">
              <span>当前风险</span>
              <strong>{{ riskIcon(displayedRisk?.riskLevel) }} {{ displayedRisk?.riskLevel ? riskLabel(displayedRisk.riskLevel) : '待研判' }}</strong>
            </div>
          </div>

          <div class="compact-symptoms">
            <span>主要状态</span>
            <div v-if="primarySymptomTags.length">
              <span v-for="item in primarySymptomTags" :key="item">{{ item }}</span>
            </div>
            <small v-else>暂无已确认症状</small>
          </div>
        </section>

        <section class="trajectory-card core-card">
          <div class="core-heading">
            <div>
              <h2>健康变化轨迹</h2>
              <p>这群猪从最初到现在发生了什么变化</p>
            </div>
            <el-button type="success" :disabled="analysisBusy" @click="openFollowUpDialog">新增健康记录</el-button>
          </div>

          <div class="change-hero">
            <div><span>初始发病</span><strong>{{ displayValue(initialPayload?.affectedCount, '头') }}</strong></div>
            <span class="change-arrow">→</span>
            <div><span>当前发病</span><strong>{{ displayValue(selectedDetail.payload.affectedCount, '头') }}</strong></div>
            <div v-if="totalAffectedChange !== null" class="change-total">
              <span>累计变化</span><strong>{{ signedCount(totalAffectedChange) }}头</strong>
            </div>
          </div>

          <div class="change-facts">
            <span>发病：{{ displayValue(initialPayload?.affectedCount) }} → {{ displayValue(selectedDetail.payload.affectedCount) }}</span>
            <span>死亡：{{ displayValue(initialPayload?.deathCount) }} → {{ displayValue(selectedDetail.payload.deathCount) }}</span>
            <span>体温：{{ displayValue(selectedDetail.payload.temperature, '℃') }}</span>
            <span>风险：{{ riskChangeText }}</span>
          </div>

          <el-timeline class="compact-timeline">
            <el-timeline-item
              v-for="(item, index) in selectedDetail.timeline || []"
              :key="item.event.id"
              :timestamp="item.event.eventTime"
              placement="top"
              :type="item.event.eventType === 'INITIAL' ? 'primary' : 'success'"
              size="large"
            >
              <div class="compact-event">
                <div class="event-heading">
                  <div>
                    <b>{{ eventTypeLabel(item.event.eventType) }}</b>
                    <strong>{{ item.event.eventType === 'INITIAL' ? '初始健康状态' : '后续健康变化' }}</strong>
                  </div>
                  <el-tag v-if="item.event.riskLevel" size="small" :type="riskTagType(item.event.riskLevel)">
                    {{ timelineRiskText(item, index) }}
                  </el-tag>
                </div>
                <p>{{ item.payload.changeDescription || item.payload.symptomDescription }}</p>
                <div class="event-facts">
                  <span>发病 {{ displayValue(item.payload.affectedCount, '头') }}</span>
                  <span v-if="item.payload.affectedCountChange">变化 {{ signedCount(item.payload.affectedCountChange) }}头</span>
                  <span>死亡 {{ displayValue(item.payload.deathCount, '头') }}</span>
                  <span>体温 {{ displayValue(item.payload.temperature, '℃') }}</span>
                </div>
              </div>
            </el-timeline-item>
          </el-timeline>

          <el-collapse class="quiet-collapse">
            <el-collapse-item title="查看完整健康信息" name="health-detail">
              <el-descriptions :column="2" border>
                <el-descriptions-item label="栏舍/猪群">{{ selectedDetail.healthCase.penName }}</el-descriptions-item>
                <el-descriptions-item label="生长阶段">{{ selectedDetail.healthCase.ageStage || '—' }}</el-descriptions-item>
                <el-descriptions-item label="存栏 / 发病 / 死亡">{{ selectedDetail.healthCase.totalCount }} / {{ selectedDetail.payload.affectedCount }} / {{ selectedDetail.payload.deathCount }} 头</el-descriptions-item>
                <el-descriptions-item label="体温">{{ displayValue(selectedDetail.payload.temperature, '℃') }}</el-descriptions-item>
                <el-descriptions-item label="采食变化">{{ selectedDetail.payload.feedIntakeChange || '—' }}</el-descriptions-item>
                <el-descriptions-item label="腹泻 / 呕吐">{{ booleanText(selectedDetail.payload.diarrhea) }} / {{ booleanText(selectedDetail.payload.vomiting) }}</el-descriptions-item>
                <el-descriptions-item label="呼吸 / 神经症状">{{ booleanText(selectedDetail.payload.respiratorySymptoms) }} / {{ booleanText(selectedDetail.payload.neurologicalSymptoms) }}</el-descriptions-item>
                <el-descriptions-item label="持续时间">{{ selectedDetail.payload.symptomDuration || '—' }}</el-descriptions-item>
                <el-descriptions-item label="症状描述" :span="2">{{ selectedDetail.payload.symptomDescription }}</el-descriptions-item>
                <el-descriptions-item label="用药情况" :span="2">{{ selectedDetail.payload.medication || '—' }}</el-descriptions-item>
                <el-descriptions-item label="其他症状" :span="2">{{ listText(selectedDetail.payload.otherSymptoms) }}</el-descriptions-item>
              </el-descriptions>
            </el-collapse-item>
          </el-collapse>
        </section>

        <section class="risk-card-simple core-card" :class="`risk-${(displayedRisk?.riskLevel || 'insufficient').toLowerCase()}`">
          <div class="core-heading">
            <div><h2>当前风险</h2><p>基于当前健康事实的辅助分级</p></div>
            <el-button v-if="!displayedRisk" type="warning" plain :disabled="analysisBusy" :loading="assessingRisk" @click="assessRisk">开始风险研判</el-button>
          </div>

          <template v-if="displayedRisk">
            <div class="risk-summary-row">
              <div class="risk-badge-large">
                <span>{{ riskIcon(displayedRisk.riskLevel) }}</span>
                <strong>{{ displayedRisk.riskLevel ? riskLabel(displayedRisk.riskLevel) : '信息不足' }}</strong>
              </div>
              <div>
                <h3>主要依据</h3>
                <div class="compact-tags">
                  <span v-for="item in primaryRiskEvidence" :key="item">{{ item }}</span>
                </div>
              </div>
              <div>
                <h3>尚需关注</h3>
                <div class="attention-tags">
                  <span v-for="item in displayedRisk.missingFields || []" :key="item">{{ item }}</span>
                  <span v-if="!displayedRisk.missingFields?.length" class="attention-clear">当前无待补充关键项</span>
                </div>
              </div>
            </div>

            <el-collapse class="quiet-collapse risk-detail-collapse">
              <el-collapse-item title="查看详细判断依据" name="risk-detail">
                <div class="risk-detail-grid">
                  <div><h4>风险原因</h4><ul><li v-for="item in displayedRisk.reasons" :key="item">{{ item }}</li></ul></div>
                  <div><h4>规则判断依据</h4><div class="compact-tags"><span v-for="item in riskEvidenceTags" :key="item">{{ item }}</span></div></div>
                </div>
              </el-collapse-item>
            </el-collapse>
            <p class="safety-note">{{ displayedRisk.disclaimer }}</p>
          </template>
          <el-empty v-else :image-size="48" description="尚未生成当前风险结果" />
        </section>

        <section class="reminder-card core-card">
          <div class="core-heading">
            <div><h2>当前管理提醒</h2><p>根据当前病例已有辅助决策提取</p></div>
            <el-button v-if="!displayedDecision" type="primary" plain :disabled="!displayedRisk || analysisBusy" :loading="generatingDecision" @click="generateDecision">生成管理提醒</el-button>
          </div>

          <ul v-if="managementReminders.length" class="reminder-list">
            <li v-for="item in managementReminders" :key="item"><span>✓</span>{{ item }}</li>
          </ul>
          <el-empty v-else :image-size="48" description="完成风险研判后可生成当前管理提醒" />

          <div class="reminder-footer">
            <el-button class="vet-link" type="success" plain @click="router.push('/doctor')">查看智能兽医分析 →</el-button>
          </div>

          <el-collapse v-if="displayedDecision" class="quiet-collapse">
            <el-collapse-item title="查看详细分析" name="decision-detail">
              <div class="decision-detail-grid">
                <div><h4>健康状态总结</h4><p>{{ displayedDecision.healthSummary }}</p></div>
                <div><h4>关注方向（非确诊）</h4><ul><li v-for="item in displayedDecision.attentionDirections" :key="item">{{ item }}</li></ul></div>
                <div><h4>兽医介入条件</h4><ul><li v-for="item in displayedDecision.veterinarianTriggers" :key="item">{{ item }}</li></ul></div>
              </div>
              <div class="source-list compact-sources" v-if="displayedDecision.sources?.length">
                <div v-for="source in displayedDecision.sources" :key="source.name" class="source-item">
                  <span class="source-icon">文</span>
                  <div><strong>{{ sourceDisplayName(source.name) }}</strong><p>{{ source.excerpt }}</p></div>
                </div>
              </div>
              <p class="safety-note">{{ displayedDecision.disclaimer }}</p>
            </el-collapse-item>
          </el-collapse>
        </section>

        <section class="analysis-tools">
          <el-collapse>
            <el-collapse-item title="完善事件信息" name="analysis-tools">
              <div class="tool-actions">
                <el-button type="success" :disabled="analysisBusy" :loading="completing" @click="startCompletion">{{ completing ? '模型分析中' : '开始智能信息补全' }}</el-button>
                <el-button type="warning" plain :disabled="analysisBusy" :loading="assessingRisk" @click="assessRisk">{{ assessingRisk ? '风险计算中' : '重新风险研判' }}</el-button>
                <el-button type="primary" plain :disabled="!displayedRisk || analysisBusy" :loading="generatingDecision" @click="generateDecision">{{ generatingDecision ? '知识检索与生成中' : '重新生成辅助决策' }}</el-button>
              </div>

              <el-alert v-if="analysisBusy" class="analysis-wait-alert" title="正在调用模型或更新分析，请等待当前操作完成，不要重复提交。" type="info" :closable="false" show-icon />

              <div v-if="completionResult" class="completion-inline">
                <div class="completion-inline-heading">
                  <strong>智能信息补全</strong>
                  <el-tag :type="completionResult.completed ? 'success' : 'warning'">{{ completionResult.completed ? '信息采集完成' : `补问 ${completionResult.followUpRound}/${completionResult.maxFollowUpRounds}` }}</el-tag>
                </div>
                <el-alert :title="completionResult.questionText" :type="completionResult.completed ? 'success' : 'warning'" :closable="false" show-icon />
                <div v-if="!completionResult.completed" class="answer-box">
                  <el-input v-model="completionAnswer" type="textarea" :rows="3" maxlength="500" show-word-limit placeholder="请用自然语言回答；如果不知道，也可以直接填写“不知道”" />
                  <el-button type="success" :disabled="analysisBusy" :loading="submittingAnswer" @click="submitCompletionAnswer">{{ submittingAnswer ? '模型分析中' : '提交补充回答' }}</el-button>
                </div>
              </div>
            </el-collapse-item>
          </el-collapse>
        </section>
      </template>

      <section v-else class="empty-demo core-card">
        <h2>还没有可展示的健康病例</h2>
        <p>新建健康事件，或从历史病例中选择一条记录。</p>
        <div><el-button type="success" @click="createDialogVisible = true">新增健康事件</el-button><el-button @click="historyDrawerVisible = true">历史病例</el-button></div>
      </section>
    </main>

    <el-drawer v-model="historyDrawerVisible" title="历史健康病例" size="min(420px, 92vw)">
      <div class="drawer-heading">
        <span>共 {{ caseList.length }} 条病例</span>
        <el-button link type="success" :loading="loadingList" @click="loadCases(false)">刷新列表</el-button>
      </div>
      <el-empty v-if="!loadingList && caseList.length === 0" description="还没有健康病例" />
      <div v-else class="case-list" v-loading="loadingList">
        <button
          v-for="item in caseList"
          :key="item.id"
          type="button"
          class="case-item"
          :class="{ active: selectedDetail?.healthCase?.id === item.id }"
          @click="selectHistoryCase(item.id)"
        >
          <div class="case-item-top">
            <strong>{{ historyCaseTitle(item) }}</strong>
          </div>
          <span v-if="historyGroupLine(item)" class="case-group-line">{{ historyGroupLine(item) }}</span>
          <div class="case-data-line">
            <span v-if="item.totalCount !== null && item.totalCount !== undefined">存栏{{ item.totalCount }}头</span>
            <span v-if="historyAffectedCount(item) !== null">当前发病{{ historyAffectedCount(item) }}头</span>
          </div>
          <div class="case-item-footer">
            <span class="case-risk-label" :class="`risk-label-${(item.currentRiskLevel || 'pending').toLowerCase()}`">
              {{ historyRiskLabel(item.currentRiskLevel) }}
            </span>
            <time v-if="item.updatedAt || item.createdAt">{{ formatHistoryDate(item.updatedAt || item.createdAt) }}</time>
          </div>
        </button>
      </div>
    </el-drawer>

    <el-dialog v-model="createDialogVisible" title="新增健康事件" width="min(820px, 94vw)" destroy-on-close>
      <p class="dialog-intro">录入猪群当前健康信息，保存后即可进入 AI 单病例智能分析流程。</p>
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <div class="form-row two-columns">
          <el-form-item label="栏舍/猪群名称" prop="penName">
            <el-input v-model="form.penName" maxlength="120" placeholder="例如：3号栏" />
          </el-form-item>
          <el-form-item label="日龄或生长阶段" prop="ageStage">
            <el-input v-model="form.ageStage" maxlength="100" placeholder="例如：20日龄仔猪" />
          </el-form-item>
        </div>
        <div class="form-row three-columns">
          <el-form-item label="存栏数量" prop="totalCount">
            <el-input-number v-model="form.totalCount" :min="0" :precision="0" controls-position="right" />
          </el-form-item>
          <el-form-item label="当前发病" prop="affectedCount">
            <el-input-number v-model="form.affectedCount" :min="0" :precision="0" controls-position="right" />
          </el-form-item>
          <el-form-item label="当前死亡" prop="deathCount">
            <el-input-number v-model="form.deathCount" :min="0" :precision="0" controls-position="right" />
          </el-form-item>
        </div>
        <div class="form-row two-columns">
          <el-form-item label="体温（℃）" prop="temperature">
            <el-input-number v-model="form.temperature" :min="0" :max="50" :precision="1" :step="0.1" controls-position="right" />
          </el-form-item>
          <el-form-item label="采食变化" prop="feedIntakeChange">
            <el-select v-model="form.feedIntakeChange" clearable placeholder="请选择">
              <el-option label="无明显变化" value="无明显变化" />
              <el-option label="轻微下降" value="轻微下降" />
              <el-option label="明显下降" value="明显下降" />
              <el-option label="基本不采食" value="基本不采食" />
            </el-select>
          </el-form-item>
        </div>
        <div class="form-row two-columns compact-row">
          <el-form-item label="是否呕吐">
            <el-radio-group v-model="form.vomiting">
              <el-radio-button :value="null">暂不清楚</el-radio-button>
              <el-radio-button :value="false">否</el-radio-button>
              <el-radio-button :value="true">是</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="症状持续时间">
            <el-input v-model="form.symptomDuration" maxlength="50" placeholder="例如：今天开始、持续2天" />
          </el-form-item>
        </div>
        <el-form-item label="用药情况">
          <el-input v-model="form.medication" maxlength="500" placeholder="例如：暂未用药" />
        </el-form-item>
        <el-form-item label="症状描述" prop="symptomDescription">
          <el-input v-model="form.symptomDescription" type="textarea" :rows="4" maxlength="2000" show-word-limit placeholder="请用自然语言描述观察到的症状" />
        </el-form-item>
        <el-form-item label="其他补充说明">
          <el-input v-model="form.additionalInfo" type="textarea" :rows="2" maxlength="1000" placeholder="可选" />
        </el-form-item>
        <el-button class="submit-button" type="success" :disabled="analysisBusy" :loading="saving" @click="submitForm">
          保存并进入智能分析
        </el-button>
      </el-form>
    </el-dialog>

    <el-dialog v-model="followUpDialogVisible" title="新增健康记录" width="min(560px, 92vw)" destroy-on-close>
      <el-alert
        title="请明确说明是“新增数量”还是“当前总数”，例如：今天新增5头发病，其中1头出现高热。"
        type="info"
        :closable="false"
        show-icon
      />
      <el-input
        v-model="followUpDescription"
        class="follow-up-input"
        type="textarea"
        :rows="5"
        maxlength="2000"
        show-word-limit
        placeholder="描述本次病情变化"
      />
      <template #footer>
        <el-button :disabled="submittingFollowUp" @click="followUpDialogVisible = false">取消</el-button>
        <el-button type="success" :disabled="analysisBusy" :loading="submittingFollowUp" @click="submitFollowUp">
          {{ submittingFollowUp ? '正在抽取、研判并生成建议' : '提交并重新研判' }}
        </el-button>
      </template>
    </el-dialog>

    <buttom2 :hide-scau-link="true" />
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import nav1 from '@/components/nav1.vue'
import nav2 from '@/components/nav2.vue'
import buttom2 from '@/components/buttom2.vue'
import {
  createHealthCase,
  getHealthCaseInfo,
  getHealthCaseList,
  startHealthCompletion,
  submitHealthCompletionAnswer,
  assessHealthRisk,
  generateHealthDecision,
  appendHealthFollowUp
} from '@/api/HealthCase'

const router = useRouter()
const formRef = ref(null)
const saving = ref(false)
const loadingList = ref(false)
const loadingDetail = ref(false)
const caseList = ref([])
const selectedDetail = ref(null)
const completing = ref(false)
const submittingAnswer = ref(false)
const completionResult = ref(null)
const completionAnswer = ref('')
const assessingRisk = ref(false)
const riskResult = ref(null)
const displayedRisk = computed(() => riskResult.value || selectedDetail.value?.riskAssessment || null)
const generatingDecision = ref(false)
const decisionResult = ref(null)
const displayedDecision = computed(() => decisionResult.value || selectedDetail.value?.healthDecision || null)
const historyDrawerVisible = ref(false)
const createDialogVisible = ref(false)
const followUpDialogVisible = ref(false)
const followUpDescription = ref('')
const submittingFollowUp = ref(false)
const analysisBusy = computed(() => saving.value || completing.value || submittingAnswer.value
  || assessingRisk.value || generatingDecision.value || submittingFollowUp.value)
const overviewRiskClass = computed(() => `overview-${(displayedRisk.value?.riskLevel || 'pending').toLowerCase()}`)
const affectedRate = computed(() => {
  const totalCount = Number(selectedDetail.value?.healthCase?.totalCount)
  const affectedCount = Number(selectedDetail.value?.payload?.affectedCount)
  if (!Number.isFinite(totalCount) || totalCount <= 0 || !Number.isFinite(affectedCount)) return '—'
  return `${((affectedCount / totalCount) * 100).toFixed(1)}%`
})
const symptomTags = computed(() => {
  const payload = selectedDetail.value?.payload
  if (!payload) return []

  const tags = []
  if (payload.diarrhea === true) tags.push('腹泻')
  if (payload.vomiting === true) tags.push('呕吐')
  if (payload.respiratorySymptoms === true) tags.push('呼吸症状')
  if (payload.neurologicalSymptoms === true) tags.push('神经症状')

  const appetiteChange = payload.appetiteChange || payload.feedIntakeChange
  if (appetiteChange && appetiteChange !== '无明显变化') tags.push(`采食${appetiteChange}`)
  if (Array.isArray(payload.otherSymptoms)) tags.push(...payload.otherSymptoms.filter(Boolean))
  return [...new Set(tags)]
})
const primarySymptomTags = computed(() => symptomTags.value.slice(0, 4))
const initialPayload = computed(() => selectedDetail.value?.timeline?.[0]?.payload || null)
const displayCaseTitle = computed(() => {
  const healthCase = selectedDetail.value?.healthCase
  return businessCaseTitle(healthCase, primarySymptomTags.value[0])
})
const displayCaseSubtitle = computed(() => {
  const healthCase = selectedDetail.value?.healthCase
  if (!healthCase) return ''
  const parts = [healthCase.ageStage || '生长阶段待补充']
  const penName = healthCase.penName?.trim()
  if (penName && !isDevelopmentName(penName)) parts.push(penName)
  parts.push(`病例 #${healthCase.id}`)
  return parts.join(' · ')
})
const totalAffectedChange = computed(() => {
  const firstCount = Number(selectedDetail.value?.timeline?.[0]?.payload?.affectedCount)
  const currentCount = Number(selectedDetail.value?.payload?.affectedCount)
  if (!Number.isFinite(firstCount) || !Number.isFinite(currentCount)) return null
  return currentCount - firstCount
})
const riskEvidenceTags = computed(() => {
  const payload = selectedDetail.value?.payload
  const healthCase = selectedDetail.value?.healthCase
  const tags = [...(displayedRisk.value?.mainEvidence || [])]
  if (healthCase?.totalCount !== null && healthCase?.totalCount !== undefined) tags.push(`存栏${healthCase.totalCount}头`)
  if (payload?.affectedCount !== null && payload?.affectedCount !== undefined) tags.push(`发病${payload.affectedCount}头`)
  if (payload?.deathCount !== null && payload?.deathCount !== undefined) tags.push(`死亡${payload.deathCount}头`)
  if (payload?.temperature !== null && payload?.temperature !== undefined) tags.push(`体温${payload.temperature}℃`)
  if (payload?.diarrhea !== null && payload?.diarrhea !== undefined) tags.push(`腹泻：${booleanText(payload.diarrhea)}`)
  if (payload?.vomiting !== null && payload?.vomiting !== undefined) tags.push(`呕吐：${booleanText(payload.vomiting)}`)
  return [...new Set(tags)]
})
const primaryRiskEvidence = computed(() => {
  const preferred = []
  if (affectedRate.value !== '—') preferred.push(`发病率 ${affectedRate.value}`)
  preferred.push(...primarySymptomTags.value)
  const source = [...preferred, ...(displayedRisk.value?.mainEvidence || [])]
  return [...new Set(source)].slice(0, 5)
})
const riskChangeText = computed(() => {
  const timeline = selectedDetail.value?.timeline || []
  const firstRisk = timeline.find(item => item?.event?.riskLevel)?.event?.riskLevel
  const currentRisk = displayedRisk.value?.riskLevel || timeline[timeline.length - 1]?.event?.riskLevel
  if (!firstRisk && !currentRisk) return '待研判'
  if (!firstRisk) return currentRisk
  if (!currentRisk || firstRisk === currentRisk) return `${firstRisk} → ${firstRisk}`
  return `${firstRisk} → ${currentRisk}`
})
const managementReminders = computed(() => {
  const actions = displayedDecision.value?.recommendedActions || []
  const monitoring = displayedDecision.value?.monitoringItems || []
  return [...new Set([...actions, ...monitoring])].filter(Boolean).slice(0, 3)
})
const workflowSteps = computed(() => {
  const steps = [
    {
      title: '健康信息理解',
      caption: selectedDetail.value ? '健康数据已读取' : '等待病例数据',
      completed: Boolean(selectedDetail.value)
    },
    {
      title: 'AI 主动补问',
      caption: completionResult.value?.completed ? '已补充关键症状' : '可按需补充信息',
      completed: Boolean(completionResult.value?.completed)
    },
    {
      title: '风险智能研判',
      caption: displayedRisk.value?.riskLevel || '等待规则评估',
      completed: Boolean(displayedRisk.value)
    },
    {
      title: '知识增强决策',
      caption: displayedDecision.value ? 'RAG 已完成' : '等待知识检索',
      completed: Boolean(displayedDecision.value)
    },
    {
      title: '持续健康跟踪',
      caption: (selectedDetail.value?.timeline?.length || 0) > 1 ? 'FOLLOW_UP 已记录' : '等待后续记录',
      completed: (selectedDetail.value?.timeline?.length || 0) > 1
    }
  ]
  const activeIndex = steps.findIndex(step => !step.completed)
  return steps.map((step, index) => ({ ...step, active: index === activeIndex }))
})

const initialForm = () => ({
  penName: '',
  ageStage: '',
  totalCount: 0,
  affectedCount: 0,
  deathCount: 0,
  temperature: null,
  feedIntakeChange: '',
  vomiting: null,
  medication: '',
  symptomDescription: '',
  symptomDuration: '',
  additionalInfo: ''
})

const form = reactive(initialForm())

const validateAffectedCount = (_rule, value, callback) => {
  if (value > form.totalCount) callback(new Error('发病数量不能大于存栏数量'))
  else callback()
}

const validateDeathCount = (_rule, value, callback) => {
  if (value > form.totalCount) callback(new Error('死亡数量不能大于存栏数量'))
  else callback()
}

const rules = {
  penName: [{ required: true, message: '请填写栏舍/猪群名称', trigger: 'blur' }],
  totalCount: [{ required: true, message: '请填写存栏数量', trigger: 'change' }],
  affectedCount: [{ validator: validateAffectedCount, trigger: 'change' }],
  deathCount: [{ validator: validateDeathCount, trigger: 'change' }],
  symptomDescription: [{ required: true, message: '请填写症状描述', trigger: 'blur' }]
}

async function submitForm() {
  if (saving.value) return
  saving.value = true
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) {
    saving.value = false
    return
  }

  try {
    const response = await createHealthCase({ ...form })
    if (response.code !== 200 || !response.data) {
      throw new Error(response.message || '保存失败')
    }
    selectedDetail.value = response.data
    riskResult.value = response.data.riskAssessment || null
    decisionResult.value = response.data.healthDecision || null
    ElMessage.success('健康事件保存成功')
    Object.assign(form, initialForm())
    formRef.value.clearValidate()
    createDialogVisible.value = false
    await loadCases(false)
  } catch (error) {
    ElMessage.error(error.response?.data?.message || error.message || '健康事件保存失败')
  } finally {
    saving.value = false
  }
}

async function loadCases(selectLatest = true) {
  loadingList.value = true
  try {
    const response = await getHealthCaseList()
    if (response.code !== 200) throw new Error(response.message || '病例列表读取失败')
    caseList.value = response.data || []
    if (selectLatest && caseList.value.length > 0) {
      await loadDetail(caseList.value[0].id)
    }
  } catch (error) {
    ElMessage.error(error.response?.data?.message || error.message || '病例列表读取失败')
  } finally {
    loadingList.value = false
  }
}

async function loadDetail(id, resetCompletion = true) {
  loadingDetail.value = true
  try {
    const response = await getHealthCaseInfo(id)
    if (response.code !== 200 || !response.data) throw new Error(response.message || '病例详情读取失败')
    selectedDetail.value = response.data
    riskResult.value = response.data.riskAssessment || null
    decisionResult.value = response.data.healthDecision || null
    if (resetCompletion) {
      completionResult.value = null
      completionAnswer.value = ''
    }
  } catch (error) {
    ElMessage.error(error.response?.data?.message || error.message || '病例详情读取失败')
  } finally {
    loadingDetail.value = false
  }
}

async function startCompletion() {
  if (analysisBusy.value) return
  if (!selectedDetail.value?.healthCase?.id) return
  completing.value = true
  try {
    const response = await startHealthCompletion(selectedDetail.value.healthCase.id)
    if (response.code !== 200 || !response.data) throw new Error(response.message || '健康信息分析失败')
    completionResult.value = response.data
    completionAnswer.value = ''
    await loadDetail(selectedDetail.value.healthCase.id, false)
  } catch (error) {
    ElMessage.error(error.response?.data?.message || error.message || '健康信息分析失败')
  } finally {
    completing.value = false
  }
}

async function submitCompletionAnswer() {
  if (analysisBusy.value) return
  const answer = completionAnswer.value.trim()
  if (!answer) {
    ElMessage.warning('请填写补充回答')
    return
  }
  submittingAnswer.value = true
  try {
    const caseId = selectedDetail.value.healthCase.id
    const response = await submitHealthCompletionAnswer(caseId, answer)
    if (response.code !== 200 || !response.data) throw new Error(response.message || '补充信息保存失败')
    completionResult.value = response.data
    completionAnswer.value = ''
    await loadDetail(caseId, false)
    ElMessage.success(response.data.completed ? '当前关键信息已基本收集完成' : '补充信息已保存')
  } catch (error) {
    ElMessage.error(error.response?.data?.message || error.message || '补充信息保存失败')
  } finally {
    submittingAnswer.value = false
  }
}

async function assessRisk() {
  if (analysisBusy.value) return
  if (!selectedDetail.value?.healthCase?.id) return
  assessingRisk.value = true
  try {
    const caseId = selectedDetail.value.healthCase.id
    const response = await assessHealthRisk(caseId)
    if (response.code !== 200 || !response.data) throw new Error(response.message || '风险研判失败')
    riskResult.value = response.data
    await loadDetail(caseId, false)
    await loadCases(false)
    ElMessage.success(response.data.assessmentStatus === 'INSUFFICIENT' ? '风险信息不足，请查看待补充项' : '风险研判已完成')
  } catch (error) {
    ElMessage.error(error.response?.data?.message || error.message || '风险研判失败')
  } finally {
    assessingRisk.value = false
  }
}

async function generateDecision() {
  if (analysisBusy.value) return
  if (!selectedDetail.value?.healthCase?.id) return
  if (!selectedDetail.value.riskAssessment) {
    ElMessage.warning('请先完成风险研判')
    return
  }
  generatingDecision.value = true
  try {
    const caseId = selectedDetail.value.healthCase.id
    const response = await generateHealthDecision(caseId)
    if (response.code !== 200 || !response.data) throw new Error(response.message || '辅助决策生成失败')
    decisionResult.value = response.data
    await loadDetail(caseId, false)
    ElMessage.success('辅助决策已生成并保存')
  } catch (error) {
    ElMessage.error(error.response?.data?.message || error.message || '辅助决策生成失败')
  } finally {
    generatingDecision.value = false
  }
}

function openFollowUpDialog() {
  followUpDescription.value = ''
  followUpDialogVisible.value = true
}

async function selectHistoryCase(id) {
  historyDrawerVisible.value = false
  await loadDetail(id)
}

async function submitFollowUp() {
  if (analysisBusy.value) return
  const description = followUpDescription.value.trim()
  if (!description) {
    ElMessage.warning('请填写本次病情变化')
    return
  }
  submittingFollowUp.value = true
  try {
    const caseId = selectedDetail.value.healthCase.id
    const response = await appendHealthFollowUp(caseId, description)
    if (response.code !== 200 || !response.data) throw new Error(response.message || '后续健康记录保存失败')
    selectedDetail.value = response.data
    riskResult.value = response.data.riskAssessment || null
    decisionResult.value = response.data.healthDecision || null
    followUpDialogVisible.value = false
    followUpDescription.value = ''
    await loadCases(false)
    ElMessage.success('后续记录、风险和辅助决策已更新')
  } catch (error) {
    ElMessage.error(error.response?.data?.message || error.message || '后续健康记录保存失败')
  } finally {
    submittingFollowUp.value = false
  }
}

function displayValue(value, suffix = '') {
  return value === null || value === undefined || value === '' ? '—' : `${value}${suffix}`
}

function booleanText(value) {
  if (value === true) return '是'
  if (value === false) return '否'
  return '未知'
}

function listText(value) {
  return Array.isArray(value) && value.length ? value.join('、') : '—'
}

function signedCount(value) {
  return value > 0 ? `+${value}` : `${value}`
}

function riskLabel(level) {
  return ({ GREEN: '绿色 GREEN', YELLOW: '黄色 YELLOW', ORANGE: '橙色 ORANGE', RED: '红色 RED' })[level] || level
}

function riskIcon(level) {
  return ({ GREEN: '🟢', YELLOW: '🟡', ORANGE: '🟠', RED: '🔴' })[level] || '⚪'
}

function eventTypeLabel(eventType) {
  return ({ INITIAL: '初始记录', FOLLOW_UP: '后续记录' })[eventType] || eventType
}

function riskTagType(level) {
  return ({ GREEN: 'success', YELLOW: 'warning', ORANGE: 'warning', RED: 'danger' })[level] || 'info'
}

function riskAlertType(level) {
  return ({ GREEN: 'success', YELLOW: 'warning', ORANGE: 'warning', RED: 'error' })[level] || 'info'
}

function timelineRiskText(item, index) {
  const currentLevel = item.event.riskLevel
  if (!currentLevel) return ''
  const previousLevel = selectedDetail.value?.timeline?.[index - 1]?.event?.riskLevel
  if (!previousLevel) return riskLabel(currentLevel)
  if (previousLevel === currentLevel) return `风险维持 ${riskLabel(currentLevel)}`
  return `${riskLabel(previousLevel)} → ${riskLabel(currentLevel)}`
}

function sourceDisplayName(name) {
  if (!name) return '知识库资料'
  const baseName = String(name).split(/[\\/]/).pop()
  const withoutExtension = baseName.replace(/\.(pdf|docx?|txt|md)$/i, '')
  if (/^\d+\s*(?:\(\d+\))?$/.test(withoutExtension)) return '知识库资料'
  const withoutNumber = withoutExtension.replace(/^\d+\s*(?:\(\d+\))?(?:[._-]|\s)+/, '').trim()
  return withoutNumber || '知识库资料'
}

function isDevelopmentName(value) {
  return /(?:batch|demo|测试|验收|抽取|语义修复|边界|^b\d+(?:[-_\s]|$))/i.test(value || '')
}

function symptomFromText(value) {
  const text = value || ''
  const candidates = [
    ['腹泻', '腹泻'], ['水样便', '腹泻'], ['拉稀', '腹泻'],
    ['呕吐', '呕吐'], ['咳嗽', '呼吸异常'], ['喘', '呼吸异常'],
    ['高热', '发热'], ['发热', '发热'], ['神经', '神经症状']
  ]
  return candidates.find(([keyword]) => text.includes(keyword))?.[1] || ''
}

function businessCaseTitle(healthCase, knownSymptom = '') {
  if (!healthCase) return '猪群健康观察记录'
  const rawName = healthCase.caseName?.trim()
  if (rawName && !isDevelopmentName(rawName)) return rawName
  const penName = healthCase.penName?.trim()
  const stage = healthCase.ageStage || (!isDevelopmentName(penName) ? penName : '') || '猪群'
  const symptom = knownSymptom || symptomFromText(healthCase.latestSummary) || symptomFromText(rawName)
  return symptom ? `${stage}${symptom}健康事件` : `${stage}健康观察记录`
}

function historyCaseTitle(item) {
  const selectedSymptom = selectedDetail.value?.healthCase?.id === item.id ? primarySymptomTags.value[0] : ''
  return businessCaseTitle(item, selectedSymptom)
}

function historyGroupLine(item) {
  const values = []
  const penName = item.penName?.trim()
  if (penName && !isDevelopmentName(penName)) values.push(penName)
  if (item.ageStage && item.ageStage !== penName) values.push(item.ageStage)
  return values.join(' · ')
}

function historyAffectedCount(item) {
  if (selectedDetail.value?.healthCase?.id !== item.id) return null
  const value = selectedDetail.value?.payload?.affectedCount
  return value === null || value === undefined ? null : value
}

function historyRiskLabel(level) {
  return ({ GREEN: '绿色风险', YELLOW: '黄色风险', ORANGE: '橙色风险', RED: '红色风险' })[level] || '待评判'
}

function formatHistoryDate(value) {
  if (!value) return ''
  const text = String(value)
  const matched = text.match(/^\d{4}-\d{2}-\d{2}/)
  return matched ? matched[0] : text
}

onMounted(() => {
  if (!localStorage.getItem('token')) {
    ElMessage.warning('请先登录后再记录健康事件')
    router.push('/login')
    return
  }
  loadCases()
})
</script>

<style scoped>
.health-page {
  min-height: 100vh;
  background: #f3f7f5;
  color: #1f302b;
}

.page-content {
  width: min(1360px, calc(100% - 48px));
  margin: 0 auto;
  padding: 150px 0 64px;
}

.page-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 32px;
  margin-bottom: 26px;
}

.eyebrow {
  color: #118766;
  font-size: 12px;
  font-weight: 800;
  letter-spacing: 0.18em;
}

.page-heading h1,
.card-title h2 {
  margin: 6px 0;
}

.page-heading h1 {
  margin-top: 8px;
  font-size: clamp(28px, 3vw, 40px);
  line-height: 1.25;
  letter-spacing: -0.03em;
}

.page-heading p,
.card-title span {
  margin: 0;
  color: #6e7e78;
}

.page-heading p {
  max-width: 760px;
  font-size: 15px;
  line-height: 1.7;
}

.platform-mark {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 9px;
  padding: 10px 16px;
  color: #31534a;
  font-size: 13px;
  font-weight: 700;
  background: #fff;
  border: 1px solid #dce8e3;
  border-radius: 999px;
}

.platform-mark-dot {
  width: 9px;
  height: 9px;
  background: #17a77e;
  border-radius: 50%;
  box-shadow: 0 0 0 4px #dff5ed;
}

.section-kicker {
  display: block;
  color: #178768 !important;
  font-size: 10px !important;
  font-weight: 800;
  letter-spacing: 0.14em;
}

.overview-card,
.empty-overview,
.analysis-flow-card {
  margin-bottom: 22px;
  background: #fff;
  border: 1px solid #dde8e4;
  border-radius: 18px;
  box-shadow: 0 10px 32px rgb(37 75 63 / 6%);
}

.overview-card {
  --risk-color: #7d8b86;
  overflow: hidden;
  padding: 28px 30px 24px;
  border-top: 5px solid var(--risk-color);
}

.overview-green { --risk-color: #1d9b69; }
.overview-yellow { --risk-color: #d7a20a; }
.overview-orange { --risk-color: #e47719; }
.overview-red { --risk-color: #d84242; }
.overview-pending { --risk-color: #82908b; }

.overview-main {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(300px, 0.55fr);
  gap: 34px;
  align-items: center;
}

.overview-name-row {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 5px;
}

.overview-name-row h2 {
  margin: 0;
  font-size: 28px;
}

.overview-identity p {
  margin: 8px 0 0;
  color: #6c7d77;
}

.risk-spotlight {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  padding: 18px 22px;
  background: color-mix(in srgb, var(--risk-color) 8%, white);
  border: 1px solid color-mix(in srgb, var(--risk-color) 24%, white);
  border-radius: 14px;
}

.risk-spotlight > span {
  color: #677871;
  font-size: 12px;
  font-weight: 700;
}

.risk-spotlight strong {
  margin: 5px 0;
  color: var(--risk-color);
  font-size: 23px;
}

.risk-spotlight small {
  color: #697a74;
  line-height: 1.55;
}

.metric-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 1px;
  margin-top: 25px;
  overflow: hidden;
  background: #e1ebe7;
  border: 1px solid #e1ebe7;
  border-radius: 13px;
}

.metric-item {
  display: flex;
  flex-direction: column;
  gap: 5px;
  padding: 16px 20px;
  background: #f9fbfa;
}

.metric-item span {
  color: #71817b;
  font-size: 12px;
}

.metric-item strong {
  font-size: 21px;
}

.symptom-overview {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-top: 20px;
}

.symptom-label {
  flex: 0 0 auto;
  color: #566862;
  font-size: 13px;
  font-weight: 700;
}

.symptom-tags,
.evidence-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.symptom-tag,
.evidence-tag {
  padding: 6px 11px;
  color: #1c755b;
  font-size: 12px;
  font-weight: 650;
  background: #eaf7f2;
  border: 1px solid #cdeade;
  border-radius: 999px;
}

.empty-inline {
  color: #8a9792;
  font-size: 13px;
}

.empty-overview {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 28px 32px;
}

.empty-overview h2 {
  margin: 7px 0;
  font-size: 24px;
}

.empty-overview p {
  margin: 0;
  color: #72817c;
}

.empty-overview-icon {
  display: grid;
  width: 58px;
  height: 58px;
  color: #3ca98a;
  font-size: 32px;
  background: #eaf7f2;
  border-radius: 16px;
  place-items: center;
}

.analysis-flow-card {
  padding: 24px 28px;
}

.flow-heading,
.card-title,
.list-title,
.source-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.flow-heading h2 {
  margin: 5px 0 0;
  font-size: 20px;
}

.busy-indicator {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  color: #28765f;
  font-size: 13px;
  font-weight: 700;
}

.busy-indicator i {
  width: 8px;
  height: 8px;
  background: #20a67f;
  border-radius: 50%;
}

.workflow-grid {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 10px;
  margin-top: 18px;
}

.workflow-step {
  display: flex;
  align-items: center;
  gap: 11px;
  min-height: 64px;
  padding: 11px 13px;
  background: #f6f8f7;
  border: 1px solid #e5ebe8;
  border-radius: 11px;
}

.workflow-step.completed {
  background: #eef8f4;
  border-color: #d1eade;
}

.step-index {
  color: #9aa6a2;
  font-size: 18px;
  font-weight: 800;
}

.workflow-step.completed .step-index {
  color: #19906e;
}

.workflow-step strong,
.workflow-step small {
  display: block;
}

.workflow-step strong {
  font-size: 13px;
}

.workflow-step small {
  margin-top: 4px;
  color: #788681;
  font-size: 11px;
  line-height: 1.4;
}

.analysis-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-top: 18px;
  padding-top: 18px;
  border-top: 1px solid #e7eeeb;
}

.analysis-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}

.analysis-wait-alert {
  margin-top: 16px;
}

.workspace-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 390px;
  gap: 22px;
  align-items: start;
}

.analysis-column,
.control-column {
  display: grid;
  gap: 22px;
}

.form-card,
.list-card,
.detail-card,
.completion-card,
.risk-card,
.decision-card {
  border: 1px solid #dee8e4;
  border-radius: 16px;
  box-shadow: 0 8px 26px rgb(37 75 63 / 5%);
}

.card-title h2 {
  font-size: 19px;
}

.card-title span {
  font-size: 12px;
}

.risk-card {
  --risk-color: #84918d;
  overflow: hidden;
  border-top: 5px solid var(--risk-color);
}

.risk-green { --risk-color: #1d9b69; }
.risk-yellow { --risk-color: #d7a20a; }
.risk-orange { --risk-color: #e47719; }
.risk-red { --risk-color: #d84242; }
.risk-insufficient { --risk-color: #84918d; }

.risk-header {
  display: grid;
  grid-template-columns: 255px minmax(0, 1fr);
  gap: 26px;
  align-items: center;
  padding-bottom: 20px;
  border-bottom: 1px solid #e6ece9;
}

.risk-level-block {
  display: flex;
  flex-direction: column;
}

.risk-level-block > span {
  color: #71807b;
  font-size: 12px;
  font-weight: 700;
}

.risk-level-block strong {
  margin: 7px 0;
  color: var(--risk-color);
  font-size: 25px;
}

.risk-level-block small {
  color: #82908b;
}

.risk-header > p {
  margin: 0;
  color: #455a53;
  font-size: 15px;
  line-height: 1.75;
}

.risk-content-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 22px;
  margin-top: 20px;
}

.risk-section h3 {
  margin: 0 0 10px;
  font-size: 14px;
}

.risk-section ul,
.risk-section p {
  margin: 0;
  padding-left: 19px;
  color: #53635d;
  line-height: 1.8;
}

.risk-section .evidence-list {
  padding-left: 0;
}

.missing-section {
  grid-column: 1 / -1;
  padding: 13px 15px;
  background: #f7f9f8;
  border-radius: 9px;
}

.missing-section p {
  padding-left: 0;
}

.risk-disclaimer {
  margin: 18px 0 0;
  padding: 12px 14px;
  color: #6c7773;
  font-size: 12px;
  line-height: 1.65;
  background: #f6f8f7;
  border-radius: 9px;
}

.decision-card {
  border-top: 5px solid #3577c8;
}

.rag-badge {
  display: inline-flex !important;
  width: fit-content;
  padding: 4px 9px;
  color: #275f9e !important;
  font-size: 10px !important;
  font-weight: 750;
  background: #eaf2fc;
  border-radius: 999px;
}

.decision-panel {
  position: relative;
  padding: 18px 20px 18px 52px;
  background: #f7f9fa;
  border: 1px solid #e3e9ec;
  border-radius: 12px;
}

.decision-summary {
  color: #30443d;
  line-height: 1.75;
  background: #f1f6fc;
  border-color: #dce9f7;
}

.panel-number {
  position: absolute;
  top: 18px;
  left: 18px;
  color: #86a6c9;
  font-size: 12px;
  font-weight: 800;
}

.decision-summary h3,
.decision-section h3 {
  margin: 0 0 9px;
  font-size: 15px;
}

.decision-section h3 small {
  margin-left: 5px;
  color: #8a9692;
  font-size: 11px;
  font-weight: 500;
}

.decision-summary p,
.decision-section ul {
  margin: 0;
}

.decision-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
  margin-top: 12px;
}

.decision-section ul {
  padding-left: 18px;
  color: #53635d;
  line-height: 1.75;
}

.vet-panel {
  background: #fff8f4;
  border-color: #f0dfd5;
}

.sources-section {
  margin-top: 22px;
  padding-top: 20px;
  border-top: 1px solid #e4ebe8;
}

.source-heading {
  margin-bottom: 12px;
}

.source-heading h3 {
  margin: 4px 0 0;
  font-size: 17px;
}

.source-heading > span {
  color: #7b8984;
  font-size: 12px;
}

.source-list {
  display: grid;
  gap: 10px;
}

.source-item {
  display: flex;
  gap: 12px;
  padding: 14px;
  background: #f8faf9;
  border: 1px solid #e1ebe7;
  border-radius: 10px;
}

.source-icon {
  display: grid;
  flex: 0 0 auto;
  width: 31px;
  height: 31px;
  color: #31699f;
  font-size: 12px;
  font-weight: 800;
  background: #e7f0fa;
  border-radius: 8px;
  place-items: center;
}

.source-item strong {
  color: #315f8c;
}

.source-item p {
  margin: 6px 0 0;
  color: #697873;
  font-size: 12px;
  line-height: 1.65;
}

.recognized-state h3 {
  margin: 0 0 12px;
  font-size: 15px;
}

.state-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 9px;
}

.state-grid span {
  padding: 9px 11px;
  color: #53635d;
  font-size: 12px;
  background: #f7f9f8;
  border-radius: 8px;
}

.other-symptoms {
  margin: 10px 0 16px;
  color: #53635d;
  font-size: 13px;
}

.answer-box {
  display: grid;
  gap: 10px;
  margin-top: 14px;
}

.answer-box .el-button {
  justify-self: end;
}

.case-list {
  display: grid;
  gap: 9px;
  max-height: 330px;
  overflow-y: auto;
}

.case-item {
  display: flex;
  flex-direction: column;
  gap: 7px;
  width: 100%;
  padding: 15px;
  color: inherit;
  text-align: left;
  background: #f8fbfa;
  border: 1px solid #e0ebe7;
  border-radius: 10px;
  cursor: pointer;
  transition: border-color 0.2s ease, background 0.2s ease;
}

.case-item:hover,
.case-item.active {
  background: #ecf8f4;
  border-color: #29a985;
}

.case-item-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.case-item strong {
  color: #263832;
  font-size: 14px;
  line-height: 1.45;
}

.case-group-line,
.case-data-line,
.case-item-footer time {
  color: #71817b;
  font-size: 12px;
}

.case-data-line {
  display: flex;
  flex-wrap: wrap;
  gap: 5px 12px;
}

.case-item-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 2px;
}

.case-risk-label {
  display: inline-flex;
  align-items: center;
  min-height: 24px;
  padding: 3px 9px;
  font-size: 12px;
  font-weight: 700;
  line-height: 1;
  border-radius: 999px;
}

.risk-label-green {
  color: #197556;
  background: #e6f5ef;
}

.risk-label-yellow {
  color: #926d00;
  background: #fff5d3;
}

.risk-label-orange {
  color: #af5617;
  background: #fff0e3;
}

.risk-label-red {
  color: #b53239;
  background: #fdebed;
}

.risk-label-insufficient,
.risk-label-pending {
  color: #65736e;
  background: #edf1f0;
}

.form-row {
  display: grid;
  gap: 14px;
}

.two-columns {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

.three-columns {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}

.compact-row {
  align-items: start;
}

:deep(.el-input-number),
:deep(.el-select) {
  width: 100%;
}

.form-card :deep(.el-form-item) {
  margin-bottom: 16px;
}

.form-card :deep(.el-radio-group) {
  display: flex;
  width: 100%;
}

.form-card :deep(.el-radio-button) {
  flex: 1;
}

.form-card :deep(.el-radio-button__inner) {
  width: 100%;
  padding-inline: 8px;
}

.submit-button {
  width: 100%;
  height: 44px;
  margin-top: 4px;
  font-size: 15px;
}

.timeline-section {
  margin-top: 4px;
}

.timeline-entry {
  padding: 15px 16px;
  background: #f8fbfa;
  border: 1px solid #e1ebe7;
  border-radius: 11px;
}

.timeline-title,
.timeline-title > div,
.timeline-facts {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 11px;
}

.event-type {
  color: #178768;
  font-size: 10px;
  font-weight: 800;
  letter-spacing: 0.08em;
}

.timeline-entry > p {
  margin: 10px 0;
  color: #53635d;
  line-height: 1.65;
  white-space: pre-wrap;
}

.timeline-facts span {
  padding: 5px 8px;
  color: #64756f;
  font-size: 12px;
  background: #edf3f1;
  border-radius: 6px;
}

.timeline-summary {
  padding-top: 10px;
  border-top: 1px dashed #dce7e3;
}

.detail-collapse {
  margin-top: 8px;
  border-top: 1px solid #e5eeeb;
}

.detail-card :deep(.el-descriptions__label) {
  width: 118px;
  color: #60706a;
}

.follow-up-input {
  margin-top: 16px;
}

@media (max-width: 1120px) {
  .workspace-grid {
    grid-template-columns: 1fr;
  }

  .control-column {
    grid-template-columns: minmax(280px, 0.75fr) minmax(0, 1.25fr);
    align-items: start;
  }

  .workflow-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

@media (max-width: 760px) {
  .page-content {
    width: min(100% - 24px, 1360px);
    padding-top: 145px;
  }

  .page-heading,
  .card-title,
  .overview-name-row,
  .source-heading {
    align-items: flex-start;
    gap: 12px;
  }

  .page-heading,
  .overview-name-row,
  .card-title {
    flex-direction: column;
  }

  .platform-mark {
    display: none;
  }

  .overview-card,
  .analysis-flow-card {
    padding: 21px 18px;
  }

  .overview-main,
  .risk-header,
  .risk-content-grid,
  .decision-grid,
  .control-column {
    grid-template-columns: 1fr;
  }

  .metric-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .workflow-grid {
    grid-template-columns: 1fr;
  }

  .analysis-actions :deep(.el-button) {
    width: 100%;
  }

  .symptom-overview {
    align-items: flex-start;
    flex-direction: column;
  }

  .two-columns,
  .three-columns,
  .state-grid {
    grid-template-columns: 1fr;
    gap: 0;
  }

  .detail-card :deep(.el-descriptions) {
    overflow-x: auto;
  }
}

/* Batch 6.1 · innovation demo presentation layer */
.health-page {
  background: #f1f5f4;
}

.page-content {
  width: min(1320px, calc(100% - 48px));
}

.header-actions {
  display: flex;
  flex: 0 0 auto;
  gap: 10px;
}

.header-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}

.panel-shell,
.analysis-pipeline,
.hero-dashboard {
  margin-bottom: 22px;
  background: #fff;
  border: 1px solid #dce7e3;
  border-radius: 18px;
  box-shadow: 0 12px 35px rgb(27 64 53 / 6%);
}

.section-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
}

.section-heading h2 {
  margin: 5px 0 0;
  font-size: 22px;
  letter-spacing: -0.02em;
}

.section-heading > small {
  color: #81908a;
}

.hero-dashboard {
  --risk-color: #7f8d88;
  overflow: hidden;
  border-top: 5px solid var(--risk-color);
}

.case-overview {
  padding: 28px 30px 24px;
}

.case-heading {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 24px;
}

.overview-name-row h2 {
  font-size: 29px;
}

.case-heading p {
  margin: 8px 0 0;
  color: #6d7c77;
}

.case-status {
  padding: 5px 10px;
  color: #187a5d;
  font-size: 11px;
  font-weight: 800;
  background: #eaf7f2;
  border-radius: 999px;
}

.latest-time {
  color: #87938f;
  font-size: 12px;
}

.hero-content {
  display: grid;
  grid-template-columns: minmax(0, 1.45fr) minmax(320px, 0.7fr);
  gap: 18px;
  margin-top: 24px;
}

.hero-content .metric-grid {
  margin: 0;
  background: transparent;
  border: 0;
  border-radius: 0;
  gap: 10px;
}

.hero-content .metric-item {
  justify-content: center;
  min-height: 122px;
  padding: 18px;
  background: #f6f9f8;
  border: 1px solid #e2eae7;
  border-radius: 13px;
}

.hero-content .metric-item span {
  color: #71817b;
  font-size: 13px;
}

.hero-content .metric-item strong {
  margin-top: 7px;
  color: #17372e;
  font-size: clamp(24px, 2.4vw, 34px);
  line-height: 1;
}

.hero-content .affected-metric strong {
  color: var(--risk-color);
}

.risk-hero {
  display: flex;
  flex-direction: column;
  justify-content: center;
  min-height: 122px;
  padding: 21px 24px;
  background: #f8faf9;
  border: 1px solid color-mix(in srgb, var(--risk-color) 34%, #e6ece9);
  border-left: 5px solid var(--risk-color);
  border-radius: 13px;
}

.risk-caption {
  color: #687a73;
  font-size: 11px;
  font-weight: 800;
  letter-spacing: 0.05em;
}

.risk-hero strong {
  margin: 7px 0 6px;
  color: var(--risk-color);
  font-size: clamp(23px, 2.4vw, 32px);
}

.risk-hero p {
  margin: 0;
  color: #42564f;
  font-size: 13px;
  line-height: 1.6;
}

.risk-hero small {
  margin-top: 7px;
  color: #87938f;
  font-size: 11px;
}

.analysis-pipeline {
  padding: 25px 28px 22px;
}

.pipeline-track {
  display: grid;
  grid-template-columns: 1.18fr 1.18fr 1fr 1fr 1fr;
  gap: 0;
  margin-top: 22px;
}

.pipeline-step {
  position: relative;
  display: flex;
  align-items: center;
  gap: 11px;
  min-height: 80px;
  padding: 13px 15px;
  background: #f7f9f8;
  border-top: 1px solid #e2e9e6;
  border-bottom: 1px solid #e2e9e6;
}

.pipeline-step:first-child {
  border-left: 1px solid #e2e9e6;
  border-radius: 12px 0 0 12px;
}

.pipeline-step:last-child {
  border-right: 1px solid #e2e9e6;
  border-radius: 0 12px 12px 0;
}

.pipeline-step:not(:last-child)::after {
  position: absolute;
  z-index: 2;
  top: 50%;
  right: -5px;
  width: 9px;
  height: 9px;
  content: '';
  background: inherit;
  border-top: 1px solid #dbe5e1;
  border-right: 1px solid #dbe5e1;
  transform: translateY(-50%) rotate(45deg);
}

.pipeline-step.completed {
  background: #edf8f4;
}

.pipeline-step.active {
  z-index: 1;
  margin: -5px 0;
  min-height: 90px;
  background: #fff;
  border: 2px solid #2ca684;
  border-radius: 12px;
  box-shadow: 0 8px 22px rgb(35 132 103 / 13%);
}

.pipeline-step.active::after {
  display: none;
}

.pipeline-node {
  display: grid;
  flex: 0 0 auto;
  width: 31px;
  height: 31px;
  color: #788781;
  font-size: 12px;
  font-weight: 800;
  background: #fff;
  border: 1px solid #d9e3df;
  border-radius: 50%;
  place-items: center;
}

.pipeline-step.completed .pipeline-node {
  color: #fff;
  background: #209873;
  border-color: #209873;
}

.pipeline-step.active .pipeline-node {
  color: #168262;
  background: #e7f7f1;
  border-color: #8ed1bc;
}

.pipeline-copy span,
.pipeline-copy strong,
.pipeline-copy small {
  display: block;
}

.pipeline-copy span {
  color: #97a39e;
  font-size: 9px;
  font-weight: 800;
  letter-spacing: 0.08em;
}

.pipeline-copy strong {
  margin-top: 2px;
  font-size: 13px;
}

.pipeline-copy small {
  margin-top: 4px;
  color: #74837e;
  font-size: 11px;
  line-height: 1.35;
}

.completion-card {
  margin-bottom: 22px;
}

.tracking-section,
.risk-analysis,
.decision-area {
  padding: 27px 29px;
}

.tracking-heading p,
.decision-heading p {
  margin: 7px 0 0;
  color: #76857f;
  font-size: 13px;
}

.trajectory-summary {
  display: flex;
  align-items: center;
  gap: 20px;
  margin: 22px 0 26px;
  padding: 17px 20px;
  background: #f2f7f5;
  border: 1px solid #dfe9e5;
  border-radius: 12px;
}

.trajectory-summary > div {
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.trajectory-summary > div span {
  color: #778680;
  font-size: 11px;
}

.trajectory-summary > div strong {
  font-size: 18px;
}

.trajectory-arrow {
  color: #24a27d;
  font-size: 24px;
}

.trajectory-change {
  margin-left: auto;
  padding: 7px 12px;
  color: #bc5f22;
  font-size: 13px;
  font-weight: 800;
  background: #fff1e7;
  border-radius: 999px;
}

.health-timeline {
  padding: 2px 4px 0;
}

.risk-analysis {
  --risk-color: #82908b;
  border-top: 5px solid var(--risk-color);
}

.risk-layout {
  display: grid;
  grid-template-columns: minmax(210px, 0.72fr) minmax(0, 1fr) minmax(0, 1.15fr);
  gap: 15px;
  margin-top: 21px;
}

.risk-level-panel,
.risk-explanation,
.risk-evidence {
  padding: 20px;
  border: 1px solid #e1e9e6;
  border-radius: 13px;
}

.risk-level-panel {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  text-align: center;
  background: color-mix(in srgb, var(--risk-color) 7%, white);
  border-color: color-mix(in srgb, var(--risk-color) 24%, white);
}

.risk-level-panel > span {
  color: #6f7f79;
  font-size: 12px;
  font-weight: 700;
}

.risk-level-panel > strong {
  margin: 8px 0 2px;
  font-size: 35px;
}

.risk-level-panel > b {
  color: var(--risk-color);
  font-size: 25px;
}

.risk-level-panel p {
  margin: 9px 0 0;
  color: #667771;
  font-size: 12px;
  line-height: 1.55;
}

.risk-explanation h3,
.risk-evidence h3 {
  margin: 0 0 12px;
  font-size: 15px;
}

.risk-explanation ul {
  margin: 0;
  padding-left: 19px;
  color: #4e615a;
  line-height: 1.8;
}

.missing-information {
  margin-top: 17px;
  padding-top: 13px;
  border-top: 1px dashed #dce5e1;
}

.missing-information span {
  color: #7d8a85;
  font-size: 11px;
  font-weight: 700;
}

.missing-information p {
  margin: 5px 0 0;
  color: #53645e;
  font-size: 13px;
}

.decision-heading {
  margin-bottom: 20px;
}

.decision-heading h2 {
  margin-top: 8px;
}

.decision-area .decision-grid {
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 13px;
  margin-top: 0;
}

.decision-module {
  position: relative;
  min-height: 165px;
  padding: 21px 21px 19px 56px;
  background: #f7f9f9;
  border: 1px solid #e1e9e6;
  border-radius: 13px;
}

.decision-module .module-index {
  position: absolute;
  top: 21px;
  left: 20px;
  color: #75a294;
  font-size: 12px;
  font-weight: 850;
}

.decision-module h3 {
  margin: 0 0 10px;
  font-size: 16px;
}

.decision-module h3 small {
  color: #8b9793;
  font-size: 11px;
  font-weight: 500;
}

.decision-module p,
.decision-module ul {
  margin: 0;
  color: #53655e;
  line-height: 1.75;
}

.decision-module ul {
  padding-left: 18px;
}

.summary-module {
  background: #f1f7fc;
  border-color: #dbe8f3;
}

.vet-module {
  background: #fff8f4;
  border-color: #efded3;
}

.monitoring-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 13px;
}

.monitoring-tags span {
  padding: 5px 8px;
  color: #376a8e;
  font-size: 11px;
  background: #e4eff8;
  border-radius: 6px;
}

.knowledge-evidence {
  margin-top: 22px;
  padding: 20px;
  background: #f8faf9;
  border: 1px solid #e0e8e5;
  border-radius: 13px;
}

.knowledge-evidence .source-heading {
  margin-bottom: 13px;
}

.knowledge-evidence .source-heading h3 {
  margin: 5px 0 0;
  font-size: 18px;
}

.knowledge-evidence .source-heading > span {
  color: #7b8984;
  font-size: 12px;
}

.drawer-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 15px;
  color: #71807b;
  font-size: 13px;
}

.dialog-intro {
  margin: -4px 0 20px;
  color: #6c7c76;
  font-size: 13px;
}

.empty-demo {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 66px 30px;
  text-align: center;
}

.empty-demo-icon {
  display: grid;
  width: 66px;
  height: 66px;
  margin-bottom: 18px;
  color: #fff;
  font-size: 17px;
  font-weight: 850;
  background: #1b8f6c;
  border-radius: 19px;
  box-shadow: 0 10px 24px rgb(27 143 108 / 21%);
  place-items: center;
}

.empty-demo h2 {
  margin: 9px 0;
  font-size: 25px;
}

.empty-demo p {
  max-width: 650px;
  margin: 0 0 23px;
  color: #70807a;
  line-height: 1.7;
}

@media (max-width: 1060px) {
  .hero-content,
  .risk-layout {
    grid-template-columns: 1fr;
  }

  .pipeline-track {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 9px;
  }

  .pipeline-step,
  .pipeline-step:first-child,
  .pipeline-step:last-child {
    border: 1px solid #e2e9e6;
    border-radius: 11px;
  }

  .pipeline-step:not(:last-child)::after {
    display: none;
  }
}

@media (max-width: 760px) {
  .page-content {
    width: min(100% - 24px, 1320px);
  }

  .page-heading,
  .case-heading,
  .section-heading,
  .tracking-heading {
    align-items: flex-start;
    flex-direction: column;
  }

  .header-actions,
  .header-actions :deep(.el-button) {
    width: 100%;
  }

  .case-overview,
  .analysis-pipeline,
  .tracking-section,
  .risk-analysis,
  .decision-area {
    padding: 21px 17px;
  }

  .hero-content .metric-grid,
  .decision-area .decision-grid,
  .pipeline-track {
    grid-template-columns: 1fr;
  }

  .hero-content .metric-item {
    min-height: 92px;
  }

  .pipeline-step.active {
    margin: 0;
  }

  .trajectory-summary {
    align-items: flex-start;
    flex-wrap: wrap;
  }

  .trajectory-change {
    width: 100%;
    margin-left: 0;
    text-align: center;
  }

  .decision-module {
    min-height: auto;
  }

  .health-timeline {
    padding-left: 0;
  }
}

/* Continuous health event view: compact, outcome-first presentation */
.continuous-page {
  width: min(1180px, calc(100% - 48px));
  padding-top: 72px;
}

.compact-heading {
  margin-bottom: 22px;
}

.compact-heading h1 {
  font-size: clamp(27px, 3vw, 36px);
}

.core-card {
  margin-bottom: 18px;
  padding: 24px 26px;
  background: #fff;
  border: 1px solid #dde7e3;
  border-radius: 16px;
  box-shadow: 0 8px 24px rgb(38 72 61 / 5%);
}

.status-card {
  --risk-color: #7f8d88;
  border-top: 4px solid var(--risk-color);
}

.status-heading,
.core-heading,
.event-heading,
.completion-inline-heading {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 18px;
}

.status-heading h2,
.core-heading h2 {
  margin: 0;
  color: #20352e;
  font-size: 22px;
}

.status-heading p,
.core-heading p {
  margin: 6px 0 0;
  color: #788680;
  font-size: 13px;
}

.status-metrics {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr)) minmax(175px, 1.2fr);
  gap: 10px;
  margin-top: 20px;
}

.status-metrics > div {
  display: flex;
  flex-direction: column;
  justify-content: center;
  min-height: 88px;
  padding: 14px 16px;
  background: #f6f9f8;
  border: 1px solid #e4ebe8;
  border-radius: 11px;
}

.status-metrics span {
  color: #75847e;
  font-size: 12px;
}

.status-metrics strong {
  margin-top: 6px;
  color: #213c33;
  font-size: 23px;
  line-height: 1.1;
}

.status-metrics .status-risk {
  background: color-mix(in srgb, var(--risk-color) 7%, white);
  border-color: color-mix(in srgb, var(--risk-color) 25%, #e4ebe8);
}

.status-metrics .status-risk strong {
  color: var(--risk-color);
  font-size: 19px;
}

.compact-symptoms {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 16px;
}

.compact-symptoms > span:first-child {
  flex: 0 0 auto;
  color: #65756f;
  font-size: 12px;
  font-weight: 700;
}

.compact-symptoms > div {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
}

.compact-symptoms > div span,
.compact-tags span {
  padding: 5px 9px;
  color: #216f58;
  font-size: 12px;
  background: #ebf6f2;
  border: 1px solid #d3e9e0;
  border-radius: 999px;
}

.compact-symptoms small {
  color: #899690;
}

.trajectory-card {
  padding-top: 25px;
}

.change-hero {
  display: flex;
  align-items: center;
  gap: 22px;
  margin: 20px 0 12px;
  padding: 18px 20px;
  background: #f2f7f5;
  border: 1px solid #dce8e3;
  border-radius: 12px;
}

.change-hero > div:not(.change-total) {
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.change-hero span {
  color: #74837e;
  font-size: 12px;
}

.change-hero strong {
  color: #203a31;
  font-size: 28px;
  letter-spacing: -0.02em;
}

.change-arrow {
  color: #279b78 !important;
  font-size: 25px !important;
}

.change-total {
  display: flex;
  align-items: center;
  gap: 9px;
  margin-left: auto;
  padding: 11px 15px;
  background: #fff0e6;
  border: 1px solid #f2d4bf;
  border-radius: 9px;
}

.change-total strong {
  color: #bd6225;
  font-size: 22px;
}

.change-facts {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 22px;
}

.change-facts span,
.event-facts span {
  padding: 5px 9px;
  color: #5f706a;
  font-size: 12px;
  background: #f4f7f6;
  border-radius: 6px;
}

.compact-timeline {
  padding: 2px 4px 0;
}

.compact-event {
  padding: 14px 16px;
  background: #fafcfb;
  border: 1px solid #e1e9e6;
  border-radius: 10px;
}

.event-heading > div {
  display: flex;
  align-items: center;
  gap: 10px;
}

.event-heading b {
  color: #1c8364;
  font-size: 10px;
  letter-spacing: 0.08em;
}

.compact-event > p {
  margin: 9px 0;
  color: #4f625b;
  line-height: 1.65;
}

.event-facts {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
}

.quiet-collapse {
  margin-top: 12px;
  border-top-color: #e5ebe9;
}

.quiet-collapse :deep(.el-collapse-item__header) {
  height: 44px;
  color: #557068;
  font-size: 13px;
  font-weight: 600;
}

.risk-card-simple {
  --risk-color: #82908b;
  border-left: 4px solid var(--risk-color);
}

.risk-summary-row {
  display: grid;
  grid-template-columns: 180px minmax(0, 1.2fr) minmax(220px, 0.8fr);
  gap: 16px;
  margin-top: 18px;
}

.risk-summary-row > div {
  padding: 17px;
  background: #f7f9f8;
  border: 1px solid #e3eae7;
  border-radius: 11px;
}

.risk-summary-row h3 {
  margin: 0 0 10px;
  font-size: 14px;
}

.risk-summary-row p {
  margin: 0;
  color: #566961;
  font-size: 13px;
  line-height: 1.7;
}

.attention-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
}

.attention-tags span {
  padding: 5px 9px;
  color: #765d2d;
  font-size: 12px;
  background: #fff7e5;
  border: 1px solid #f0dfb5;
  border-radius: 999px;
}

.attention-tags .attention-clear {
  color: #557168;
  background: #eef6f3;
  border-color: #d7e9e2;
}

.risk-badge-large {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  background: color-mix(in srgb, var(--risk-color) 7%, white) !important;
  border-color: color-mix(in srgb, var(--risk-color) 23%, #e3eae7) !important;
}

.risk-badge-large span {
  font-size: 28px;
}

.risk-badge-large strong {
  margin-top: 4px;
  color: var(--risk-color);
  font-size: 23px;
}

.compact-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
}

.risk-detail-grid,
.decision-detail-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.risk-detail-grid h4,
.decision-detail-grid h4 {
  margin: 0 0 8px;
  font-size: 14px;
}

.risk-detail-grid ul,
.decision-detail-grid ul,
.decision-detail-grid p {
  margin: 0;
  padding-left: 18px;
  color: #56675f;
  line-height: 1.75;
}

.decision-detail-grid p {
  padding-left: 0;
}

.safety-note {
  margin: 13px 0 0;
  color: #77837f;
  font-size: 11px;
  line-height: 1.6;
}

.reminder-list {
  display: grid;
  gap: 10px;
  margin: 18px 0 4px;
  padding: 0;
  list-style: none;
}

.reminder-list li {
  display: flex;
  align-items: flex-start;
  gap: 11px;
  padding: 12px 14px;
  color: #41564f;
  line-height: 1.65;
  background: #f5f9f7;
  border-radius: 9px;
}

.reminder-list li span {
  color: #1b936e;
  font-weight: 800;
}

.reminder-footer {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}

.vet-link {
  min-height: 34px;
  padding-inline: 14px;
  font-weight: 650;
}

.compact-sources {
  margin-top: 16px;
}

.analysis-tools {
  margin: 0 0 20px;
  padding: 0 18px;
  background: #fff;
  border: 1px solid #e0e8e5;
  border-radius: 12px;
}

.analysis-tools :deep(.el-collapse) {
  border: 0;
}

.analysis-tools :deep(.el-collapse-item__header) {
  color: #557068;
  font-size: 13px;
  font-weight: 600;
}

.tool-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 9px;
  padding-bottom: 14px;
}

.tool-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}

.completion-inline {
  padding: 15px;
  background: #f7faf9;
  border: 1px solid #e2eae7;
  border-radius: 10px;
}

.completion-inline-heading {
  align-items: center;
  margin-bottom: 12px;
}

.empty-demo {
  text-align: center;
}

@media (max-width: 920px) {
  .status-metrics {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .status-risk {
    grid-column: 1 / -1;
  }

  .risk-summary-row {
    grid-template-columns: 1fr 1fr;
  }

  .risk-badge-large {
    grid-column: 1 / -1;
  }
}

@media (max-width: 640px) {
  .continuous-page {
    width: min(100% - 24px, 1180px);
    padding-top: 78px;
  }

  .core-card {
    padding: 19px 16px;
  }

  .status-heading,
  .core-heading,
  .change-hero {
    align-items: flex-start;
    flex-direction: column;
  }

  .status-metrics,
  .risk-summary-row,
  .risk-detail-grid,
  .decision-detail-grid {
    grid-template-columns: 1fr;
  }

  .status-risk,
  .risk-badge-large {
    grid-column: auto;
  }

  .compact-symptoms {
    align-items: flex-start;
    flex-direction: column;
  }

  .change-arrow {
    transform: rotate(90deg);
  }

  .change-total {
    width: 100%;
    margin-left: 0;
    justify-content: space-between;
  }

  .tool-actions :deep(.el-button) {
    width: 100%;
  }
}
</style>
