<template>
  <div class="search-page">
    <nav2 />
    <button class="search-close-btn" type="button" aria-label="返回首页" @click="goHome">×</button>

    <section class="search-shell">
      <header class="search-header">
        <div>
          <p class="eyebrow">站内搜索</p>
          <h1>搜索结果</h1>
          <p class="summary">围绕疾病、药品和关联信息进行快速检索与查看。</p>
        </div>
        <div class="query-box">
          <el-input
            v-model="searchText"
            placeholder="输入疾病、症状、药品或关键词"
            clearable
            @input="handleSearchInput"
            @clear="handleSearchClear"
          />
        </div>
      </header>

      <section class="filter-panel">
        <div class="filter-row primary-filter">
          <div class="filter-label">类型：</div>
          <div class="filter-tags">
            <button
              v-for="option in typeOptions"
              :key="option.value"
              class="filter-chip"
              :class="{ active: activeType === option.value }"
              type="button"
              @click="setActiveType(option.value)"
            >
              {{ option.label }}
            </button>
          </div>
        </div>

        <div class="filter-row category-filter" v-if="categoryOptions.length">
          <div class="filter-label">分类：</div>
          <div class="filter-content">
            <div class="filter-tags">
              <button
                class="filter-chip"
                :class="{ active: activeCategory === '' }"
                type="button"
                @click="setActiveCategory('')"
              >
                全部分类
              </button>
              <button
                v-for="option in categoryOptions"
                :key="option"
                class="filter-chip"
                :class="{ active: activeCategory === option }"
                type="button"
                @click="setActiveCategory(option)"
              >
                {{ option }}
              </button>
            </div>
          </div>
        </div>
      </section>

      <section v-if="loading" class="state-card">
        <h3>正在加载搜索数据</h3>
        <p>请稍候，正在同步疾病、药品和关联信息。</p>
      </section>

      <section v-else-if="errorMessage" class="state-card">
        <h3>搜索结果加载失败</h3>
        <p>{{ errorMessage }}</p>
        <el-button type="primary" @click="loadSearchData">重新加载</el-button>
      </section>

      <section v-else-if="!pagedResults.length" class="state-card">
        <h3>暂无匹配结果</h3>
        <p>可以尝试更换关键词，或切换上方类型与分类筛选。</p>
      </section>

      <section v-else class="result-shell">
        <div class="result-meta">
          <span v-if="shouldShowResultCount">共找到 {{ filteredResults.length }} 条结果</span>
          <span>当前关键词：{{ searchText || '全部内容' }}</span>
        </div>

        <div class="result-grid">
          <article
            v-for="item in pagedResults"
            :key="`${item.resultType}-${item.id}`"
            class="result-card"
            @click="openDetail(item)"
          >
            <div class="result-card-header">
              <div class="result-badges">
                <span class="type-pill" :class="item.resultType">{{ item.resultTypeLabel }}</span>
                <span class="category-pill">{{ item.categoryLabel }}</span>
              </div>
              <span class="result-time">{{ item.displayTime }}</span>
            </div>

            <h3 class="result-title">{{ item.title }}</h3>

            <p class="result-summary">{{ item.summaryText }}</p>

            <div class="result-extra">
              <template v-if="item.resultType === 'disease'">
                <span>症状：{{ item.secondaryText }}</span>
              </template>
              <template v-else>
                <span>品牌：{{ item.brandText }}</span>
                <span>价格：￥{{ formatPrice(item.price) }}</span>
              </template>
            </div>

            <div class="result-footer">
              <span class="result-keywords">{{ item.keywordText }}</span>
              <el-button type="primary" plain @click.stop="openDetail(item)">查看详情</el-button>
            </div>
          </article>
        </div>

        <div class="pagination-wrap" v-if="filteredResults.length > pageSize">
          <el-pagination
            v-model:current-page="currentPage"
            :page-size="pageSize"
            :total="filteredResults.length"
            layout="total, prev, pager, next"
          />
        </div>
      </section>
    </section>

    <el-dialog
      v-model="showDetail"
      width="min(980px, 92vw)"
      top="4vh"
      :show-close="false"
      destroy-on-close
      class="search-detail-dialog"
    >
      <template #header>
        <div class="detail-header">
          <div>
            <div class="detail-badges">
              <span class="type-pill" :class="detail.resultType">{{ detail.resultTypeLabel }}</span>
              <span class="category-pill">{{ detail.categoryLabel }}</span>
            </div>
            <h2 class="detail-title">{{ detail.title }}</h2>
            <p class="detail-subtitle">{{ detail.subtitle }}</p>
          </div>
          <button class="dialog-close" type="button" @click="closeDetail">×</button>
        </div>
      </template>

      <div class="detail-scroll">
        <template v-if="detail.resultType === 'disease'">
          <section class="detail-info-grid">
            <div class="info-card">
              <div class="info-label">疾病分类</div>
              <div class="info-value">{{ detail.categoryLabel }}</div>
            </div>
            <div class="info-card">
              <div class="info-label">更新时间</div>
              <div class="info-value">{{ detail.displayTime }}</div>
            </div>
            <div class="info-card">
              <div class="info-label">关联药品</div>
              <div class="info-value">{{ detail.relatedMedicines?.length || 0 }} 种</div>
            </div>
          </section>

          <section class="content-section">
            <h3>疾病概述</h3>
            <div class="content-block" v-html="detail.includeReasonHtml"></div>
          </section>

          <section class="content-section">
            <h3>疾病症状</h3>
            <div class="content-block" v-html="detail.illnessSymptomHtml"></div>
          </section>

          <section class="content-section">
            <h3>防治建议</h3>
            <div class="content-block" v-html="detail.specialSymptomHtml"></div>
          </section>

          <section class="content-section" v-if="detail.relatedMedicines?.length">
            <h3>关联药品</h3>
            <div class="related-list">
              <span v-for="medicine in detail.relatedMedicines" :key="medicine.id" class="related-chip">
                {{ medicine.name }}
              </span>
            </div>
          </section>
        </template>

        <template v-else>
          <section class="detail-info-grid">
            <div class="info-card">
              <div class="info-label">药品类型</div>
              <div class="info-value">{{ detail.categoryLabel }}</div>
            </div>
            <div class="info-card">
              <div class="info-label">品牌</div>
              <div class="info-value">{{ detail.brandText }}</div>
            </div>
            <div class="info-card">
              <div class="info-label">价格</div>
              <div class="info-value">￥{{ formatPrice(detail.price) }}</div>
            </div>
            <div class="info-card">
              <div class="info-label">更新时间</div>
              <div class="info-value">{{ detail.displayTime }}</div>
            </div>
          </section>

          <section class="content-section">
            <h3>功效与适应症</h3>
            <div class="content-block">
              <p>{{ detail.medicineEffect || '暂无说明' }}</p>
            </div>
          </section>

          <section class="content-section">
            <h3>用法用量</h3>
            <div class="content-block">
              <p>{{ detail.usAge || '暂无说明' }}</p>
            </div>
          </section>

          <section class="content-section">
            <h3>禁忌与注意事项</h3>
            <div class="content-block">
              <p>{{ detail.taboo || '暂无说明' }}</p>
              <p v-if="detail.interaction"><strong>相互作用：</strong>{{ detail.interaction }}</p>
            </div>
          </section>

          <section class="content-section">
            <h3>关键词</h3>
            <div class="related-list">
              <span v-for="keyword in detail.keywordList" :key="keyword" class="related-chip">
                {{ keyword }}
              </span>
            </div>
          </section>
        </template>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import DOMPurify from 'dompurify';
