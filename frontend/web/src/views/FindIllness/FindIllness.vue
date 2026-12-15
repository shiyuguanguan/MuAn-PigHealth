<template>
  <div class="find-illness-root">
    <div class="nav2">
      <nav2 />
    </div>

    <div class="container">
      <aside class="fixed-sidebar">
        <ul class="type-list">
          <li :class="{ active: selectedKindId === null }" @click="filterByKind(null)">
            全部疾病
          </li>
          <li
            v-for="kind in illnessKindData"
            :key="kind.id"
            :class="{ active: selectedKindId === kind.id }"
            @click="filterByKind(kind.id)"
          >
            {{ kind.name }}
          </li>
        </ul>
      </aside>

      <main class="content-area">
        <div class="top-controls">
          <el-input
            v-model="searchQuery"
            placeholder="搜索疾病名称 / 症状 / 药品"
            clearable
            @input="handleSearchInput"
            @clear="handleClear"
            class="search-input"
          />
          <div class="spacer" />
          <div class="stats">共 {{ totalCount }} 条结果</div>
        </div>

        <div v-if="loading" class="state-card">
          <h3>正在加载猪病百科</h3>
          <p>请稍候，正在同步疾病分类、百科内容和关联药品。</p>
        </div>

        <div v-else-if="errorMessage" class="state-card">
          <h3>疾病数据加载失败</h3>
          <p>{{ errorMessage }}</p>
          <el-button type="primary" @click="loadAllData">重新加载</el-button>
        </div>

        <div v-else-if="!filteredItems.length" class="state-card">
          <h3>暂无疾病内容</h3>
          <p>当前筛选条件下没有找到匹配的猪病数据，请换个关键词或切换分类试试。</p>
        </div>

        <div v-else class="card-grid">
          <div class="card-grid-inner">
            <div
              v-for="item in displayedItems"
              :key="item.id"
              class="card-wrapper"
            >
              <div class="custom-card">
                <div class="card-body" @click="gotoDetail(item)">
                  <div class="card-left">
                    <img class="illness-img" :src="getStableImage(item)" :alt="item.illnessName" />
                  </div>

                  <div class="card-right">
                    <div class="card-top">
                      <h3 class="card-title">{{ item.illnessName || '未命名疾病' }}</h3>
                    </div>

                    <div class="card-meta">
                      <span class="kind-name">{{ item.kindName || getCategoryNameById(item.kindId) }}</span>
                      <span class="create-time">· {{ formatDate(item.updateTime || item.createTime) }}</span>
                    </div>

                    <div class="card-descs">
                      <div class="desc-row">
                        <div class="label">病因</div>
                        <div class="value" v-html="shortHtml(item.includeReason, 88)"></div>
                      </div>
                      <div class="desc-row">
                        <div class="label">症状</div>
                        <div class="value" v-html="shortHtml(item.illnessSymptom, 88)"></div>
                      </div>
                      <div class="desc-row">
                        <div class="label">防治提示</div>
                        <div class="value" v-html="shortHtml(item.specialSymptom, 72)"></div>
                      </div>

                      <div class="desc-row medicines" v-if="getMedicinesByIllnessId(item.id).length">
                        <div class="label">关联药品</div>
                        <div class="value medicine-list">
                          <span
                            v-for="(medicine, idx) in getMedicinesByIllnessId(item.id)"
                            :key="medicine.id"
                            class="medicine-link"
                          >
                            {{ medicine.name }}<span v-if="idx < getMedicinesByIllnessId(item.id).length - 1">，</span>
                          </span>
                        </div>
                      </div>
                    </div>

                    <div class="card-actions">
                      <el-button type="primary" plain @click.stop="gotoDetail(item)">查看详情</el-button>
                    </div>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </div>

        <div class="pagination-container" v-if="filteredItems.length > pageSize">
          <el-pagination
            v-model:current-page="currentPage"
            v-model:page-size="pageSize"
            :total="filteredItems.length"
            :page-sizes="[10, 20, 30, 40]"
            layout="total, sizes, prev, pager, next, jumper"
            @current-change="handlePageChange"
            @size-change="handleSizeChange"
            background
          />
        </div>
      </main>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import DOMPurify from 'dompurify';
