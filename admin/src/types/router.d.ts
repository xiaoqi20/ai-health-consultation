import 'vue-router';

declare module 'vue-router' {
  interface RouteMeta {
    /** 浏览器标题与面包屑使用的页面名称 */
    title?: string;
  }
}