import nav2 from '@/components/nav2.vue';
import { illnessKindPage, illnessMedicinePage, illnessPage, pageviewPage } from '@/api/admin/FindIllness';
import { medicinePage } from '@/api/admin/medicine';

const route = useRoute();
const router = useRouter();

const loading = ref(false);
const errorMessage = ref('');
const searchText = ref(typeof route.query.q === 'string' ? route.query.q : '');
const activeType = ref('all');
const activeCategory = ref('');
const currentPage = ref(1);
const pageSize = 8;
const showDetail = ref(false);

const illnesses = ref([]);
const illnessKinds = ref([]);
const pageviews = ref([]);
const illnessMedicines = ref([]);
const medicines = ref([]);

const detail = ref({});

function goHome() {
  router.push('/home');
}

const shouldShowResultCount = computed(() => {
  return !(activeType.value === 'all' && activeCategory.value === '');
});

function unwrapPageData(response) {
  if (response?.code !== 200) return [];
  const payload = response.data;
  if (Array.isArray(payload?.data)) return payload.data;
  if (Array.isArray(payload)) return payload;
  return [];
}

function normalizeHtml(content = '') {
  return content
    .replace(/&nbsp;/g, ' ')
    .replace(/<br\s*\/?>/gi, '<br>')
    .replace(/(<br>\s*){3,}/gi, '<br><br>');
}

