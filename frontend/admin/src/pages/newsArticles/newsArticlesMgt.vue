<template>
  <el-card class="page-card">
    <div class="page-head">
      <div>
        <h1>News Management</h1>
        <p>Showing the real news records from the backend, ordered by publish time.</p>
      </div>
      <div class="head-actions">
        <el-button type="primary" @click="addBtnClick">
          <el-icon><Plus /></el-icon>
          Add News
        </el-button>
        <el-button circle @click="loadNews(true)">
          <el-icon><Refresh /></el-icon>
        </el-button>
      </div>
    </div>

    <el-form :model="searchForm" inline class="search-bar">
      <el-form-item label="Title">
        <el-input v-model="searchForm.title" placeholder="Search by title" clearable />
      </el-form-item>
      <el-form-item label="Author">
        <el-input v-model="searchForm.author" placeholder="Search by author" clearable />
      </el-form-item>
      <el-form-item label="Source">
        <el-input v-model="searchForm.source" placeholder="Search by source" clearable />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" @click="applyFilter">
          <el-icon><Search /></el-icon>
          Search
        </el-button>
        <el-button @click="loadNews(true)">Reset</el-button>
      </el-form-item>
    </el-form>

    <el-table
      :data="pagedRecords"
      :loading="loading"
      border
      class="news-table"
      :header-cell-style="{ background: '#f6f8fb', fontWeight: 700 }"
    >
      <el-table-column prop="title" label="Title" min-width="260" />
      <el-table-column prop="author" label="Author" min-width="110" align="center" />
      <el-table-column prop="source" label="Source" min-width="180" />
      <el-table-column label="Summary" min-width="260">
        <template #default="{ row }">
          <el-tooltip :content="row.summaryText" placement="top" :disabled="row.summaryText.length < 40">
            <span class="ellipsis-2">{{ row.summaryText || 'No summary' }}</span>
          </el-tooltip>
        </template>
      </el-table-column>
      <el-table-column label="Publish Date" width="140" align="center">
        <template #default="{ row }">
          {{ row.publishDateLabel }}
        </template>
      </el-table-column>
      <el-table-column label="Actions" width="280" fixed="right" align="center">
        <template #default="{ row }">
          <el-space>
            <el-button type="info" @click="detailBtnClick(row.id)">
              <el-icon><View /></el-icon>
              Detail
            </el-button>
            <el-button type="primary" @click="updateBtnClick(row.id)">
              <el-icon><Edit /></el-icon>
              Edit
            </el-button>
            <el-popconfirm title="Delete this news item?" @confirm="deleteBtnOkClick(row.id)">
              <template #reference>
                <el-button type="danger">
                  <el-icon><Delete /></el-icon>
                  Delete
                </el-button>
              </template>
            </el-popconfirm>
          </el-space>
        </template>
      </el-table-column>
    </el-table>

    <div class="pager">
      <el-pagination
        v-if="filteredRecords.length > 0"
        v-model:current-page="pagination.pageNum"
        v-model:page-size="pagination.pageSize"
        :page-sizes="[10, 20, 50]"
        :total="filteredRecords.length"
        layout="total, sizes, prev, pager, next, jumper"
      />
    </div>

    <el-dialog v-model="modal.visible" fullscreen :close-on-click-modal="false" draggable>
      <template #header>{{ modal.title }}</template>
      <component :is="modal.component" :params="modal.params" @ok="onOk" @cancel="onCancel" v-if="modal.visible" />
    </el-dialog>

    <el-dialog v-model="detailModal.visible" fullscreen :close-on-click-modal="false" draggable>
      <template #header>{{ detailModal.title }}</template>
      <component :is="detailModal.component" :params="detailModal.params" @cancel="detailOnCancel" v-if="detailModal.visible" />
    </el-dialog>
  </el-card>
</template>

