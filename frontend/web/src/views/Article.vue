<template>
  <nav2 />

  <div class="article-page">
    <aside class="fixed-sidebar">
      <h3>文章分类</h3>
      <ul class="type-list">
        <li :class="{ active: selectedTypeId === null }" @click="selectType(null)">
          全部
        </li>
        <li
          v-for="type in articleTypes"
          :key="type.typeId"
          :class="{ active: selectedTypeId === type.typeId }"
          @click="selectType(type.typeId)"
        >
          {{ type.typeName }}
        </li>
      </ul>
    </aside>

    <main class="content-container">
      <div v-if="loading" class="state-card">
        <h3>正在加载文章内容</h3>
        <p>请稍候，正在同步文章分类和文章列表。</p>
      </div>

      <div v-else-if="errorMessage" class="state-card">
        <h3>文章加载失败</h3>
        <p>{{ errorMessage }}</p>
        <el-button type="primary" @click="reloadPage">重新加载</el-button>
      </div>

      <template v-else>
        <div v-if="!articles.length" class="state-card">
          <h3>暂无文章</h3>
          <p>当前分类下还没有可展示的文章内容。</p>
        </div>

        <div v-else class="article-grid">
          <article
            v-for="article in articles"
            :key="article.id"
            class="card-item"
          >
            <div class="card-header">
              <span class="type-tag">{{ typeMap[article.typeId] || '未分类' }}</span>
              <div class="title-block">
                <h3 class="title">{{ article.title || '未命名文章' }}</h3>
                <p class="author">作者：{{ article.author || '佚名' }}</p>
              </div>
            </div>

            <p class="desc">{{ article.summaryText }}</p>

            <div class="footer">
              <span class="time">发布时间：{{ formatDate(article.createTime || article.updateTime) }}</span>
              <el-button type="primary" plain @click="viewDetail(article.id)">查看详情</el-button>
            </div>
          </article>
        </div>

        <div class="pagination-container" v-if="totalArticles > pageSize">
          <el-pagination
            v-model:current-page="currentPage"
            v-model:page-size="pageSize"
            :total="totalArticles"
            :page-sizes="[6, 8, 12, 16]"
            layout="total, sizes, prev, pager, next"
            @current-change="loadArticles"
            @size-change="handleSizeChange"
          />
        </div>
      </template>

      <el-dialog
        v-model="showDetail"
        width="min(980px, 92vw)"
        top="5vh"
        :show-close="false"
        destroy-on-close
        class="detail-dialog"
      >
        <template #header>
          <div class="dialog-title">
            <span class="dialog-title-text">{{ detail.title || '文章详情' }}</span>
            <button class="dialog-close" type="button" @click="closeDetail">×</button>
          </div>
        </template>

        <div class="detail-content">
          <div class="article-header">
            <div class="article-author">作者：{{ detail.author || '佚名' }}</div>
            <div class="article-time">发布时间：{{ formatDate(detail.createTime || detail.updateTime) }}</div>
            <div class="article-type">分类：{{ typeMap[detail.typeId] || '未分类' }}</div>
          </div>
          <div class="detail-body" v-html="detail.contentHtml"></div>
        </div>
      </el-dialog>
    </main>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue';
import { ElMessage } from 'element-plus';
import nav2 from '@/components/nav2.vue';
import { articlesPage, getArticleInfo } from '@/api/admin/articles.js';
import { articleTypesPage } from '@/api/admin/articleType.js';

const articleTypes = ref([]);
const articles = ref([]);
const selectedTypeId = ref(null);
const currentPage = ref(1);
const pageSize = ref(8);
const totalArticles = ref(0);
const loading = ref(false);
const errorMessage = ref('');
const showDetail = ref(false);
const detail = ref({
  title: '',
  author: '',
  contentHtml: '',
  createTime: '',
  updateTime: '',
  typeId: null
});

