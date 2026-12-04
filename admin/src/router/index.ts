/**
 * 路由入口与登录态守卫
 */
import { createRouter, createWebHashHistory } from 'vue-router';
import { routes } from './routes';
import { HOME_PAGE_PATH, PAGE_PATH_404, PAGE_PATH_LOGIN } from '/@/constants/common-const';
import { useUserStore } from '/@/store/modules/system/user';

const router = createRouter({
  history: createWebHashHistory(),
  routes,
  scrollBehavior: () => ({ left: 0, top: 0 }),
});

router.beforeEach((to) => {
  // 1、从 Pinia 读取本地登录态
  const userStore = useUserStore();
  const hasToken = Boolean(userStore.getToken);
  // 2、未登录时只允许访问登录页与 404 页面
  if (!hasToken && to.path !== PAGE_PATH_LOGIN && to.path !== PAGE_PATH_404) {
    return { path: PAGE_PATH_LOGIN };
  }
  // 3、已登录再访问登录页时直接回到工作台
  if (hasToken && to.path === PAGE_PATH_LOGIN) {
    return { path: HOME_PAGE_PATH };
  }
  return true;
});

router.afterEach((to) => {
  // 每次跳转后同步浏览器标签标题
  document.title = to.meta.title ? String(to.meta.title) + ' · AI 健康问诊管理后台' : 'AI 健康问诊管理后台';
});

export default router;
