<template>
  <div class="medicine-page">
    <div class="nav2">
      <nav2 />
    </div>

    <div class="container">
      <aside class="left-panel">
        <div class="tags-header">
          <h3>分类筛选</h3>
        </div>
        <div class="tag-list">
          <button
            class="tag"
            :class="{ active: currentType === '' }"
            @click="selectType('')"
            type="button"
          >
            全部
          </button>
          <button
            v-for="option in typeOptions"
            :key="option.value"
            class="tag"
            :class="{ active: currentType === option.value }"
            @click="selectType(option.value)"
            type="button"
          >
            {{ option.label }}
          </button>
        </div>
      </aside>

      <main class="right-panel">
        <div class="toolbar">
          <el-input
            v-model="searchText"
            placeholder="搜索药品名称 / 关键词 / 功效"
            clearable
            @input="onSearchInput"
            @clear="onSearchClear"
            class="search-input"
          />
          <div class="result-count">共 {{ filteredList.length }} 条结果</div>
        </div>

        <section class="list-area">
          <div v-if="loading" class="state-card">
            <h3>正在加载药品数据</h3>
            <p>请稍候，正在同步药品列表和分类信息。</p>
          </div>

          <div v-else-if="errorMessage" class="state-card">
            <h3>药品数据加载失败</h3>
            <p>{{ errorMessage }}</p>
            <el-button type="primary" @click="fetchData">重新加载</el-button>
          </div>

          <div v-else-if="filteredList.length === 0" class="state-card">
            <h3>没有找到符合条件的药品</h3>
            <p>可以尝试清空筛选条件，或输入更常见的药品名称和关键词。</p>
          </div>

          <div v-else class="grid">
            <article
              v-for="medicine in pagedList"
              :key="medicine.id"
              class="card"
              tabindex="0"
              role="button"
              @click="openDetail(medicine.id)"
              @keydown.enter="openDetail(medicine.id)"
            >
              <div class="thumb-wrap">
                <img
                  :src="getImageSrc(medicine)"
                  :alt="medicine.medicineName"
                  class="thumb"
                  loading="lazy"
                />
              </div>

              <div class="card-body">
                <header class="card-head">
                  <div>
                    <h4 class="title">{{ medicine.medicineName || '未命名药品' }}</h4>
                    <p class="brand">品牌：{{ medicine.medicineBrand || '暂无' }}</p>
                  </div>
                  <div class="price">￥{{ formatPrice(medicine.medicinePrice) }}</div>
                </header>

                <div class="meta">
                  <span class="type" :class="getTypeClass(medicine.medicineType)">
                    {{ getMedicineTypeName(medicine.medicineType) }}
                  </span>
                  <span class="keyword">关键词：{{ medicine.keyword || '暂无' }}</span>
                </div>

                <div class="desc-list">
                  <p class="desc-item"><strong>功效：</strong>{{ shorten(medicine.medicineEffect, 90) }}</p>
                  <p class="desc-item"><strong>用法：</strong>{{ shorten(medicine.usAge, 72) }}</p>
                  <p class="desc-item"><strong>禁忌：</strong>{{ shorten(medicine.taboo, 72) }}</p>
                </div>

                <div class="card-footer">
                  <span class="time">更新于 {{ formatDate(medicine.updateTime || medicine.createTime) }}</span>
                  <el-button type="primary" plain @click.stop="openDetail(medicine.id)">查看详情</el-button>
                </div>
              </div>
            </article>
          </div>
        </section>

        <footer class="pagination-wrap" v-if="filteredList.length > pageSize">
          <el-pagination
            v-model:current-page="currentPage"
            v-model:page-size="pageSize"
            :total="filteredList.length"
            layout="total, sizes, prev, pager, next, jumper"
            :page-sizes="[6, 12, 18, 24]"
            @current-change="handlePageChange"
            @size-change="handleSizeChange"
          />
        </footer>
      </main>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import nav2 from '@/components/nav2.vue';
