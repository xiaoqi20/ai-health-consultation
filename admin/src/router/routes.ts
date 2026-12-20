/**
 * 管理端静态路由表
 *
 * 浏览器端路由与后端 /api/admin/** 鉴权解耦：页面访问只校验登录态，
 * 具体接口权限由后端 ROLE_ADMIN 强制校验。
 */
import type { RouteRecordRaw } from 'vue-router';
import Layout from '/@/layout/index.vue';
import { HOME_PAGE_PATH, PAGE_PATH_404, PAGE_PATH_LOGIN } from '/@/constants/common-const';

/** 路由表 */
export const routes: RouteRecordRaw[] = [
  {
    path: PAGE_PATH_LOGIN,
    name: 'Login',
    component: () => import('/@/views/system/login/index.vue'),
    meta: { title: '管理员登录' },
  },
  {
    path: '/',
    component: Layout,
    redirect: HOME_PAGE_PATH,
    children: [
      {
        path: HOME_PAGE_PATH,
        name: 'Home',
        component: () => import('/@/views/system/home/index.vue'),
        meta: { title: '工作台' },
      },
      {
        path: '/business/knowledge',
        name: 'Knowledge',
        component: () => import('/@/views/business/knowledge/index.vue'),
        meta: { title: 'RAG 医学知识库' },
      },
      {
        path: '/business/warning-rule',
        name: 'WarningRule',
        component: () => import('/@/views/business/warning-rule/index.vue'),
        meta: { title: '健康预警规则' },
      },
      {
        path: '/business/daily-tip',
        name: 'DailyTip',
        component: () => import('/@/views/business/daily-tip/index.vue'),
        meta: { title: '每日小常识与推荐提问' },
      },
      {
        path: '/business/voice-hotword',
        name: 'VoiceHotword',
        component: () => import('/@/views/business/voice-hotword/index.vue'),
        meta: { title: '语音热词管理' },
      },
      {
        path: '/business/expert',
        name: 'Expert',
        component: () => import('/@/views/business/expert/index.vue'),
        meta: { title: '在线专家' },
      },
      {
        path: '/business/hospital',
        name: 'Hospital',
        component: () => import('/@/views/business/hospital/index.vue'),
        meta: { title: '附近医院' },
      },
      {
        path: '/business/feedback',
        name: 'Feedback',
        component: () => import('/@/views/business/feedback/index.vue'),
        meta: { title: '运营与反馈' },
      },
      {
        path: '/system/admin-user',
        name: 'AdminUser',
        component: () => import('/@/views/system/admin-user/index.vue'),
        meta: { title: '管理员账号' },
      },
      {
        path: '/account',
        name: 'AccountCenter',
        component: () => import('/@/views/system/account/index.vue'),
        meta: { title: '个人中心' },
      },
      {
        path: '/account/password',
        name: 'AccountPassword',
        component: () => import('/@/views/system/account/password.vue'),
        meta: { title: '修改密码' },
      },
    ],
  },
  {
    path: PAGE_PATH_404,
    name: 'NotFound',
    component: () => import('/@/views/system/40X/404.vue'),
    meta: { title: '页面不存在' },
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: PAGE_PATH_404,
  },
];
