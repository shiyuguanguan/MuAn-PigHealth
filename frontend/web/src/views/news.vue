<template>
  <nav1 />
  <nav2 />
  <section class="news-page">
    <div class="hero">
      <div>
        <p class="eyebrow">新闻资讯</p>
        <h1>行业新闻</h1>
      </div>
    </div>

    <div v-if="loading" class="state-card">
      <h3>正在加载新闻</h3>
      <p>请稍候，正在获取最新新闻数据。</p>
    </div>

    <div v-else-if="errorMessage" class="state-card">
      <h3>加载失败</h3>
      <p>{{ errorMessage }}</p>
      <el-button type="success" @click="fetchNewsList">重新加载</el-button>
    </div>

    <div v-else-if="!pagedNews.length" class="state-card">
      <h3>暂无新闻</h3>
      <p>当前后台还没有可展示的新闻资讯，请先在后台新增新闻内容。</p>
    </div>

    <div v-else class="news-grid">
      <article v-for="news in pagedNews" :key="news.id || news.title" class="news-card">
        <div class="card-top">
          <span class="news-tag">行业动态</span>
          <span class="news-time">{{ news.displayTime }}</span>
        </div>
        <h2 class="news-title">{{ news.title || '未命名新闻' }}</h2>
        <div class="news-meta">
          <span v-if="news.author">作者：{{ news.author }}</span>
          <span v-if="news.source">来源：{{ news.source }}</span>
        </div>
        <p class="news-summary">{{ news.summaryText }}</p>
        <div class="action-buttons">
          <a v-if="news.url" :href="news.url" class="news-link" target="_blank" rel="noopener noreferrer">来源链接</a>
          <span v-else class="news-link placeholder">站内内容</span>
          <el-button type="success" @click="openNewsDetail(news.id)">查看详情</el-button>
        </div>
      </article>
    </div>

    <div class="pagination" v-if="pagination.total > pagination.pageSize">
      <el-pagination
        v-model:current-page="pagination.pageNum"
        v-model:page-size="pagination.pageSize"
        :total="pagination.total"
        :page-sizes="[12]"
        layout="total, sizes, prev, pager, next"
        @current-change="handlePageChange"
        @size-change="handleSizeChange"
      />
    </div>

    <div v-if="showDetail" class="modal" @click.self="closeDetail">
      <div class="modal-content">
        <button class="close" type="button" @click="closeDetail">&times;</button>
        <p class="detail-eyebrow">{{ detailNews.source || '新闻详情' }} · {{ detailNews.displayTime || '暂无时间' }}</p>
        <h2 class="detail-title">{{ detailNews.title || '未命名新闻' }}</h2>
        <div class="detail-meta">
          <span v-if="detailNews.author">作者：{{ detailNews.author }}</span>
          <span v-if="detailNews.source">来源：{{ detailNews.source }}</span>
        </div>
        <div v-if="detailNews.summaryText" class="detail-summary">{{ detailNews.summaryText }}</div>
        <div class="detail-content" v-html="detailNews.contentHtml"></div>
      </div>
    </div>
  </section>
  <buttom2 />
</template>

<script setup>
import axios from 'axios';
import { computed, onMounted, ref } from 'vue';
import nav1 from '@/components/nav1.vue';
import nav2 from '@/components/nav2.vue';
import buttom2 from '@/components/buttom2.vue';

const newsRequest = axios.create({
  baseURL: 'http://localhost:19999',
  timeout: 60000,
  withCredentials: true
});

newsRequest.interceptors.request.use((config) => {
  const token = localStorage.getItem('token');
  if (token) {
    config.headers.satoken = token;
  }
  return config;
});

const allNews = ref([]);
const loading = ref(false);
const errorMessage = ref('');
const showDetail = ref(false);
const detailNews = ref({});
const pagination = ref({
  pageNum: 1,
  pageSize: 12,
  total: 0
});

const pagedNews = computed(() => {
  const start = (pagination.value.pageNum - 1) * pagination.value.pageSize;
  const end = start + pagination.value.pageSize;
  return allNews.value.slice(start, end);
});