function unwrapPageResult(response) {
  if (response?.code !== 200) return { list: [], total: 0 };
  const payload = response.data;
  if (Array.isArray(payload?.data)) {
    return {
      list: payload.data,
      total: payload.total ?? payload.data.length ?? 0
    };
  }
  if (Array.isArray(payload)) {
    return {
      list: payload,
      total: payload.length
    };
  }
  return { list: [], total: 0 };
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

function mapArticle(record = {}) {
  return {
    ...record,
    title: record.title || '未命名文章',
    author: record.author || '佚名',
    summaryText: summarizeText(record.content || ''),
    contentHtml: normalizeHtml(record.content || '<p>暂无内容</p>')
  };
}

const typeMap = computed(() =>
  articleTypes.value.reduce((map, item) => {
    map[item.typeId] = item.typeName;
    return map;
  }, {})
);

async function loadTypes() {
  const response = await articleTypesPage({ pageNum: 1, pageSize: 200 });
  const { list } = unwrapPageResult(response);
  articleTypes.value = list.map((item) => ({
    typeId: item.typeId,
    typeName: item.typeName || '未分类'
  }));
}

async function loadArticles() {
  const params = {
    pageNum: currentPage.value,
    pageSize: pageSize.value
  };

  if (selectedTypeId.value !== null) {
    params.typeId = selectedTypeId.value;
  }

  const response = await articlesPage(params);
  const { list, total } = unwrapPageResult(response);
  articles.value = list.map(mapArticle);
  totalArticles.value = total;
}

async function reloadPage() {
  loading.value = true;
  errorMessage.value = '';
  try {
    await loadTypes();
    await loadArticles();
  } catch (error) {
    console.error(error);
    errorMessage.value = articleTypes.value.length ? '文章加载失败，请稍后再试。' : '类型加载失败，请稍后再试。';
    ElMessage.error(errorMessage.value);
  } finally {
    loading.value = false;
  }
}

function selectType(typeId) {
  selectedTypeId.value = typeId;
  currentPage.value = 1;
  reloadPage();
}

function handleSizeChange(size) {
  pageSize.value = size;
  currentPage.value = 1;
  loadArticles().catch((error) => {
    console.error(error);
    ElMessage.error('文章加载失败，请稍后再试。');
  });
}

async function viewDetail(articleId) {
  try {
    const response = await getArticleInfo(articleId);
    if (response?.code !== 200 || !response.data) {
      ElMessage.error('文章详情加载失败');
      return;
    }
    detail.value = mapArticle(response.data);
    showDetail.value = true;
  } catch (error) {
    console.error(error);
    ElMessage.error('文章详情加载失败');
  }
}

function closeDetail() {
  showDetail.value = false;
}

function formatDate(value) {
  if (!value) return '暂无时间';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
}

onMounted(() => {
  reloadPage();
});
</script>

<style scoped>
.article-page {
  display: flex;
  align-items: flex-start;
  gap: 24px;
  max-width: 1360px;
  margin: 0 auto;
  padding: 88px 20px 32px;
  min-height: calc(100vh - 60px);
  background: #f5f7fa;
  box-sizing: border-box;
}

.fixed-sidebar {
  position: sticky;
  top: 88px;
  width: 220px;
  flex: 0 0 220px;
  background: #fff;
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.06);
  padding: 20px;
  z-index: 1;
  overflow-y: auto;
  border-radius: 14px;
  max-height: calc(100vh - 112px);
  box-sizing: border-box;
}

.fixed-sidebar h3 {
  margin-top: 0;
  margin-bottom: 15px;
  color: #333;
  font-weight: 600;
  border-bottom: 1px solid #eee;
  padding-bottom: 10px;
}

.type-list {
  list-style: none;
  padding: 0;
  margin: 0;
}

.type-list li {
  padding: 10px 8px;
  margin-bottom: 8px;
  cursor: pointer;
  border-radius: 6px;
  text-align: center;
  transition: all 0.3s;
}

.type-list li.active,
.type-list li:hover {
  background: #e8f4ff;
  color: rgb(22, 163, 74);
  transform: translateX(5px);
}

.type-list li.active {
  font-weight: 600;
  box-shadow: 0 2px 8px rgba(64, 158, 255, 0.2);
}

.content-container {
  flex: 1;
  min-width: 0;
  padding: 0 0 12px;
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

.article-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
  gap: 20px;
}

.card-item {
  background: #fff;
  border-radius: 12px;
  overflow: hidden;
  box-shadow: 0 3px 10px rgba(0, 0, 0, 0.08);
  transition: transform 0.3s, box-shadow 0.3s;
  padding: 18px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.card-item:hover {
  transform: translateY(-5px);
  box-shadow: 0 8px 20px rgba(0, 0, 0, 0.12);
}

.card-header {
  display: flex;
  align-items: flex-start;
  gap: 12px;
}

.type-tag {
  flex-shrink: 0;
  background: #409eff;
  color: #fff;
  padding: 4px 10px;
  border-radius: 999px;
  font-size: 12px;
}

.title-block {
  flex: 1;
}

.title {
  font-size: 18px;
  font-weight: 600;
  margin: 0;
  color: #333;
  line-height: 1.5;
}

.author {
  font-size: 13px;
  color: #909399;
  margin: 8px 0 0;
}

.desc {
  font-size: 14px;
  color: #666;
  line-height: 1.8;
  margin: 0;
  min-height: 76px;
}

.footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  font-size: 12px;
  color: #909399;
  border-top: 1px solid #f0f0f0;
  padding-top: 14px;
  margin-top: auto;
}

.pagination-container {
  display: flex;
  justify-content: center;
  margin-top: 30px;
}

.dialog-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.dialog-title-text {
  font-size: 20px;
  font-weight: 700;
  color: #1f2937;
}

.dialog-close {
  border: none;
  background: transparent;
  font-size: 26px;
  line-height: 1;
  cursor: pointer;
  color: #606266;
}

.detail-content {
  padding: 4px 2px 12px;
}

.article-header {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
  padding-bottom: 14px;
  margin-bottom: 18px;
  border-bottom: 1px solid #eee;
  color: #6b7280;
}

.detail-body {
  line-height: 1.9;
  color: #374151;
  font-size: 15px;
}

@media (max-width: 992px) {
  .article-page {
    gap: 18px;
    padding-left: 16px;
    padding-right: 16px;
  }

  .fixed-sidebar {
    width: 180px;
    flex-basis: 180px;
    padding: 14px;
  }

  .content-container {
    min-width: 0;
  }
}

@media (max-width: 768px) {
  .article-page {
    flex-direction: column;
    gap: 14px;
    padding-top: 76px;
    padding-left: 12px;
    padding-right: 12px;
  }

  .fixed-sidebar {
    position: static;
    width: 100%;
    flex-basis: auto;
    margin: 0;
    box-shadow: 0 2px 8px rgba(0, 0, 0, 0.08);
    max-height: none;
  }

  .content-container {
    width: 100%;
  }

  .article-grid {
    grid-template-columns: 1fr;
  }

  .footer {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>