import { ElMessage } from 'element-plus';
import nav2 from '@/components/nav2.vue';
import {
  illnessKindPage,
  illnessMedicinePage,
  illnessPage,
  medicinePage,
  pageviewAdd,
  pageviewPage
} from '@/api/admin/FindIllness';

const router = useRouter();

const illnesses = ref([]);
const illnessKindData = ref([]);
const pageviewPageData = ref([]);
const illnessMedicinePageData = ref([]);
const medicinePageData = ref([]);

const loading = ref(false);
const errorMessage = ref('');
const searchQuery = ref('');
const selectedKindId = ref(null);
const pageSize = ref(10);
const currentPage = ref(1);
let searchTimer = null;

function unwrapPageData(response) {
  if (response?.code !== 200) return [];
  const payload = response.data;
  if (Array.isArray(payload?.data)) return payload.data;
  if (Array.isArray(payload)) return payload;
  return [];
}

function sanitizeIllness(record = {}) {
  return {
    ...record,
    illnessName: record.illnessName || '未命名疾病',
    includeReason: DOMPurify.sanitize(record.includeReason || ''),
    illnessSymptom: DOMPurify.sanitize(record.illnessSymptom || ''),
    specialSymptom: DOMPurify.sanitize(record.specialSymptom || '')
  };
}

function mergeAuxFields() {
  const kindMap = new Map((illnessKindData.value || []).map((kind) => [kind.id, kind]));
  const viewMap = new Map();

  (pageviewPageData.value || []).forEach((view) => {
    viewMap.set(view.illnessId, (viewMap.get(view.illnessId) || 0) + (view.pageviews || 0));
  });

  illnesses.value = illnesses.value.map((illness) => {
    const kind = kindMap.get(illness.kindId) || {};
    return {
      ...illness,
      kindName: illness.kindName || kind.name || '',
      kindInfo: kind.info || '',
      pageviews: viewMap.get(illness.id) || illness.pageviews || 0
    };
  });
}

async function loadAllData() {
  loading.value = true;
  errorMessage.value = '';

  try {
    const [kindResult, viewResult, illnessResult, relationResult, medicineResult] = await Promise.allSettled([
      illnessKindPage({ pageNum: 1, pageSize: 200 }),
      pageviewPage({ pageNum: 1, pageSize: 1000 }),
      illnessPage({ pageNum: 1, pageSize: 1000 }),
      illnessMedicinePage({ pageNum: 1, pageSize: 1000 }),
      medicinePage({ pageNum: 1, pageSize: 1000 })
    ]);

    illnessKindData.value = kindResult.status === 'fulfilled' ? unwrapPageData(kindResult.value) : [];
    pageviewPageData.value = viewResult.status === 'fulfilled' ? unwrapPageData(viewResult.value) : [];
    illnessMedicinePageData.value = relationResult.status === 'fulfilled' ? unwrapPageData(relationResult.value) : [];
    medicinePageData.value = medicineResult.status === 'fulfilled' ? unwrapPageData(medicineResult.value) : [];

    const illnessRecords = illnessResult.status === 'fulfilled' ? unwrapPageData(illnessResult.value) : [];
    illnesses.value = illnessRecords.map(sanitizeIllness);
    mergeAuxFields();

    if (!illnesses.value.length) {
      errorMessage.value = '当前后端没有返回可展示的疾病数据。';
    }
  } catch (error) {
    console.error(error);
    errorMessage.value = '获取疾病数据失败，请稍后再试。';
    ElMessage.error(errorMessage.value);
  } finally {
    loading.value = false;
  }
}

const filteredItems = computed(() => {
  const keyword = searchQuery.value.trim().toLowerCase();
  let list = illnesses.value.slice();

  if (selectedKindId.value !== null) {
    list = list.filter((item) => item.kindId === selectedKindId.value);
  }

  if (!keyword) return list;

  return list.filter((item) => {
    const name = (item.illnessName || '').toLowerCase();
    const symptom = stripText(item.illnessSymptom).toLowerCase();
    const reason = stripText(item.includeReason).toLowerCase();
    const prevent = stripText(item.specialSymptom).toLowerCase();
    const kindName = (item.kindName || getCategoryNameById(item.kindId) || '').toLowerCase();
    const medicines = getMedicinesByIllnessId(item.id).map((medicine) => (medicine.name || '').toLowerCase()).join(' ');

    return (
      name.includes(keyword) ||
      symptom.includes(keyword) ||
      reason.includes(keyword) ||
      prevent.includes(keyword) ||
      kindName.includes(keyword) ||
      medicines.includes(keyword)
    );
  });
});

