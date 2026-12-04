<!-- 工作台：展示平台核心运营统计 -->
<template>
  <div class="home-page">
    <a-card :bordered="false" class="welcome-card">
      <div class="welcome-main">
        <div>
          <h2 class="welcome-title">{{ greeting }}，{{ userStore.admin?.realName ?? '管理员' }}</h2>
          <p class="welcome-desc">欢迎回到 AI 健康问诊管理后台，以下为平台实时运营概览。</p>
        </div>
        <a-tag color="blue">{{ userStore.roleLabel }}</a-tag>
      </div>
    </a-card>

    <a-spin :spinning="loading">
      <a-alert v-if="errorMsg" class="error-alert" type="warning" show-icon :message="errorMsg">
        <template #action>
          <a-button size="small" @click="loadOverview">重新加载</a-button>
        </template>
      </a-alert>

      <a-row v-if="statList.length > 0" :gutter="[16, 16]">
        <a-col v-for="item in statList" :key="item.key" :xs="24" :sm="12" :xl="6">
          <a-card :bordered="false" class="stat-card">
            <a-statistic :title="item.title" :value="item.value" />
            <p class="stat-desc">{{ item.desc }}</p>
          </a-card>
        </a-col>
      </a-row>

      <a-empty v-else-if="!loading && !errorMsg" description="暂无统计数据" />
    </a-spin>

    <a-card :bordered="false" class="quick-card" title="常用入口">
      <a-space wrap>
        <a-button v-for="item in quickEntries" :key="item.path" @click="goPage(item.path)">
          {{ item.title }}
        </a-button>
      </a-space>
    </a-card>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { dashboardApi, type DashboardOverview } from '/@/api/system/dashboard-api';
import { useUserStore } from '/@/store/modules/system/user';

/** 统计卡片配置 */
interface StatItem {
  /** 对应概览数据字段 */
  key: keyof DashboardOverview;
  /** 统计标题 */
  title: string;
  /** 统计口径说明 */
  desc: string;
}

const userStore = useUserStore();
const router = useRouter();

/** 工作台概览数据 */
const overview = ref<DashboardOverview | null>(null);
/** 统计加载中 */
const loading = ref(false);
/** 统计加载失败提示 */
const errorMsg = ref('');

/** 统计卡片配置 */
const statItems: StatItem[] = [
  { key: 'totalUsers', title: '注册用户数', desc: '患者端累计注册账号数量' },
  { key: 'totalConsultSessions', title: 'AI 问诊会话', desc: '累计发起的 AI 健康问答会话数' },
  { key: 'pendingFeedbackCount', title: '待处理反馈', desc: '尚未处理完成的用户意见反馈' },
  { key: 'indexedKnowledgeCount', title: '已入库知识文档', desc: '已完成向量化入库的医学文档数' },
  { key: 'totalKnowledgeCount', title: '知识库文档总数', desc: '知识库中未删除的文档总数' },
  { key: 'onlineExpertCount', title: '在线专家', desc: '当前处于在线接诊状态的专家数' },
  { key: 'enabledHospitalCount', title: '启用医院', desc: '已启用展示的附近医院数量' },
  { key: 'enabledRuleCount', title: '启用预警规则', desc: '当前生效的健康预警规则数量' },
];

/** 快捷入口配置 */
const quickEntries = [
  { path: '/business/knowledge', title: 'RAG 医学知识库' },
  { path: '/business/warning-rule', title: '健康预警规则' },
  { path: '/business/daily-tip', title: '每日小常识' },
  { path: '/business/expert', title: '在线专家' },
  { path: '/business/hospital', title: '附近医院' },
  { path: '/business/feedback', title: '运营与反馈' },
];

/** 当前时段问候语 */
const greeting = computed(() => {
  const hour = new Date().getHours();
  if (hour < 6) {
    return '凌晨好';
  }
  if (hour < 12) {
    return '上午好';
  }
  if (hour < 18) {
    return '下午好';
  }
  return '晚上好';
});

/** 供模板直接渲染的统计卡片数据 */
const statList = computed(() => {
  const data = overview.value;
  if (!data) {
    return [];
  }
  return statItems.map((item) => ({
    key: item.key,
    title: item.title,
    desc: item.desc,
    value: data[item.key],
  }));
});

/**
 * 加载工作台概览统计
 */
async function loadOverview(): Promise<void> {
  loading.value = true;
  errorMsg.value = '';
  try {
    overview.value = await dashboardApi.getOverview();
  } catch {
    overview.value = null;
    errorMsg.value = '工作台统计加载失败，请确认后端服务已启动后重试';
  } finally {
    loading.value = false;
  }
}

/**
 * 跳转指定功能页面
 *
 * @param path 目标路由路径
 */
function goPage(path: string): void {
  void router.push(path);
}

onMounted(() => {
  void loadOverview();
});
</script>

<style scoped lang="less">
.home-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.welcome-card,
.stat-card,
.quick-card {
  border-radius: 8px;
}

.welcome-main {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.welcome-title {
  margin: 0 0 8px;
  font-size: 20px;
  font-weight: 600;
}

.welcome-desc {
  margin: 0;
  color: #8c8c8c;
}

.error-alert {
  margin-bottom: 16px;
}

.stat-card {
  height: 100%;
  border: 1px solid #f0f0f0;
}

.stat-desc {
  margin: 12px 0 0;
  color: #8c8c8c;
  font-size: 12px;
}

.quick-card {
  margin-top: 16px;
}
</style>