import { medicinePage } from '@/api/admin/medicine.js';

const router = useRouter();

const searchText = ref('');
const currentType = ref('');
const loading = ref(false);
const errorMessage = ref('');
const currentPage = ref(1);
const pageSize = ref(6);
const medicines = ref([]);

let searchTimer = null;

const fallbackImage = new URL('@/assets/images/pig/medicine.jpg', import.meta.url).href;

function unwrapPageData(response) {
  if (response?.code !== 200) return [];
  const payload = response.data;
  if (Array.isArray(payload?.data)) return payload.data;
  if (Array.isArray(payload)) return payload;
  return [];
}

async function fetchData() {
  loading.value = true;
  errorMessage.value = '';

  try {
    const response = await medicinePage({ pageNum: 1, pageSize: 1000 });
    const records = unwrapPageData(response);
    medicines.value = records.map((record) => ({
      ...record,
      medicineName: record.medicineName || '未命名药品',
      medicineBrand: record.medicineBrand || '',
      medicineEffect: record.medicineEffect || '',
      usAge: record.usAge || '',
      taboo: record.taboo || '',
      keyword: record.keyword || '',
      medicinePrice: record.medicinePrice ?? 0,
      medicineType: record.medicineType ?? null
    }));

    if (!medicines.value.length) {
      errorMessage.value = '当前后端没有返回可展示的药品数据。';
    }
  } catch (error) {
    console.error('fetch medicine error', error);
    errorMessage.value = '获取药品数据失败，请稍后再试。';
  } finally {
    loading.value = false;
  }
}

const typeOptions = computed(() => {
  const typeSet = new Set();
  medicines.value.forEach((item) => {
    if (item.medicineType !== null && item.medicineType !== undefined && item.medicineType !== '') {
      typeSet.add(String(item.medicineType));
    }
  });

  return Array.from(typeSet)
    .sort((a, b) => Number(a) - Number(b))
    .map((value) => ({
      value,
      label: getMedicineTypeName(value)
    }));
});

const filteredList = computed(() => {
  const keyword = searchText.value.trim().toLowerCase();

  return medicines.value.filter((item) => {
    const hitType = !currentType.value || String(item.medicineType) === String(currentType.value);
    const hitKeyword = !keyword ||
      (item.medicineName || '').toLowerCase().includes(keyword) ||
      (item.keyword || '').toLowerCase().includes(keyword) ||
      (item.medicineEffect || '').toLowerCase().includes(keyword);

    return hitType && hitKeyword;
  });
});

const pagedList = computed(() => {
  const start = (currentPage.value - 1) * pageSize.value;
  return filteredList.value.slice(start, start + pageSize.value);
});

function onSearchInput() {
  if (searchTimer) clearTimeout(searchTimer);
  searchTimer = setTimeout(() => {
    currentPage.value = 1;
  }, 250);
}

function onSearchClear() {
  searchText.value = '';
  currentPage.value = 1;
}

function selectType(typeValue) {
  currentType.value = typeValue;
  currentPage.value = 1;
}

function handlePageChange(page) {
  currentPage.value = page;
}

function handleSizeChange(size) {
  pageSize.value = size;
  currentPage.value = 1;
}

function openDetail(id) {
  router.push({ name: 'MedicineDetail', params: { id } });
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
      return '未分类';
  }
}

function getTypeClass(type) {
  switch (Number(type)) {
    case 0:
      return 'western';
    case 1:
      return 'chinese';
    case 2:
      return 'patent';
    default:
      return 'neutral';
  }
}

function formatPrice(value) {
  const num = Number(value);
  return Number.isFinite(num) ? num.toFixed(2) : '0.00';
}

function formatDate(value) {
  if (!value) return '暂无时间';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
}

function shorten(text = '', max = 60) {
  if (!text) return '暂无';
  return text.length > max ? `${text.slice(0, max)}...` : text;
}