function htmlToPlainText(content = '') {
  return normalizeHtml(content)
    .replace(/<[^>]+>/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

function summarizeText(content = '', maxLength = 110) {
  const plain = htmlToPlainText(content);
  if (!plain) return '暂无摘要';
  return plain.length > maxLength ? `${plain.slice(0, maxLength)}...` : plain;
}

function sanitizeHtml(content = '') {
  return DOMPurify.sanitize(normalizeHtml(content || '<p>暂无内容</p>'));
}

function formatDate(value) {
  if (!value) return '暂无时间';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
}

function formatPrice(value) {
  const number = Number(value);
  return Number.isFinite(number) ? number.toFixed(2) : '0.00';
}

function getDiseaseCategoryName(kindId) {
  const match = illnessKinds.value.find((item) => item.id === kindId);
  return match?.name || '未分类疾病';
}

function getDiseasePageviews(illnessId) {
  const match = pageviews.value.find((item) => item.illnessId === illnessId);
  return match?.pageviews || 0;
}

function getMedicineTypeName(type) {
  switch (Number(type)) {
    case 0:
      return '西药';
    case 1:
      return '中药';
    case 2:
      return '中成药';
    default:
      return '药品';
  }
}

function getRelatedMedicines(illnessId) {
  const relationList = illnessMedicines.value.filter((item) => item.illnessId === illnessId);
  return relationList.map((relation) => {
    const medicine = medicines.value.find((item) => item.id === relation.medicineId) || {};
    return {
      id: relation.medicineId,
      name: medicine.medicineName || '未知药品'
    };
  });
}

const allResults = computed(() => {
  const diseaseResults = illnesses.value.map((item) => ({
    id: item.id,
    resultType: 'disease',
    resultTypeLabel: '疾病',
    title: item.illnessName || '未命名疾病',
    subtitle: `${getDiseaseCategoryName(item.kindId)} · ${formatDate(item.updateTime || item.createTime)}`,
    categoryLabel: getDiseaseCategoryName(item.kindId),
    displayTime: formatDate(item.updateTime || item.createTime),
    summaryText: summarizeText(item.includeReason || item.illnessSymptom || item.specialSymptom),
    secondaryText: summarizeText(item.illnessSymptom, 50),
    keywordText: getRelatedMedicines(item.id).map((medicine) => medicine.name).join(' / ') || '关联药品待补充',
    pageviews: getDiseasePageviews(item.id),
    includeReasonHtml: sanitizeHtml(item.includeReason),
    illnessSymptomHtml: sanitizeHtml(item.illnessSymptom),
    specialSymptomHtml: sanitizeHtml(item.specialSymptom),
    relatedMedicines: getRelatedMedicines(item.id)
  }));

  const medicineResults = medicines.value.map((item) => ({
    id: item.id,
    resultType: 'medicine',
    resultTypeLabel: '药品',
    title: item.medicineName || '未命名药品',
    subtitle: `${item.medicineBrand || '暂无品牌'} · ${formatDate(item.updateTime || item.createTime)}`,
    categoryLabel: getMedicineTypeName(item.medicineType),
    displayTime: formatDate(item.updateTime || item.createTime),
    summaryText: summarizeText(item.medicineEffect || item.keyword || item.usAge),
    secondaryText: summarizeText(item.medicineEffect, 50),
    keywordText: item.keyword || '暂无关键词',
    keywordList: (item.keyword || '').split(',').map((keyword) => keyword.trim()).filter(Boolean),
    brandText: item.medicineBrand || '暂无品牌',
    medicineEffect: item.medicineEffect || '暂无说明',
    usAge: item.usAge || '暂无说明',
    taboo: item.taboo || '暂无说明',
    interaction: item.interaction || '',
    price: item.medicinePrice || 0
  }));

  return [...diseaseResults, ...medicineResults];
});

const typeOptions = [
  { value: 'all', label: '全部' },
  { value: 'disease', label: '疾病' },
  { value: 'medicine', label: '药品' }
];

const resultsByType = computed(() => {
  if (activeType.value === 'all') return allResults.value;
  return allResults.value.filter((item) => item.resultType === activeType.value);
});

const categoryOptions = computed(() => {
  const categorySet = new Set(resultsByType.value.map((item) => item.categoryLabel).filter(Boolean));
  return Array.from(categorySet);
});

const filteredResults = computed(() => {
  const keyword = searchText.value.trim().toLowerCase();
  return resultsByType.value.filter((item) => {
    const hitCategory = !activeCategory.value || item.categoryLabel === activeCategory.value;
    const haystack = [
      item.title,
      item.summaryText,
      item.secondaryText,
      item.keywordText,
      item.categoryLabel,
      item.brandText
    ]
      .filter(Boolean)
      .join(' ')
      .toLowerCase();
    const hitKeyword = !keyword || haystack.includes(keyword);
    return hitCategory && hitKeyword;
  });
});

const pagedResults = computed(() => {
  const start = (currentPage.value - 1) * pageSize;
  return filteredResults.value.slice(start, start + pageSize);
});

async function loadSearchData() {
  loading.value = true;
  errorMessage.value = '';
  try {
    const [kindResult, illnessResult, pageviewResult, relationResult, medicineResult] = await Promise.allSettled([
      illnessKindPage({ pageNum: 1, pageSize: 200 }),
      illnessPage({ pageNum: 1, pageSize: 1000 }),
      pageviewPage({ pageNum: 1, pageSize: 1000 }),
      illnessMedicinePage({ pageNum: 1, pageSize: 1000 }),
      medicinePage({ pageNum: 1, pageSize: 1000 })
    ]);

    illnessKinds.value = kindResult.status === 'fulfilled' ? unwrapPageData(kindResult.value) : [];
    illnesses.value = illnessResult.status === 'fulfilled' ? unwrapPageData(illnessResult.value) : [];
    pageviews.value = pageviewResult.status === 'fulfilled' ? unwrapPageData(pageviewResult.value) : [];
    illnessMedicines.value = relationResult.status === 'fulfilled' ? unwrapPageData(relationResult.value) : [];
    medicines.value = medicineResult.status === 'fulfilled' ? unwrapPageData(medicineResult.value) : [];

    if (!illnesses.value.length && !medicines.value.length) {
      errorMessage.value = '当前没有可供搜索的疾病或药品数据。';
    }
  } catch (error) {
    console.error(error);
    errorMessage.value = '搜索数据加载失败，请稍后再试。';
  } finally {
    loading.value = false;
  }
}

function handleSearchInput() {
  currentPage.value = 1;
}

function handleSearchClear() {
  searchText.value = '';
  currentPage.value = 1;
}

function setActiveType(value) {
  activeType.value = value;
  activeCategory.value = '';
  currentPage.value = 1;
}

function setActiveCategory(value) {
  activeCategory.value = value;
  currentPage.value = 1;
}

function openDetail(item) {
  detail.value = item;
  showDetail.value = true;
}

function closeDetail() {
  showDetail.value = false;
}

watch(
  () => route.query.q,
  (value) => {
    searchText.value = typeof value === 'string' ? value : '';
    currentPage.value = 1;
  }
);

watch([activeType, activeCategory], () => {
  currentPage.value = 1;
});

onMounted(() => {
  loadSearchData();
});
</script>

<style scoped>
.search-page {
  min-height: 100vh;
  background: #f5f7fa;
}

.search-close-btn {
  position: fixed;
  top: 92px;
  right: 28px;
  width: 38px;
  height: 38px;
  border: 1px solid #e5e7eb;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.95);
  color: #4b5563;
  font-size: 26px;
  line-height: 34px;
  cursor: pointer;
  box-shadow: 0 8px 22px rgba(15, 23, 42, 0.1);
  z-index: 1000;
  transition: all 0.2s ease;
}

.search-close-btn:hover {
  color: #16a34a;
  border-color: #bbf7d0;
  background: #f0fdf4;
}

.search-shell {
  max-width: 1280px;
  margin: 0 auto;
  padding: 92px 20px 48px;
}

.search-header {
  display: flex;
  justify-content: space-between;
  gap: 24px;
  align-items: end;
  margin-bottom: 22px;
}

.eyebrow {
  margin: 0 0 8px;
  color: #16a34a;
  font-size: 14px;
  letter-spacing: 0.08em;
}

.search-header h1 {
  margin: 0;
  font-size: 34px;
  color: #1f2937;
}

.summary {
  margin: 10px 0 0;
  color: #6b7280;
}

.query-box {
  width: min(420px, 100%);
}

.filter-panel {
  background: #fff;
  border: 1px solid #e5e7eb;
  border-radius: 18px;
  padding: 18px 20px;
  box-shadow: 0 10px 24px rgba(15, 23, 42, 0.04);
  margin-bottom: 24px;
}

.filter-row {
  display: flex;
  gap: 16px;
  align-items: flex-start;
}

.filter-row + .filter-row {
  margin-top: 16px;
  padding-top: 16px;
  border-top: 1px solid #f0f2f5;
}

.filter-label {
  width: 56px;
  flex-shrink: 0;
  color: #4b5563;
  font-weight: 600;
  line-height: 40px;
}

.filter-content {
  flex: 1;
}

.filter-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 12px;
}

.filter-chip {
  border: 1px solid #dbe1ea;
  background: #f9fafb;
  color: #4b5563;
  padding: 9px 14px;
  border-radius: 999px;
  font-size: 14px;
  line-height: 1;
  cursor: pointer;
  transition: all 0.2s ease;
}

.filter-chip:hover {
  border-color: #86efac;
  color: #166534;
  background: #f0fdf4;
}

.filter-chip.active {
  border-color: #16a34a;
  background: #16a34a;
  color: #fff;
  box-shadow: 0 10px 18px rgba(22, 163, 74, 0.18);
}

.state-card {
  background: #fff;
  border-radius: 18px;
  padding: 42px 32px;
  text-align: center;
  border: 1px solid #e5e7eb;
  box-shadow: 0 10px 24px rgba(15, 23, 42, 0.04);
}

.state-card h3 {
  margin: 0 0 12px;
  color: #1f2937;
}

.state-card p {
  margin: 0 0 18px;
  color: #6b7280;
  line-height: 1.7;
}

.result-shell {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.result-meta {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  color: #6b7280;
  font-size: 14px;
}

.result-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 18px;
}

.result-card {
  background: #fff;
  border: 1px solid #e5e7eb;
  border-radius: 18px;
  padding: 18px 18px 16px;
  display: flex;
  flex-direction: column;
  gap: 14px;
  cursor: pointer;
  transition: transform 0.2s ease, box-shadow 0.2s ease;
}

.result-card:hover {
  transform: translateY(-2px);
  box-shadow: 0 12px 24px rgba(15, 23, 42, 0.08);
}

.result-card-header,
.result-footer,
.result-extra {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  align-items: center;
}

.result-badges,
.detail-badges {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.type-pill,
.category-pill,
.related-chip {
  display: inline-flex;
  align-items: center;
  padding: 5px 10px;
  border-radius: 999px;
  font-size: 12px;
  line-height: 1;
}

.type-pill {
  color: #fff;
}

.type-pill.disease {
  background: #16a34a;
}

.type-pill.medicine {
  background: #2563eb;
}

.category-pill {
  background: #eef2f7;
  color: #4b5563;
}

.result-time,
.result-extra,
.result-keywords {
  color: #6b7280;
  font-size: 13px;
}

.result-title {
  margin: 0;
  font-size: 22px;
  color: #1f2937;
  line-height: 1.45;
}

.result-summary {
  margin: 0;
  color: #4b5563;
  line-height: 1.8;
  min-height: 76px;
}

.pagination-wrap {
  display: flex;
  justify-content: center;
  padding-top: 8px;
}

.detail-header {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  align-items: flex-start;
}

.detail-title {
  margin: 12px 0 8px;
  font-size: 28px;
  line-height: 1.35;
  color: #1f2937;
}

.detail-subtitle {
  margin: 0;
  color: #6b7280;
  line-height: 1.6;
}

.dialog-close {
  border: none;
  background: transparent;
  font-size: 28px;
  line-height: 1;
  color: #6b7280;
  cursor: pointer;
}

.detail-scroll {
  max-height: 72vh;
  overflow-y: auto;
  padding-right: 4px;
}

.detail-info-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
  margin-bottom: 20px;
}

.info-card {
  background: #f9fafb;
  border: 1px solid #e5e7eb;
  border-radius: 16px;
  padding: 14px 16px;
}

.info-label {
  color: #6b7280;
  font-size: 13px;
  margin-bottom: 8px;
}

.info-value {
  color: #1f2937;
  font-size: 16px;
  font-weight: 600;
}

.content-section {
  background: #fff;
  border: 1px solid #edf0f4;
  border-radius: 18px;
  padding: 18px 20px;
}

.content-section + .content-section {
  margin-top: 16px;
}

.content-section h3 {
  margin: 0 0 14px;
  font-size: 18px;
  color: #1f2937;
}

.content-block {
  color: #374151;
  line-height: 1.9;
}

.content-block :deep(p),
.content-block :deep(li) {
  margin: 0 0 12px;
}

.related-list {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}

.related-chip {
  background: #f0fdf4;
  color: #166534;
  border: 1px solid #bbf7d0;
}

@media (max-width: 960px) {
  .search-header,
  .result-meta,
  .result-card-header,
  .result-footer,
  .result-extra,
  .detail-header {
    flex-direction: column;
    align-items: flex-start;
  }

  .result-grid,
  .detail-info-grid {
    grid-template-columns: 1fr;
  }

  .filter-row {
    flex-direction: column;
    gap: 10px;
  }

  .filter-label {
    width: auto;
    line-height: 1.4;
  }
}

@media (max-width: 640px) {
  .search-shell {
    padding-left: 14px;
    padding-right: 14px;
  }

  .search-header h1 {
    font-size: 28px;
  }

  .result-title,
  .detail-title {
    font-size: 24px;
  }
}
</style>
