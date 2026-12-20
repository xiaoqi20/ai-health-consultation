/**
 * 静态医疗路由菜单配置（不再依赖后端动态菜单树）
 */
import type { Component } from 'vue';
import {
  AlertOutlined,
  AudioOutlined,
  BankOutlined,
  BulbOutlined,
  ClusterOutlined,
  DashboardOutlined,
  DatabaseOutlined,
  IdcardOutlined,
  MessageOutlined,
  SafetyCertificateOutlined,
  SettingOutlined,
  TeamOutlined,
} from '@ant-design/icons-vue';

/** 侧边栏菜单项 */
export interface AppMenuItem {
  /** 菜单跳转路径（含子菜单时留空） */
  path?: string;
  /** 菜单标题 */
  title: string;
  /** 菜单一句话说明（用于快捷导航与搜索提示） */
  description?: string;
  /** 菜单图标组件 */
  icon: Component;
  /** 是否仅限超级管理员操作 */
  superAdminOnly?: boolean;
  /** 子菜单列表 */
  children?: AppMenuItem[];
}

/** 扁平化后的可跳转菜单项（用于面包屑、快速检索、多页签） */
export interface FlatMenuEntry {
  /** 路由路径 */
  path: string;
  /** 页面标题 */
  title: string;
  /** 所属一级分组标题（无父级时为空） */
  parentTitle?: string;
  /** 菜单说明 */
  description?: string;
  /** 图标组件 */
  icon: Component;
  /** 是否仅超级管理员可用 */
  superAdminOnly?: boolean;
}

/** 侧边栏医疗菜单 */
export const menuConfig: AppMenuItem[] = [
  {
    path: '/home',
    title: '工作台',
    description: '实时平台运营统计与系统状态总览',
    icon: DashboardOutlined,
  },
  {
    path: '/business/knowledge',
    title: 'RAG 医学知识库',
    description: '医学文档上传、审校与向量索引管理',
    icon: DatabaseOutlined,
  },
  {
    title: '医疗内容与规则',
    icon: SafetyCertificateOutlined,
    children: [
      {
        path: '/business/warning-rule',
        title: '健康预警规则',
        description: '配置血压/心率/血糖/血氧预警阈值与文案',
        icon: AlertOutlined,
      },
      {
        path: '/business/daily-tip',
        title: '每日小常识与推荐提问',
        description: '维护问一问首页用药科普与常见提问',
        icon: BulbOutlined,
      },
      {
        path: '/business/voice-hotword',
        title: '语音热词管理',
        description: '维护医疗标准术语与误识变体，同步百炼云端热词表',
        icon: AudioOutlined,
      },
    ],
  },
  {
    title: '医疗资源管理',
    icon: ClusterOutlined,
    children: [
      {
        path: '/business/expert',
        title: '在线专家',
        description: '维护专家资料、科室职称与接诊状态',
        icon: IdcardOutlined,
      },
      {
        path: '/business/hospital',
        title: '附近医院',
        description: '维护医院等级、地址经纬度与营业时间',
        icon: BankOutlined,
      },
    ],
  },
  {
    path: '/business/feedback',
    title: '运营与反馈',
    description: '审核用户反馈附图并跟进回复处理',
    icon: MessageOutlined,
  },
  {
    title: '系统管理',
    icon: SettingOutlined,
    children: [
      {
        path: '/system/admin-user',
        title: '管理员账号',
        description: '管理后台管理员角色、启用态与密码重置',
        icon: TeamOutlined,
        superAdminOnly: true,
      },
    ],
  },
];

/**
 * 提取所有叶子路由菜单列表
 *
 * @returns 扁平菜单列表
 */
export function getFlatMenuEntries(): FlatMenuEntry[] {
  const result: FlatMenuEntry[] = [];
  for (const item of menuConfig) {
    if (item.children && item.children.length > 0) {
      for (const child of item.children) {
        if (child.path) {
          result.push({
            path: child.path,
            title: child.title,
            parentTitle: item.title,
            description: child.description,
            icon: child.icon,
            superAdminOnly: child.superAdminOnly,
          });
        }
      }
    } else if (item.path) {
      result.push({
        path: item.path,
        title: item.title,
        description: item.description,
        icon: item.icon,
        superAdminOnly: item.superAdminOnly,
      });
    }
  }
  return result;
}

/**
 * 根据路由路径匹配菜单层级信息
 *
 * @param path 当前路由路径
 * @returns 匹配的扁平菜单项，未匹配返回 undefined
 */
export function findMenuEntryByPath(path: string): FlatMenuEntry | undefined {
  return getFlatMenuEntries().find((entry) => entry.path === path);
}
