<template>
  <div class="home-container">
    <nav1 :show-search="false" />
    <nav2 />

    <div class="main-content">
      <section class="hero-section">
        <section class="home-search-entry">
          <button class="home-search-card" type="button" @click="goToSearch">
            <span class="home-search-icon">
              <el-icon><Search /></el-icon>
            </span>
            <span class="home-search-text">
              <strong>站内搜索</strong>
              <em>搜索猪病、药品、症状和养殖知识</em>
            </span>
            <span class="home-search-action">进入搜索</span>
          </button>
        </section>

        <div class="hero-overlay">
          <img
            src="@/assets/images/pig/AIdoctor.png"
            alt="AI诊断"
            class="ai-icon"
            @click="goToDoctor"
          />
          <h1>智能兽医诊断</h1>
          <p class="ai-desc">AI 智能分析 · 精准诊断 · 在线问诊</p>
        </div>
      </section>

      <section class="feature-section">
        <div class="card card-illness" @click="router.push('/findIllness')">
          <img class="card-image" src="@/assets/images/pig/illness.jpg" loading="lazy" />
          <div class="card-content">
            <h2>疾病管理</h2>
            <p>实时掌握猪只疾病动态，科学分析病情趋势</p>
            <div class="card-footer">
              <span>查看更多</span>
              <el-icon><Right /></el-icon>
            </div>
          </div>
        </div>

        <div class="card card-medicine" @click="router.push('/findMedicines')">
          <div class="card-content">
            <h2>药品管理</h2>
            <p>智能管理药品库存，精准推荐配药方案</p>
            <div class="card-footer">
              <span>立即进入</span>
              <el-icon><Right /></el-icon>
            </div>
          </div>
          <img class="card-image" src="@/assets/images/pig/medicine.jpg" loading="lazy" />
        </div>
      </section>

      <section class="article-section">
        <h2>养殖知识 · 精选推荐</h2>
        <div class="article-list">
          <div
            v-for="item in articles"
            :key="item.articleId"
            class="article-card"
            @click="openFeaturedArticle(item)"
          >
            <img :src="item.img" loading="lazy" />
            <div class="article-info">
              <h3>{{ item.title }}</h3>
              <p>{{ item.desc }}</p>
              <div class="article-meta">
                <span>{{ item.year }}</span>
                <span>{{ item.time }}</span>
              </div>
            </div>
          </div>
        </div>

        <el-dialog
          v-model="showArticleDetail"
          width="min(960px, 92vw)"
          top="5vh"
          :show-close="false"
          destroy-on-close
          class="home-article-dialog"
        >
          <template #header>
            <div class="dialog-title">
              <span class="dialog-title-text">{{ articleDetail.title || '文章详情' }}</span>
              <button class="dialog-close" type="button" @click="closeFeaturedArticle">x</button>
            </div>
          </template>

          <div class="dialog-meta">
            <span>作者：{{ articleDetail.author || '佚名' }}</span>
            <span>发布时间：{{ articleDetail.dateText || '暂无时间' }}</span>
          </div>
          <div class="dialog-body" v-html="articleDetail.contentHtml"></div>
        </el-dialog>
      </section>
    </div>

    <buttom2 :hide-scau-link="true" />
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { Right, Search } from '@element-plus/icons-vue';
import nav1 from '@/components/nav1.vue';
import nav2 from '@/components/nav2.vue';
import buttom2 from '@/components/buttom2.vue';
import { getArticleInfo } from '@/api/admin/articles.js';
import pig3Image from '@/assets/images/pig/pig3.jpg';

const router = useRouter();
const goToDoctor = () => router.push('/doctor');
const goToSearch = () => router.push('/Search');

const articleSeeds = [
  {
    articleId: 1,
    img: 'https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcSMaSaRTpLFV6w6Kods_2pvoGn8b5esZb0smQ&s',
    fallbackTitle: '为什么母猪生产完不吃食？',
    fallbackDesc: '围绕母猪产后食欲不振的病因、症状和基础处理思路，整理常见养殖场景中的判断要点。',
    fallbackDate: '2025-04-04 05:00:42'
  },
  {
    articleId: 2,
    img: pig3Image,
    fallbackTitle: '为什么仔猪总是反复拉稀无法根治？',
    fallbackDesc: '从温度、断奶补料和母猪奶水质量三个方向，解释仔猪腹泻反复出现的常见原因。',
    fallbackDate: '2025-04-04 07:34:23'
  },
  {
    articleId: 28,
    img: 'https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcQ-RtENh7N6z0BJ55fyvSFoP6RmXM2eExG9DA&s',
    fallbackTitle: '猪场消毒必看：过硫酸氢钾复合盐详解',
    fallbackDesc: '围绕猪场消毒方案、非洲猪瘟防控场景和消毒剂选择，梳理日常防疫管理中的关键点。',
    fallbackDate: '2025-04-11 10:32:45'
  },
  {
    articleId: 30,
    img: 'https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcQrA_iWzL1ZTFQzOp2MZ6FsBpa4Yi_a4AeBfw&s',
    fallbackTitle: '新建猪舍需要注意什么',
    fallbackDesc: '从选址、通风、密度和污水处理等维度，梳理猪舍建设和改造时最容易忽视的基础事项。',
    fallbackDate: '2025-04-11 10:33:33'
  }
];

