/**
 * v-privilege 按钮权限指令
 *
 * 本项目采用“前端静态医疗菜单 + 后端 ROLE_ADMIN 统一鉴权”，
 * 不再使用细粒度按钮权限码，因此指令默认放行，避免增删改按钮被隐藏。
 */
import type { Directive } from 'vue';

export const privilegeDirective: Directive<HTMLElement> = {
  mounted() {
    // 默认放行：不隐藏、不删除任何节点
  },
};