function htmlToPlainText(value = '') {
  if (!value) return '';
  const doc = new DOMParser().parseFromString(String(value), 'text/html');
  return (doc.body.textContent || '')
    .replace(/\u00a0/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

function normalizeHtml(value = '') {
  if (!value) return '';
  const doc = new DOMParser().parseFromString(String(value), 'text/html');
  doc.querySelectorAll('script, style').forEach((node) => node.remove());
  return (doc.body.innerHTML || '').replace(/&nbsp;/gi, ' ').trim();
}

function summarizeText(value = '', maxLength = 96) {
  const text = htmlToPlainText(value);
  if (!text) return '暂无摘要';
  return text.length > maxLength ? `${text.slice(0, maxLength).trim()}...` : text;
}

function getTimeValue(record = {}) {
  return record.publishTime || record.createTime || record.updateTime || record.newsTime || '';
}

function formatTime(value) {
  if (!value) return '暂无时间';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return String(value);
  const yyyy = date.getFullYear();
  const mm = String(date.getMonth() + 1).padStart(2, '0');
  const dd = String(date.getDate()).padStart(2, '0');
  return `${yyyy}-${mm}-${dd}`;
}

function sortByRealTimeDesc(records = []) {
  return [...records].sort((a, b) => {
    const timeA = new Date(getTimeValue(a) || 0).getTime() || 0;
    const timeB = new Date(getTimeValue(b) || 0).getTime() || 0;
    return timeB - timeA;
  });
}

function mapNewsRecord(record = {}) {
  const displayTime = formatTime(getTimeValue(record));
  return {
    ...record,
    title: htmlToPlainText(record.title || '') || '未命名新闻',
    author: htmlToPlainText(record.author || ''),
    source: htmlToPlainText(record.source || ''),
    summaryText: summarizeText(record.summary || record.content || ''),
    displayTime,
    contentHtml: normalizeHtml(record.content || '') || `<p>${summarizeText(record.summary || '', 160)}</p>`
  };
}

async function fetchNewsList() {
  loading.value = true;
  errorMessage.value = '';
  try {
    const response = await newsRequest.post('/newsArticles/newsArticlesPage', {
      pageNum: 1,
      pageSize: 200
    });
    const payload = response?.data ?? response;
    if (payload?.code !== 200) {
      throw new Error(payload?.message || '新闻接口返回异常');
    }

    const rawList = Array.isArray(payload?.data?.data) ? payload.data.data : [];
    const mapped = sortByRealTimeDesc(rawList).map(mapNewsRecord);
    allNews.value = mapped;
    pagination.value.total = mapped.length;
    pagination.value.pageNum = 1;
  } catch (error) {
    console.error('获取新闻列表失败:', error);
    allNews.value = [];
    pagination.value.total = 0;
    errorMessage.value = '新闻数据暂时加载失败，请确认后端新闻接口可用后重试。';
  } finally {
    loading.value = false;
  }
}

async function openNewsDetail(id) {
  if (!id) return;
  try {
    const response = await newsRequest.get(`/newsArticles/getInfo?id=${id}`);
    const payload = response?.data ?? response;
    if (payload?.code !== 200) {
      throw new Error(payload?.message || '新闻详情接口返回异常');
    }
    detailNews.value = mapNewsRecord(payload.data || {});
    showDetail.value = true;
  } catch (error) {
    console.error('获取新闻详情失败:', error);
    const fallback = allNews.value.find((item) => item.id === id);
    if (fallback) {
      detailNews.value = fallback;
      showDetail.value = true;
    } else {
      errorMessage.value = '新闻详情加载失败，请稍后重试。';
    }
  }
}

function closeDetail() {
  showDetail.value = false;
}

function handlePageChange(currentPage) {
  pagination.value.pageNum = currentPage;
}

function handleSizeChange(pageSize) {
  pagination.value.pageSize = pageSize;
  pagination.value.pageNum = 1;
}

onMounted(fetchNewsList);
</script>

<style scoped>
.news-page {
  max-width: 1480px;
  margin: 0 auto;
  padding: 110px 28px 48px;
}

.hero {
  display: flex;
  justify-content: space-between;
  gap: 24px;
  align-items: flex-end;
  margin-bottom: 28px;
  padding: 28px 32px;
  border-radius: 28px;
  background:
    radial-gradient(circle at top left, rgba(32, 169, 127, 0.16), transparent 36%),
    linear-gradient(135deg, #f5fbf7 0%, #eef8ff 100%);
  border: 1px solid rgba(32, 169, 127, 0.12);
}

.eyebrow,
.detail-eyebrow {
  margin: 0 0 8px;
  color: #169c6b;
  font-size: 13px;
  font-weight: 700;
  letter-spacing: 0.08em;
}

.hero h1 {
  margin: 0 0 10px;
  font-size: 36px;
  line-height: 1.15;
  color: #183027;
}

.hero-copy {
  max-width: 760px;
  margin: 0;
  color: #4e645a;
  line-height: 1.7;
}

.state-card {
  padding: 42px 28px;
  border-radius: 24px;
  background: #fff;
  border: 1px solid rgba(18, 41, 31, 0.05);
  box-shadow: 0 16px 32px rgba(18, 41, 31, 0.08);
  text-align: center;
}

.state-card h3 {
  margin: 0 0 10px;
  color: #1d2b24;
}

.state-card p {
  margin: 0 0 18px;
  color: #5d6d63;
}

.news-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 24px;
}

.news-card {
  display: flex;
  flex-direction: column;
  gap: 14px;
  min-height: 380px;
  padding: 24px 22px 22px;
  border-radius: 20px;
  background: #fff;
  box-shadow: 0 16px 32px rgba(18, 41, 31, 0.08);
  border: 1px solid rgba(18, 41, 31, 0.05);
  transition: transform 0.2s ease, box-shadow 0.2s ease;
}

.news-card:hover {
  transform: translateY(-4px);
  box-shadow: 0 20px 40px rgba(18, 41, 31, 0.12);
}

.card-top,
.detail-meta,
.action-buttons {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  align-items: center;
  flex-wrap: wrap;
}

.news-meta {
  display: flex;
  align-items: center;
  gap: 10px 14px;
  min-height: 38px;
  flex-wrap: wrap;
}

.news-tag {
  display: inline-flex;
  align-items: center;
  padding: 6px 12px;
  border-radius: 999px;
  background: #edf9f4;
  color: #138b5d;
  font-size: 12px;
  font-weight: 700;
}

.news-time,
.news-meta,
.detail-meta {
  color: #718176;
  font-size: 13px;
}

.news-title,
.detail-title {
  margin: 0;
  color: #1d2b24;
  line-height: 1.4;
}

.news-title {
  font-size: 22px;
  min-height: 92px;
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.news-summary,
.detail-summary {
  margin: 0;
  color: #4c5d53;
  line-height: 1.75;
}

.news-summary {
  min-height: 98px;
  display: -webkit-box;
  -webkit-line-clamp: 4;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.detail-summary {
  padding: 16px 18px;
  border-radius: 14px;
  background: #f6faf8;
  border: 1px solid rgba(19, 139, 93, 0.08);
}

.news-link {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: #17835c;
  text-decoration: none;
  font-weight: 700;
}

.news-link.placeholder {
  color: #7b8a81;
  cursor: default;
}

.action-buttons {
  margin-top: auto;
  padding-top: 12px;
  border-top: 1px solid rgba(18, 41, 31, 0.06);
}

.pagination {
  margin-top: 28px;
  display: flex;
  justify-content: center;
}

.modal {
  display: flex;
  justify-content: center;
  align-items: center;
  position: fixed;
  inset: 0;
  z-index: 1000;
  background: rgba(13, 23, 18, 0.62);
  padding: 24px;
}

.modal-content {
  position: relative;
  width: min(980px, 100%);
  max-height: 90vh;
  overflow-y: auto;
  padding: 32px;
  border-radius: 24px;
  background: #fff;
  box-shadow: 0 24px 60px rgba(0, 0, 0, 0.2);
}

.close {
  position: absolute;
  top: 18px;
  right: 20px;
  border: none;
  background: transparent;
  font-size: 32px;
  color: #7a8a80;
  cursor: pointer;
}

.detail-content {
  margin-top: 18px;
  color: #2a392f;
  line-height: 1.85;
}

.detail-content :deep(p) {
  margin: 0 0 16px;
}

.detail-content :deep(h1),
.detail-content :deep(h2),
.detail-content :deep(h3),
.detail-content :deep(h4) {
  margin: 22px 0 12px;
  color: #1e3226;
}

.detail-content :deep(ul),
.detail-content :deep(ol) {
  padding-left: 22px;
}

@media (max-width: 768px) {
  .news-page {
    padding-top: 94px;
  }

  .news-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 16px;
  }

  .hero {
    flex-direction: column;
    align-items: flex-start;
  }

  .hero h1 {
    font-size: 28px;
  }

  .modal-content {
    padding: 24px 18px;
  }
}

@media (max-width: 1280px) {
  .news-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

@media (max-width: 960px) {
  .news-page {
    padding-left: 20px;
    padding-right: 20px;
  }

  .news-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .news-card {
    min-height: 360px;
  }
}

@media (max-width: 640px) {
  .news-grid {
    grid-template-columns: 1fr;
  }

  .news-title {
    min-height: auto;
  }

  .news-summary {
    min-height: auto;
  }
}
</style>