const totalCount = computed(() => filteredItems.value.length);

const displayedItems = computed(() => {
  const start = (currentPage.value - 1) * pageSize.value;
  return filteredItems.value.slice(start, start + pageSize.value);
});

function handlePageChange(page) {
  currentPage.value = page;
  const node = document.querySelector('.card-grid');
  if (node) node.scrollIntoView({ behavior: 'smooth' });
}

function handleSizeChange(size) {
  pageSize.value = size;
  currentPage.value = 1;
}

function filterByKind(kindId) {
  selectedKindId.value = kindId;
  currentPage.value = 1;
}

function handleSearchInput() {
  if (searchTimer) clearTimeout(searchTimer);
  searchTimer = setTimeout(() => {
    currentPage.value = 1;
  }, 250);
}

function handleClear() {
  searchQuery.value = '';
  currentPage.value = 1;
}

function stripText(html) {
  if (!html) return '';
  const parser = new DOMParser();
  const doc = parser.parseFromString(DOMPurify.sanitize(html), 'text/html');
  return doc.body.textContent || '';
}

function escapeHtml(text) {
  return (text || '').replace(/[&<>"']/g, (char) => ({
    '&': '&amp;',
    '<': '&lt;',
    '>': '&gt;',
    '"': '&quot;',
    "'": '&#39;'
  }[char]));
}

function shortHtml(html, maxLength = 80) {
  const text = stripText(html);
  if (!text) return '<span>暂无内容</span>';
  const trimmed = text.length > maxLength ? `${text.slice(0, maxLength)}...` : text;
  return `<span>${escapeHtml(trimmed)}</span>`;
}

function formatDate(value) {
  if (!value) return '';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
}

function getCategoryNameById(kindId) {
  const category = illnessKindData.value.find((item) => item.id === kindId);
  return category?.name || '未分类';
}

function getMedicinesByIllnessId(illnessId) {
  const relations = illnessMedicinePageData.value.filter((relation) => relation.illnessId === illnessId);
  return relations.map((relation) => {
    const medicine = medicinePageData.value.find((item) => item.id === relation.medicineId) || {};
    return {
      id: relation.medicineId,
      name: medicine.medicineName || medicine.name || '未知药品'
    };
  });
}

async function gotoDetail(item) {
  try {
    await pageviewAdd({
      illnessId: item.id,
      pageviews: (item.pageviews || 0) + 1
    });
    const index = illnesses.value.findIndex((illness) => illness.id === item.id);
    if (index !== -1) {
      illnesses.value[index].pageviews = (illnesses.value[index].pageviews || 0) + 1;
    }
  } catch (error) {
    console.warn('pageviewAdd failed', error);
  } finally {
    router.push({ path: '/illnessDetail', query: { id: String(item.id) } });
  }
}

const pigImages = [
  new URL('@/assets/images/illnessImg/pig1.jpg', import.meta.url).href,
  new URL('@/assets/images/illnessImg/pig2.jpg', import.meta.url).href,
  new URL('@/assets/images/illnessImg/pig3.jpg', import.meta.url).href,
  new URL('@/assets/images/illnessImg/pig4.jpg', import.meta.url).href,
  new URL('@/assets/images/illnessImg/pig5.jpg', import.meta.url).href
];
const pneumoniaImage = '/src/assets/images/pig/illness.jpg';

function getStableImage(illness) {
  const name = String(illness?.illnessName || '');
  if (name.includes('猪肺炎')) {
    return pneumoniaImage;
  }
  const source = String(illness?.id || '');
  let hash = 0;
  for (let i = 0; i < source.length; i += 1) {
    hash += source.charCodeAt(i);
  }
  return pigImages[hash % pigImages.length];
}