<script setup>
import { computed, onMounted, reactive, shallowRef, ref } from 'vue';
import { Delete, Edit, Plus, Refresh, Search, View } from '@element-plus/icons-vue';
import { ElMessage } from 'element-plus';
import { newsArticlesDelete, newsArticlesPage } from '@/api/newsArticles.js';
import newsArticlesEdit from '@/pages/newsArticles/newsArticlesEdit.vue';
import newsArticlesDetail from '@/pages/newsArticles/newsArticlesDetail.vue';
import { sortNewsForShowcase } from '@/utils/content';

const loading = ref(false);
const allRecords = ref([]);
const filteredRecords = ref([]);

const searchForm = reactive({
  title: '',
  author: '',
  source: ''
});

const pagination = reactive({
  pageNum: 1,
  pageSize: 10
});

const modal = reactive({
  visible: false,
  title: 'News Management',
  params: {},
  component: null
});

const detailModal = reactive({
  visible: false,
  title: 'News Detail',
  params: {},
  component: null
});

const pagedRecords = computed(() => {
  const start = (pagination.pageNum - 1) * pagination.pageSize;
  const end = start + pagination.pageSize;
  return filteredRecords.value.slice(start, end);
});

async function loadNews(reset = false) {
  if (reset) {
    searchForm.title = '';
    searchForm.author = '';
    searchForm.source = '';
    pagination.pageNum = 1;
    pagination.pageSize = 10;
  }

  loading.value = true;
  try {
    const res = await newsArticlesPage({ pageNum: 1, pageSize: 100 });
    if (res.code === 200) {
      allRecords.value = sortNewsForShowcase(res.data.data || []);
      applyFilter();
    } else {
      ElMessage.error(res.message || 'Failed to load news list');
    }
  } finally {
    loading.value = false;
  }
}

function applyFilter() {
  const title = searchForm.title.trim().toLowerCase();
  const author = searchForm.author.trim().toLowerCase();
  const source = searchForm.source.trim().toLowerCase();
  filteredRecords.value = allRecords.value.filter((item) => {
    return (!title || item.title.toLowerCase().includes(title))
      && (!author || (item.author || '').toLowerCase().includes(author))
      && (!source || (item.source || '').toLowerCase().includes(source));
  });
  pagination.pageNum = 1;
}

function addBtnClick() {
  modal.visible = true;
  modal.title = 'Add News';
  modal.component = shallowRef(newsArticlesEdit);
  modal.params = { operationType: 'add' };
}

function updateBtnClick(id) {
  modal.visible = true;
  modal.title = 'Edit News';
  modal.component = shallowRef(newsArticlesEdit);
  modal.params = { operationType: 'update', id };
}

function detailBtnClick(id) {
  detailModal.visible = true;
  detailModal.title = 'News Detail';
  detailModal.component = shallowRef(newsArticlesDetail);
  detailModal.params = { id };
}

function deleteBtnOkClick(id) {
  newsArticlesDelete(id)
    .then((res) => {
      if (res.code === 200) {
        ElMessage.success('Deleted successfully');
        loadNews(false);
      } else {
        ElMessage.error(res.message || 'Delete failed');
      }
    })
    .catch(() => ElMessage.error('Delete request failed'));
}

function onOk() {
  modal.visible = false;
  loadNews(false);
}

function onCancel() {
  modal.visible = false;
}

function detailOnCancel() {
  detailModal.visible = false;
}

onMounted(() => {
  loadNews(true);
});
</script>

<style scoped>
.page-card {
  height: 100%;
}

.page-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 16px;
  margin-bottom: 18px;
}

.page-head h1 {
  margin: 0 0 8px;
}

.page-head p {
  margin: 0;
  color: #73808d;
}

.head-actions,
.search-bar {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
}

.search-bar {
  margin-bottom: 16px;
}

.news-table {
  height: calc(100vh - 330px);
}

.ellipsis-2 {
  display: -webkit-box;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
  overflow: hidden;
  line-height: 1.65;
  color: #52606d;
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