function getImageSrc(medicine) {
  const path = (medicine.imgPath || '').replace(/[<>]/g, '').trim();
  return path || fallbackImage;
}

onMounted(() => {
  fetchData();
});
</script>

<style scoped>
.medicine-page {
  background: #f6f7fb;
  min-height: 100vh;
}

.nav2 {
  height: 70px;
}

.container {
  display: flex;
  gap: 24px;
  padding: 20px;
  max-width: 1380px;
  margin: 0 auto;
}

.left-panel {
  width: 220px;
  min-width: 220px;
  background: #fff;
  border-radius: 12px;
  padding: 16px;
  box-shadow: 0 6px 18px rgba(16, 24, 40, 0.06);
  align-self: flex-start;
}

.tags-header {
  margin-bottom: 12px;
}

.tags-header h3 {
  margin: 0;
  font-size: 18px;
  color: #1f2937;
}

.tag-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.tag {
  border: none;
  background: #f0f6ff;
  color: #2c6bbe;
  padding: 9px 12px;
  border-radius: 999px;
  text-align: center;
  cursor: pointer;
  transition: transform 0.15s ease, background 0.15s ease;
}

.tag.active {
  background: #16a34a;
  color: #fff;
  transform: translateX(4px);
}

.right-panel {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.toolbar {
  display: flex;
  align-items: center;
  gap: 16px;
}

.search-input {
  max-width: 680px;
  width: 100%;
}

.result-count {
  color: #6b7280;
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

.grid {
  display: grid;
  gap: 18px;
}

.card {
  display: flex;
  gap: 24px;
  background: #fff;
  padding: 18px;
  border-radius: 18px;
  box-shadow: 0 6px 18px rgba(16, 24, 40, 0.04);
  cursor: pointer;
  transition: transform 0.18s ease, box-shadow 0.18s ease;
}

.card:hover {
  transform: translateY(-4px);
  box-shadow: 0 14px 32px rgba(16, 24, 40, 0.08);
}

.thumb-wrap {
  width: 220px;
  height: 220px;
  flex-shrink: 0;
  border-radius: 12px;
  overflow: hidden;
  background: #f3f4f6;
}

.thumb {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.card-body {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.card-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 16px;
}

.title {
  font-size: 22px;
  font-weight: 700;
  color: #222;
  margin: 0;
}

.brand {
  margin: 8px 0 0;
  color: #6b7280;
  font-size: 14px;
}

.price {
  color: #f56c6c;
  font-weight: 700;
  font-size: 28px;
  white-space: nowrap;
}

.meta {
  display: flex;
  gap: 12px;
  align-items: center;
  flex-wrap: wrap;
  font-size: 14px;
}

.type {
  padding: 4px 10px;
  border-radius: 999px;
  background: #eef2ff;
}

.type.western {
  color: #2563eb;
}

.type.chinese {
  color: #059669;
}

.type.patent {
  color: #d97706;
}

.type.neutral {
  color: #6b7280;
}

.keyword {
  color: #16a34a;
}

.desc-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.desc-item {
  margin: 0;
  color: #4b5563;
  line-height: 1.7;
}

.card-footer {
  margin-top: auto;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}

.time {
  color: #9ca3af;
  font-size: 13px;
}

.pagination-wrap {
  display: flex;
  justify-content: center;
  margin-top: 8px;
  padding-bottom: 24px;
}

@media (max-width: 1100px) {
  .container {
    flex-direction: column;
  }

  .left-panel {
    width: 100%;
    min-width: 0;
  }

  .tag-list {
    flex-direction: row;
    flex-wrap: wrap;
  }
}

@media (max-width: 780px) {
  .toolbar,
  .card,
  .card-head,
  .card-footer {
    flex-direction: column;
    align-items: stretch;
  }

  .thumb-wrap {
    width: 100%;
    height: 220px;
  }
}
</style>
