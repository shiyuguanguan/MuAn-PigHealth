<template>
  <el-card class="detail-card" v-loading="spinLoading">
    <div class="header">
      <p class="eyebrow">{{ form.source || '站内资讯' }} · {{ form.publishDateLabel }}</p>
      <h2>{{ form.title }}</h2>
      <div class="meta">
        <span>作者：{{ form.author || '项目编辑部' }}</span>
        <span v-if="form.url">来源链接：{{ form.url }}</span>
      </div>
    </div>

    <section class="section" v-if="form.summaryText">
      <h3>摘要</h3>
      <p class="summary">{{ form.summaryText }}</p>
    </section>

    <section class="section">
      <h3>正文</h3>
      <div class="rich-content" v-html="form.content"></div>
    </section>

    <div class="footer">
      <el-button @click="cancelBtnClick">关闭</el-button>
    </div>
  </el-card>
</template>

<script setup>
import { reactive, ref, watch } from 'vue';
import { ElMessage } from 'element-plus';
import { newsArticlesGetInfo } from '@/api/newsArticles.js';
import { decorateNewsRecord } from '@/utils/content';

const props = defineProps({
  params: {
    type: Object,
    default: () => ({})
  }
});

const emits = defineEmits(['cancel']);
const spinLoading = ref(false);
const form = reactive({
  title: '',
  author: '',
  source: '',
  summaryText: '',
  publishDateLabel: '',
  url: '',
  content: ''
});

function loadNewsInfo(id) {
  spinLoading.value = true;
  newsArticlesGetInfo(id)
    .then((res) => {
      if (res.code === 200 && res.data) {
        Object.assign(form, decorateNewsRecord(res.data));
      } else {
        ElMessage.error('获取新闻资讯信息失败');
      }
    })
    .catch(() => ElMessage.error('获取新闻资讯信息失败'))
    .finally(() => {
      spinLoading.value = false;
    });
}

watch(
  () => props.params,
  (newVal) => {
    if (newVal?.id) {
      loadNewsInfo(newVal.id);
    }
  },
  { immediate: true, deep: true }
);

function cancelBtnClick() {
  emits('cancel');
}
</script>

<style scoped>
.detail-card {
  min-height: calc(100vh - 120px);
}

.header h2,
.section h3 {
  margin: 0;
}

.eyebrow {
  margin: 0 0 10px;
  color: #169c6b;
  font-size: 13px;
  font-weight: 700;
}

.meta {
  display: flex;
  gap: 18px;
  flex-wrap: wrap;
  margin-top: 12px;
  color: #71808d;
}

.section {
  margin-top: 24px;
  padding-top: 20px;
  border-top: 1px solid #eef2f6;
}

.summary {
  margin: 12px 0 0;
  padding: 16px;
  background: #f7faf8;
  border-radius: 12px;
  line-height: 1.75;
  color: #4f5f56;
}

.rich-content {
  margin-top: 16px;
  line-height: 1.85;
  color: #2d3a32;
}

.rich-content :deep(p) {
  margin: 0 0 16px;
}

.rich-content :deep(img) {
  max-width: 100%;
  border-radius: 10px;
}

.footer {
  display: flex;
  justify-content: flex-end;
  margin-top: 28px;
}
</style>