onMounted(() => {
  loadAllData();
});
</script>

<style scoped>
.nav2 {
  height: 60px;
}

.find-illness-root {
  background: #f5f7fa;
  min-height: calc(100vh - 60px);
}

.container {
  display: flex;
  align-items: flex-start;
  gap: 20px;
  padding: 20px;
  max-width: 1200px;
  margin: 0 auto;
}

.fixed-sidebar {
  position: fixed;
  left: 20px;
  top: 80px;
  bottom: 20px;
  width: 240px;
  background: #fff;
  border-radius: 12px;
  padding: 10px;
  box-shadow: 0 8px 24px rgba(14, 30, 37, 0.06);
  overflow-y: auto;
  z-index: 50;
}

.type-list {
  list-style: none;
  padding: 8px;
  margin: 0;
}

.type-list li {
  padding: 10px 12px;
  margin-bottom: 8px;
  border-radius: 8px;
  cursor: pointer;
  transition: all 0.2s;
  text-align: center;
  color: #444;
}

.type-list li:hover {
  transform: translateX(6px);
  background: #f0f7ff;
}

.type-list li.active {
  background: linear-gradient(90deg, #e6f0ff, #f3fbff);
  color: #16a34a;
  font-weight: 600;
  box-shadow: 0 6px 18px rgba(64, 158, 255, 0.12);
  border-radius: 50px;
}

.content-area {
  margin-left: 280px;
  width: calc(100% - 280px);
  padding-bottom: 40px;
}

.top-controls {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 18px;
  margin-bottom: 14px;
}

.search-input {
  flex: 1;
}

.spacer {
  width: 8px;
}

.stats {
  color: #778;
  font-size: 14px;
}

.state-card {
  background: #fff;
  border-radius: 14px;
  padding: 36px 28px;
  box-shadow: 0 8px 28px rgba(14, 30, 37, 0.05);
  text-align: center;
  color: #4b5563;
}

.state-card h3 {
  margin: 0 0 10px;
  color: #1f2937;
}

.state-card p {
  margin: 0 0 18px;
  line-height: 1.7;
}

.card-grid {
  margin-top: 6px;
}

.card-grid-inner {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(720px, 1fr));
  gap: 18px;
}

.custom-card {
  background: #fff;
  border-radius: 14px;
  overflow: hidden;
  box-shadow: 0 8px 28px rgba(14, 30, 37, 0.05);
}

.card-body {
  display: flex;
  gap: 18px;
  align-items: stretch;
  cursor: pointer;
  padding: 14px;
}

.card-left {
  flex: 0 0 200px;
  width: 200px;
  height: 140px;
  border-radius: 12px;
  overflow: hidden;
  background: linear-gradient(180deg, #fafafa, #f3f5f7);
  display: flex;
  align-items: center;
  justify-content: center;
}

.illness-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.card-right {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.card-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}

.card-title {
  font-size: 18px;
  margin: 0;
  color: #222;
  font-weight: 700;
}

.card-meta {
  color: #889;
  font-size: 13px;
  margin-bottom: 6px;
}

.card-descs {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.desc-row {
  display: flex;
  gap: 12px;
  align-items: flex-start;
}

.label {
  min-width: 78px;
  color: #7a7a7a;
  font-weight: 600;
}

.value {
  color: #444;
  font-size: 14px;
  line-height: 1.7;
  max-height: 3.6em;
  overflow: hidden;
}

.medicine-list .medicine-link {
  color: #409eff;
  margin-right: 4px;
}

.card-actions {
  margin-top: 8px;
  display: flex;
  gap: 8px;
  align-items: center;
}

.pagination-container {
  margin-top: 26px;
  display: flex;
  justify-content: center;
}

@media (max-width: 1100px) {
  .card-grid-inner {
    grid-template-columns: 1fr;
  }

  .content-area {
    margin-left: 20px;
    width: calc(100% - 40px);
  }

  .fixed-sidebar {
    display: none;
  }
}

@media (max-width: 720px) {
  .card-body {
    flex-direction: column;
    gap: 12px;
  }

  .card-left {
    width: 100%;
    height: 180px;
  }
}
</style>
