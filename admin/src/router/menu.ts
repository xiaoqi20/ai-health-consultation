/**
 * 静态医疗路由菜单配置（不再依赖后端动态菜单树）
 */
import type { Component } from 'vue';
import {
  BookOutlined,
  CommentOutlined,
  DashboardOutlined,
  MedicineBoxOutlined,
  SettingOutlined,
  TeamOutlined,
} from '@ant-design/icons-vue';

/** 侧边栏菜单项 */
export interface AppMenuItem {
  /** 菜单跳转路径（含子菜单时留空） */
  path?: string;
  /** 菜单标题 */
  title: string;
  /** 菜单图标组件 */
  icon: Component;
  /** 子菜单列表 */
  children?: AppMenuItem[];
}

/** 侧边栏医疗菜单 */
export const menuConfig: AppMenuItem[] = [
  {
    path: '/home',
    title: '工作台',
    icon: DashboardOutlined,
  },
  {
    path: '/business/knowledge',
    title: 'RAG 医学知识库',
    icon: BookOutlined,
  },
  {
    title: '医疗内容与规则',
    icon: MedicineBoxOutlined,
    children: [
      { path: '/business/warning-rule', title: '健康预警规则', icon: MedicineBoxOutlined },
      { path: '/business/daily-tip', title: '每日小常识与推荐提问', icon: MedicineBoxOutlined },
    ],
  },
  {
    title: '医疗资源管理',
    icon: TeamOutlined,
    children: [
      { path: '/business/expert', title: '在线专家', icon: TeamOutlined },
      { path: '/business/hospital', title: '附近医院', icon: TeamOutlined },
    ],
  },
  {
    path: '/business/feedback',
    title: '运营与反馈',
    icon: CommentOutlined,
  },
  {
    title: '系统管理',
    icon: SettingOutlined,
    children: [{ path: '/system/admin-user', title: '管理员账号', icon: SettingOutlined }],
  },
];