const articles = ref(
  articleSeeds.map((seed) => ({
    articleId: seed.articleId,
    img: seed.img,
    title: seed.fallbackTitle,
    desc: seed.fallbackDesc,
    year: formatYear(seed.fallbackDate),
    time: formatTime(seed.fallbackDate),
    author: '佚名',
    dateText: formatDate(seed.fallbackDate),
    contentHtml: '<p>暂无详情内容</p>'
  }))
);

const showArticleDetail = ref(false);
const articleDetail = ref({
  articleId: null,
  title: '',
  author: '',
  dateText: '',
  contentHtml: '<p>暂无详情内容</p>'
});

function normalizeHtml(content = '') {
  return content
    .replace(/&nbsp;/g, ' ')
    .replace(/<br\s*\/?>/gi, '<br>')
    .replace(/(<br>\s*){3,}/gi, '<br><br>');
}

function stripHtml(content = '') {
  return normalizeHtml(content)
    .replace(/<[^>]+>/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

function summarizeText(content = '', maxLength = 72) {
  const plain = stripHtml(content);
  if (!plain) return '暂无摘要';
  return plain.length > maxLength ? `${plain.slice(0, maxLength)}...` : plain;
}

function formatYear(value) {
  if (!value) return '未知年份';
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? String(value).slice(0, 4) : String(date.getFullYear());
}

function formatTime(value) {
  if (!value) return '--:--';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) {
    const parts = String(value).split(' ');
    return parts[1]?.slice(0, 5) || '--:--';
  }
  return `${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`;
}

function formatDate(value) {
  if (!value) return '暂无时间';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return String(value);
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')} ${formatTime(value)}`;
}

function mapArticle(seed, payload = {}) {
  const dateValue = payload.createTime || payload.updateTime || seed.fallbackDate;
  return {
    articleId: seed.articleId,
    img: seed.img,
    title: payload.title || seed.fallbackTitle,
    desc: summarizeText(payload.content || seed.fallbackDesc),
    year: formatYear(dateValue),
    time: formatTime(dateValue),
    author: payload.author || '佚名',
    dateText: formatDate(dateValue),
    contentHtml: normalizeHtml(payload.content || `<p>${seed.fallbackDesc}</p>`)
  };
}

async function loadFeaturedArticles() {
  const results = await Promise.allSettled(
    articleSeeds.map((seed) => getArticleInfo(seed.articleId))
  );

  articles.value = articleSeeds.map((seed, index) => {
    const result = results[index];
    if (result.status === 'fulfilled' && result.value?.code === 200 && result.value?.data) {
      return mapArticle(seed, result.value.data);
    }
    return mapArticle(seed);
  });
}

function openFeaturedArticle(item) {
  articleDetail.value = {
    articleId: item.articleId,
    title: item.title,
    author: item.author,
    dateText: item.dateText,
    contentHtml: item.contentHtml
  };
  showArticleDetail.value = true;
}

function closeFeaturedArticle() {
  showArticleDetail.value = false;
}

onMounted(() => {
  loadFeaturedArticles();
});
</script>

<style scoped>
.home-container {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  background: linear-gradient(180deg, #f9fbfd 0%, #eef3f8 100%);
}

.home-search-entry {
  position: absolute;
  top: 28px;
  left: 50%;
  z-index: 2;
  width: min(720px, calc(100% - 80px));
  margin: 0;
  transform: translateX(-50%);
}

.home-search-card {
  width: 100%;
  min-height: 72px;
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 14px 20px;
  border: 1px solid rgba(18, 180, 139, 0.14);
  border-radius: 18px;
  background: rgba(255, 255, 255, 0.96);
  box-shadow: 0 12px 30px rgba(15, 45, 75, 0.1);
  color: #0a2440;
  cursor: pointer;
  text-align: left;
  transition: all 0.3s ease;
}

.home-search-card:hover {
  transform: translateY(-5px) scale(1.015);
  box-shadow: 0 15px 40px rgba(0, 180, 255, 0.22);
}

.home-search-icon {
  width: 42px;
  height: 42px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 14px;
  background: #e9f8f4;
  color: #12b48b;
  font-size: 20px;
}

.home-search-text {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.home-search-text strong {
  font-size: 18px;
}

.home-search-text em {
  color: #5f6f82;
  font-size: 14px;
  font-style: normal;
}

.home-search-action {
  padding: 8px 14px;
  border-radius: 999px;
  background: #12b48b;
  color: #ffffff;
  font-size: 14px;
  font-weight: 700;
  white-space: nowrap;
}

.hero-section {
  position: relative;
  height: 80vh;
  display: flex;
  justify-content: center;
  align-items: center;
  text-align: center;
  background: url('@/assets/images/pig/background.png') no-repeat center center / cover;
}

.hero-overlay {
  position: absolute;
  top: 48px;
  left: 12px;
  z-index: 1;
  width: min(240px, calc(100% - 40px));
}

.hero-overlay h1 {
  font-size: 30px;
  color: #0a2440;
  margin: 12px 0 6px;
  font-weight: 700;
}

.ai-desc {
  font-size: 14px;
  color: #555;
}

.ai-icon {
  width: 150px;
  height: 150px;
  border-radius: 50%;
  cursor: pointer;
  background: linear-gradient(135deg, #12b48b, #00b4ff);
  padding: 15px;
  box-shadow: 0 0 35px rgba(18, 180, 139, 0.5);
  animation: pulse 2.8s infinite ease-in-out;
}

@keyframes pulse {
  0%,
  100% {
    transform: scale(1);
    box-shadow: 0 0 35px rgba(18, 180, 139, 0.4);
  }

  50% {
    transform: scale(1.05);
    box-shadow: 0 0 55px rgba(18, 180, 139, 0.6);
  }
}

.feature-section {
  display: flex;
  justify-content: center;
  flex-wrap: wrap;
  gap: 60px;
  margin-top: -140px;
  padding: 40px 20px;
  position: relative;
  z-index: 3;
}

.card {
  display: flex;
  align-items: center;
  background: #fff;
  border-radius: 20px;
  box-shadow: 0 8px 25px rgba(0, 0, 0, 0.08);
  transition: all 0.3s ease;
  cursor: pointer;
  overflow: hidden;
}

.card:hover {
  transform: translateY(-8px);
  box-shadow: 0 15px 40px rgba(0, 180, 255, 0.25);
}

.card-image {
  width: 220px;
  height: 220px;
  object-fit: cover;
}

.card-content {
  padding: 25px;
}

.card-content h2 {
  color: #007aff;
  margin-bottom: 10px;
}

.card-footer {
  display: flex;
  align-items: center;
  gap: 6px;
  color: #12b48b;
}

.article-section {
  width: 90%;
  margin: 80px auto;
}

.article-section h2 {
  text-align: center;
  font-size: 28px;
  color: #0a2440;
  margin-bottom: 30px;
}

.article-list {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(250px, 1fr));
  gap: 25px;
}

.article-card {
  background: linear-gradient(145deg, #0b223d, #0a192f);
  color: #fff;
  border-radius: 15px;
  overflow: hidden;
  transition: 0.3s;
  cursor: pointer;
}

.article-card:hover {
  transform: translateY(-5px);
  box-shadow: 0 0 30px rgba(0, 200, 255, 0.4);
}

.article-card img {
  width: 100%;
  height: 160px;
  object-fit: cover;
}

.article-info {
  padding: 15px;
}

.article-info h3 {
  margin: 0 0 10px;
  line-height: 1.6;
}

.article-info p {
  color: #cfdfff;
  font-size: 13px;
  margin-bottom: 8px;
  line-height: 1.7;
  min-height: 66px;
}

.article-meta {
  display: flex;
  justify-content: space-between;
  color: #aaa;
  font-size: 12px;
}

.dialog-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.dialog-title-text {
  font-size: 22px;
  font-weight: 700;
  color: #0a2440;
}

.dialog-close {
  border: none;
  background: transparent;
  color: #606266;
  font-size: 28px;
  line-height: 1;
  cursor: pointer;
}

.dialog-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
  color: #6b7280;
  font-size: 14px;
  margin-bottom: 18px;
}

.dialog-body {
  max-height: 68vh;
  overflow-y: auto;
  color: #374151;
  line-height: 1.9;
}

.dialog-body :deep(p),
.dialog-body :deep(li) {
  margin: 0 0 12px;
}
</style>
