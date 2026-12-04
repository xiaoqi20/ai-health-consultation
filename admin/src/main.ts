/**
 * 管理端应用启动入口
 *
 * 精简版采用前端静态医疗路由菜单，不再启动时拉取动态菜单与字典数据。
 */
import { createApp, type Component } from 'vue';
import Antd from 'ant-design-vue';
import * as antIcons from '@ant-design/icons-vue';
import App from '/@/App.vue';
import router from '/@/router';
import { store } from '/@/store';
import { privilegeDirective } from '/@/directives/privilege';
import 'ant-design-vue/dist/reset.css';
import '/@/theme/index.less';

const app = createApp(App);
app.use(store);
app.use(router);
app.use(Antd);
// v-privilege 在本项目中默认放行，避免残留权限码隐藏业务按钮
app.directive('privilege', privilegeDirective);

// 全局注册 Ant Design Vue 图标，页面中可直接使用 <xxx-outlined />
Object.entries(antIcons).forEach(([name, icon]) => {
  app.component(name, icon as Component);
});

app.mount('#app');
