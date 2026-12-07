/**
 * 跨端矢量图标库：将 static/ 原型中的 SVG 图标编码为 Data URI
 * 用于 <image src="..." /> 渲染，保证 H5 与微信小程序双端 100% 像素级还原且零兼容性报错
 */

function toSvgDataUri(svg: string): string {
  return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg.trim())}`
}

/** 导航栏：左返回箭头 */
export const ICON_NAV_BACK = toSvgDataUri(
  `<svg width="22" height="22" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M15 19l-7-7 7-7" stroke="#1D2129" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
)

/** 导航栏：关闭叉号 */
export const ICON_NAV_CLOSE = toSvgDataUri(
  `<svg width="20" height="20" viewBox="0 0 20 20" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M5 5L15 15M15 5L5 15" stroke="#4E5969" stroke-width="1.8" stroke-linecap="round"/></svg>`,
)

/** 导航栏：四宫格抽屉按钮 */
export const ICON_NAV_GRID = toSvgDataUri(
  `<svg width="20" height="20" viewBox="0 0 20 20" fill="none" xmlns="http://www.w3.org/2000/svg"><rect x="2.5" y="2.5" width="6" height="6" rx="1.2" stroke="#4E5969" stroke-width="1.7"/><rect x="11.5" y="2.5" width="6" height="6" rx="1.2" stroke="#4E5969" stroke-width="1.7"/><rect x="2.5" y="11.5" width="6" height="6" rx="1.2" stroke="#4E5969" stroke-width="1.7"/><rect x="11.5" y="11.5" width="6" height="6" rx="1.2" stroke="#4E5969" stroke-width="1.7"/></svg>`,
)

/** 导航栏：个人中心人像图标 */
export const ICON_NAV_USER = toSvgDataUri(
  `<svg width="16" height="16" viewBox="0 0 16 16" fill="none" xmlns="http://www.w3.org/2000/svg"><circle cx="8" cy="5.2" r="2.7" stroke="#4E5969" stroke-width="1.5"/><path d="M2.8 13.4c.7-2.2 2.7-3.4 5.2-3.4s4.5 1.2 5.2 3.4" stroke="#4E5969" stroke-width="1.5" stroke-linecap="round"/></svg>`,
)

/** 导航栏：设置齿轮 */
export const ICON_NAV_SETTINGS = toSvgDataUri(
  `<svg width="22" height="22" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M12 15.2a3.2 3.2 0 1 0 0-6.4 3.2 3.2 0 0 0 0 6.4Z" stroke="#4E5969" stroke-width="1.8"/><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09a1.65 1.65 0 0 0-1-1.51 1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09a1.65 1.65 0 0 0 1.51-1 1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9c0 .66.39 1.26 1 1.51H21a2 2 0 1 1 0 4h-.09c-.62 0-1.19.37-1.51 1Z" stroke="#4E5969" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
)

/** 通用列表右箭头 */
export const ICON_ARROW_RIGHT_GRAY = toSvgDataUri(
  `<svg width="16" height="16" viewBox="0 0 16 16" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M6 3.5 10.5 8 6 12.5" stroke="#C9CDD4" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
)

/** 预警横幅橙色右箭头 */
export const ICON_ARROW_RIGHT_ORANGE = toSvgDataUri(
  `<svg width="14" height="14" viewBox="0 0 14 14" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M5 2.5L9.5 7L5 11.5" stroke="#C96A00" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
)

/** 登录页：手机号图标 */
export const ICON_PHONE = toSvgDataUri(
  `<svg width="16" height="16" viewBox="0 0 16 16" fill="none" xmlns="http://www.w3.org/2000/svg"><rect x="3.5" y="1.5" width="9" height="13" rx="1.6" stroke="#4E5969" stroke-width="1.35"/><circle cx="8" cy="12" r="0.8" fill="#4E5969"/><path d="M6.3 3.8H9.7" stroke="#4E5969" stroke-width="1.2" stroke-linecap="round"/></svg>`,
)

/** 登录页：锁图标 */
export const ICON_LOCK = toSvgDataUri(
  `<svg width="16" height="16" viewBox="0 0 16 16" fill="none" xmlns="http://www.w3.org/2000/svg"><rect x="2.8" y="6.8" width="10.4" height="7.4" rx="1.5" stroke="#4E5969" stroke-width="1.35"/><path d="M5.2 6.8V5a2.8 2.8 0 0 1 5.6 0v1.8" stroke="#4E5969" stroke-width="1.35" stroke-linecap="round"/><circle cx="8" cy="10.5" r="0.9" fill="#4E5969"/></svg>`,
)

/** 登录页：勾选对勾（白） */
export const ICON_CHECK_WHITE = toSvgDataUri(
  `<svg width="10" height="8" viewBox="0 0 10 8" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M1.5 4L3.8 6.3L8.5 1.7" stroke="#FFFFFF" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
)

/** 登录页：微信图标（白） */
export const ICON_WECHAT_WHITE = toSvgDataUri(
  `<svg width="26" height="22" viewBox="0 0 26 22" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M9.7 1.5C4.8 1.5 1 4.7 1 8.8c0 2.3 1.2 4.3 3.2 5.7l-.8 2.4 2.8-1.4c1.1.3 2.3.5 3.5.5.4 0 .7 0 1.1-.1-.2-.6-.3-1.2-.3-1.8 0-3.7 3.4-6.7 7.7-6.7.4 0 .8 0 1.2.1C18.6 4 14.5 1.5 9.7 1.5Zm-3 5.7a1.1 1.1 0 1 1 0-2.2 1.1 1.1 0 0 1 0 2.2Zm5.9 0a1.1 1.1 0 1 1 0-2.2 1.1 1.1 0 0 1 0 2.2Z" fill="#FFFFFF"/><path d="M18.2 8.7c-3.8 0-6.9 2.6-6.9 5.8 0 3.2 3.1 5.8 6.9 5.8.9 0 1.8-.2 2.6-.4l2.2 1.1-.6-1.9c1.6-1.1 2.7-2.7 2.7-4.6 0-3.2-3.1-5.8-6.9-5.8Zm-2.3 4.8a.9.9 0 1 1 0-1.8.9.9 0 0 1 0 1.8Zm4.6 0a.9.9 0 1 1 0-1.8.9.9 0 0 1 0 1.8Z" fill="#FFFFFF"/></svg>`,
)

/** 登录页：Apple 图标（白） */
export const ICON_APPLE_WHITE = toSvgDataUri(
  `<svg width="20" height="24" viewBox="0 0 20 24" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M16.2 12.6c0-2.6 2.1-3.9 2.2-4-1.2-1.8-3.1-2-3.7-2-1.6-.2-3.1.9-3.9.9-.8 0-2-.9-3.3-.9-1.7 0-3.3 1-4.2 2.5-1.8 3.1-.5 7.7 1.3 10.2.9 1.2 1.9 2.6 3.3 2.5 1.3-.1 1.8-.9 3.4-.9 1.6 0 2 .9 3.4.8 1.4 0 2.3-1.2 3.2-2.5 1-1.5 1.4-2.9 1.4-3-.1-.1-3.1-1.2-3.1-3.6ZM13.6 4.9c.7-.9 1.2-2.1 1.1-3.3-1 .1-2.3.7-3 1.6-.6.7-1.2 2-1 3.2 1.2.1 2.2-.6 2.9-1.5Z" fill="#FFFFFF"/></svg>`,
)

/** 个人中心：小闪电图标（白） */
export const ICON_BOLT_WHITE_SM = toSvgDataUri(
  `<svg width="13" height="14" viewBox="0 0 14 16" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M8.2 1.2 2.4 9h4.4l-1 5.8L11.6 7H7.2l1-5.8Z" stroke="#FFFFFF" stroke-width="1.5" stroke-linejoin="round"/></svg>`,
)

/** 个人中心：订阅卡闪电图标（白） */
export const ICON_BOLT_WHITE_LG = toSvgDataUri(
  `<svg width="24" height="26" viewBox="0 0 24 26" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M13.5 1.8 4 14.5h7.2L9.8 24.2 20 11.5h-7.2l.7-9.7Z" stroke="#FFFFFF" stroke-width="2.1" stroke-linejoin="round"/></svg>`,
)

/** 问一问：黄色小灯泡 */
export const ICON_BULB_YELLOW = toSvgDataUri(
  `<svg width="18" height="18" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M12 2.5C8.4 2.5 5.5 5.3 5.5 8.8c0 2.3 1.2 4.3 3 5.4.5.3.8.8.9 1.4l.1.9h5l.1-.9c.1-.6.4-1.1.9-1.4 1.8-1.1 3-3.1 3-5.4 0-3.5-2.9-6.3-6.5-6.3Z" fill="#FFD147" stroke="#E89E00" stroke-width="1.2"/><path d="M9.6 18.2h4.8M10.2 20.5h3.6" stroke="#86909C" stroke-width="1.6" stroke-linecap="round"/><path d="M10.5 14v-3.2c0-.5.4-.9 1-.9h1c.6 0 1 .4 1 .9V14" stroke="#FFF8DB" stroke-width="1.2" stroke-linecap="round"/></svg>`,
)

/** 问一问：底部麦克风 */
export const ICON_MIC = toSvgDataUri(
  `<svg width="20" height="20" viewBox="0 0 20 20" fill="none" xmlns="http://www.w3.org/2000/svg"><rect x="7" y="2.5" width="6" height="9.5" rx="3" stroke="#4E5969" stroke-width="1.6"/><path d="M4.5 9.5a5.5 5.5 0 0 0 11 0" stroke="#4E5969" stroke-width="1.6" stroke-linecap="round"/><path d="M10 15v2.5M7.2 17.5h5.6" stroke="#4E5969" stroke-width="1.6" stroke-linecap="round"/></svg>`,
)

/** 问一问：底部圆圈加号 */
export const ICON_PLUS_CIRCLE = toSvgDataUri(
  `<svg width="22" height="22" viewBox="0 0 22 22" fill="none" xmlns="http://www.w3.org/2000/svg"><circle cx="11" cy="11" r="8.5" stroke="#4E5969" stroke-width="1.6"/><path d="M11 7.3v7.4M7.3 11h7.4" stroke="#4E5969" stroke-width="1.6" stroke-linecap="round"/></svg>`,
)

/** 问一问：底部圆圈加号（蓝色） */
export const ICON_PLUS_BLUE = toSvgDataUri(
  `<svg width="14" height="14" viewBox="0 0 14 14" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M7 2v10M2 7h10" stroke="#165DFF" stroke-width="1.8" stroke-linecap="round"/></svg>`,
)

/** 问一问：蓝色发送箭头 */
export const ICON_SEND_WHITE = toSvgDataUri(
  `<svg width="16" height="16" viewBox="0 0 16 16" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M8 13V3.2M8 3.2L4 7.2M8 3.2L12 7.2" stroke="#FFFFFF" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
)

/** 过敏史胶囊：橙色叉号图标 */
export const ICON_CLOSE_ORANGE = toSvgDataUri(
  `<svg width="14" height="14" viewBox="0 0 16 16" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M4 4L12 12M12 4L4 12" stroke="#FF7D00" stroke-width="1.6" stroke-linecap="round"/></svg>`,
)

/** 资料库：顶部蓝色加号 */
export const ICON_PLUS_PRIMARY = toSvgDataUri(
  `<svg width="22" height="22" viewBox="0 0 22 22" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M11 4v14M4 11h14" stroke="#165DFF" stroke-width="1.8" stroke-linecap="round"/></svg>`,
)

/** 资料库：搜索放大镜 */
export const ICON_SEARCH_GRAY = toSvgDataUri(
  `<svg width="15" height="15" viewBox="0 0 16 16" fill="none" xmlns="http://www.w3.org/2000/svg"><circle cx="7" cy="7" r="4.8" stroke="#86909C" stroke-width="1.4"/><path d="M10.8 10.8L13.8 13.8" stroke="#86909C" stroke-width="1.4" stroke-linecap="round"/></svg>`,
)

/** 资料库：筛选下拉小三角 */
export const ICON_FILTER_TRIANGLE = toSvgDataUri(
  `<svg width="10" height="6" viewBox="0 0 10 6" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M1 1l4 4 4-4H1Z" fill="#4E5969"/></svg>`,
)

/** 资料库：筛选下拉小三角（激活蓝色） */
export const ICON_FILTER_TRIANGLE_ACTIVE = toSvgDataUri(
  `<svg width="10" height="6" viewBox="0 0 10 6" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M1 1l4 4 4-4H1Z" fill="#165DFF"/></svg>`,
)

/** 资料库：卡片更多三点图标 */
export const ICON_MORE_DOTS = toSvgDataUri(
  `<svg width="18" height="18" viewBox="0 0 18 18" fill="none" xmlns="http://www.w3.org/2000/svg"><circle cx="4" cy="9" r="1.4" fill="#4E5969"/><circle cx="9" cy="9" r="1.4" fill="#4E5969"/><circle cx="14" cy="9" r="1.4" fill="#4E5969"/></svg>`,
)

/** 资料库：文档附件图标 */
export const ICON_DOC_FILE = toSvgDataUri(
  `<svg width="16" height="16" viewBox="0 0 16 16" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M4 2.5h5.2L12.5 5.8V13a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V3.5a1 1 0 0 1 1-1Z" stroke="#4E5969" stroke-width="1.3" stroke-linejoin="round"/><path d="M9 2.5V6h3.5" stroke="#4E5969" stroke-width="1.3" stroke-linejoin="round"/></svg>`,
)

/** 上传抽屉：相册照片图标 */
export const ICON_UPLOAD_ALBUM = toSvgDataUri(
  `<svg width="26" height="24" viewBox="0 0 26 24" fill="none" xmlns="http://www.w3.org/2000/svg"><rect x="2" y="2.5" width="22" height="19" rx="2.5" stroke="#3E4A59" stroke-width="1.8"/><circle cx="8.5" cy="8.5" r="2" fill="#3E4A59"/><path d="M4.5 18.5l5.2-5.4 3.5 3.6 3.8-4.1 4.5 5.9" stroke="#3E4A59" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
)

/** 上传抽屉：拍照相机图标 */
export const ICON_UPLOAD_CAMERA = toSvgDataUri(
  `<svg width="26" height="24" viewBox="0 0 26 24" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M4.5 6.5h3.2l1.6-2.5h7.4l1.6 2.5h3.2A2.5 2.5 0 0 1 24 9v10a2.5 2.5 0 0 1-2.5 2.5h-17A2.5 2.5 0 0 1 2 19V9a2.5 2.5 0 0 1 2.5-2.5Z" stroke="#3E4A59" stroke-width="1.8" stroke-linejoin="round"/><circle cx="13" cy="13.5" r="3.8" stroke="#3E4A59" stroke-width="1.8"/></svg>`,
)

/** 上传抽屉：文件夹图标 */
export const ICON_UPLOAD_FOLDER = toSvgDataUri(
  `<svg width="26" height="24" viewBox="0 0 26 24" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M3 6a2.5 2.5 0 0 1 2.5-2.5h4.8l2.2 2.5h8A2.5 2.5 0 0 1 23 8.5v10A2.5 2.5 0 0 1 20.5 21h-15A2.5 2.5 0 0 1 3 18.5V6Z" stroke="#3E4A59" stroke-width="1.8" stroke-linejoin="round"/></svg>`,
)

/** 新增资料：大号灰色加号 */
export const ICON_UPLOAD_PLUS_GRAY = toSvgDataUri(
  `<svg width="28" height="28" viewBox="0 0 28 28" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M14 4v20M4 14h20" stroke="#86909C" stroke-width="1.6" stroke-linecap="round"/></svg>`,
)

/** 问一问：展开菜单后的深色叉号 */
export const ICON_CLOSE_DARK = toSvgDataUri(
  `<svg width="14" height="14" viewBox="0 0 14 14" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M3 3l8 8M11 3l-8 8" stroke="#1D2129" stroke-width="1.8" stroke-linecap="round"/></svg>`,
)

/** 问一问上传菜单：照片 */
export const ICON_MENU_PHOTO = toSvgDataUri(
  `<svg width="18" height="18" viewBox="0 0 20 20" fill="none" xmlns="http://www.w3.org/2000/svg"><rect x="2.5" y="3.5" width="15" height="13" rx="2" stroke="#4E5969" stroke-width="1.5"/><circle cx="7" cy="8" r="1.4" fill="#4E5969"/><path d="M3.5 14l4-4 3 2.5 2.5-2 3.5 3.5" stroke="#4E5969" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
)

/** 问一问上传菜单：拍照 */
export const ICON_MENU_CAMERA = toSvgDataUri(
  `<svg width="18" height="18" viewBox="0 0 20 20" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M3.5 7A1.5 1.5 0 0 1 5 5.5h2l1.2-1.5h3.6L13 5.5h2A1.5 1.5 0 0 1 16.5 7v7.5A1.5 1.5 0 0 1 15 16H5a1.5 1.5 0 0 1-1.5-1.5V7Z" stroke="#4E5969" stroke-width="1.5"/><circle cx="10" cy="10.8" r="2.6" stroke="#4E5969" stroke-width="1.5"/></svg>`,
)

/** 问一问上传菜单：本机文件 */
export const ICON_MENU_FILE = toSvgDataUri(
  `<svg width="18" height="18" viewBox="0 0 20 20" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M3 5.5A1.5 1.5 0 0 1 4.5 4h3.4l1.5 1.8h6.1A1.5 1.5 0 0 1 17 7.3v7.2a1.5 1.5 0 0 1-1.5 1.5h-11A1.5 1.5 0 0 1 3 14.5V5.5Z" stroke="#4E5969" stroke-width="1.5"/></svg>`,
)

/** 问一问上传菜单：资料库 */
export const ICON_MENU_LIBRARY = toSvgDataUri(
  `<svg width="18" height="18" viewBox="0 0 20 20" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M4 4.5v11M8 5.5h8M8 10h8M8 14.5h5.5" stroke="#4E5969" stroke-width="1.6" stroke-linecap="round"/></svg>`,
)

/** 问一问参考卡片：记录板图标 */
export const ICON_CLIPBOARD_REF = toSvgDataUri(
  `<svg width="16" height="16" viewBox="0 0 16 16" fill="none" xmlns="http://www.w3.org/2000/svg"><rect x="3" y="2.5" width="10" height="11.5" rx="1.5" fill="#86909C"/><rect x="5.5" y="1.5" width="5" height="2" rx="0.8" fill="#4E5969"/><path d="M5.5 8.2l1.8 1.8L10.8 6.5" stroke="#FFFFFF" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
)

/** 问一问建议措施：橙色灯泡 */
export const ICON_ADVICE_BULB_ORANGE = toSvgDataUri(
  `<svg width="16" height="16" viewBox="0 0 20 20" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M10 2a5.5 5.5 0 0 0-3.2 10c.5.4.8 1 .9 1.6h4.6c.1-.6.4-1.2.9-1.6A5.5 5.5 0 0 0 10 2Z" fill="#D25F00"/><path d="M8.2 15.5h3.6M8.8 17.6h2.4" stroke="#D25F00" stroke-width="1.5" stroke-linecap="round"/></svg>`,
)

/** 问一问建议措施：橙色对勾 */
export const ICON_ADVICE_CHECK_ORANGE = toSvgDataUri(
  `<svg width="13" height="13" viewBox="0 0 14 14" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M2.5 7.5l3 3 6-6.5" stroke="#C96A00" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
)

/** 问一问服务入口：附近医院白色图标 */
export const ICON_HOSPITAL_WHITE = toSvgDataUri(
  `<svg width="18" height="18" viewBox="0 0 20 20" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M4 17V5.5A1.5 1.5 0 0 1 5.5 4h9A1.5 1.5 0 0 1 16 5.5V17" fill="#FFFFFF"/><path d="M8 17v-3.5h4V17" fill="#165DFF"/><path d="M10 6.5v4M8 8.5h4" stroke="#165DFF" stroke-width="1.6" stroke-linecap="round"/></svg>`,
)

/** 问一问服务入口：专家咨询白色图标 */
export const ICON_EXPERT_WHITE = toSvgDataUri(
  `<svg width="18" height="18" viewBox="0 0 20 20" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M4.5 11.5V10a5.5 5.5 0 0 1 11 0v1.5" stroke="#FFFFFF" stroke-width="1.8" stroke-linecap="round"/><rect x="3.5" y="10.5" width="3" height="4.5" rx="1.2" fill="#FFFFFF"/><rect x="13.5" y="10.5" width="3" height="4.5" rx="1.2" fill="#FFFFFF"/></svg>`,
)

/** 通用垃圾桶删除图标 */
export const ICON_TRASH_GRAY = toSvgDataUri(
  `<svg width="16" height="16" viewBox="0 0 18 18" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M3.5 5h11M7 5V3.5h4V5M5 5l.8 10h6.4L13 5" stroke="#4E5969" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round"/><path d="M7.8 8v4M10.2 8v4" stroke="#4E5969" stroke-width="1.4" stroke-linecap="round"/></svg>`,
)

/** 问一问：新建对话图标 */
export const ICON_NEW_CHAT = toSvgDataUri(
  `<svg width="18" height="18" viewBox="0 0 20 20" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M10 3.5H5.5A2 2 0 0 0 3.5 5.5v9a2 2 0 0 0 2 2h9a2 2 0 0 0 2-2V10" stroke="#165DFF" stroke-width="1.6" stroke-linecap="round"/><path d="M13.5 2.8a1.6 1.6 0 0 1 2.3 2.3l-5.5 5.5-2.8.5.5-2.8 5.5-5.5Z" stroke="#165DFF" stroke-width="1.5" stroke-linejoin="round"/></svg>`,
)

/** 健康预警：查看报告蓝色右箭头 */
export const ICON_ARROW_RIGHT_BLUE = toSvgDataUri(
  `<svg width="16" height="16" viewBox="0 0 16 16" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M6 3.5L10.5 8 6 12.5" stroke="#165DFF" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
)

/** 预警详情：趋势图绿色柱状图标 */
export const ICON_TREND_GREEN = toSvgDataUri(
  `<svg width="18" height="18" viewBox="0 0 20 20" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M3 3.5v13h14" stroke="#00A83C" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/><path d="M6.5 13.5v-4M10 13.5v-7M13.5 13.5v-5.5" stroke="#00A83C" stroke-width="1.8" stroke-linecap="round"/></svg>`,
)

/** 预警详情：蓝色关注感叹圆标 */
export const ICON_INSIGHT_ALERT_WHITE = toSvgDataUri(
  `<svg width="20" height="20" viewBox="0 0 20 20" fill="none" xmlns="http://www.w3.org/2000/svg"><rect x="8.8" y="4" width="2.4" height="8" rx="1.2" fill="#FFFFFF"/><circle cx="10" cy="14.8" r="1.4" fill="#FFFFFF"/></svg>`,
)

/** 预警详情：绿色健康建议图标 */
export const ICON_INSIGHT_ADVICE_WHITE = toSvgDataUri(
  `<svg width="20" height="20" viewBox="0 0 20 20" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M6.5 11.5l5-5a2.8 2.8 0 0 1 4 4l-5 5a2.8 2.8 0 0 1-4-4Z" stroke="#FFFFFF" stroke-width="1.8"/><path d="M8.5 9.5l3 3" stroke="#FFFFFF" stroke-width="1.6" stroke-linecap="round"/></svg>`,
)

/** 实时数据：刷新图标 */
export const ICON_REFRESH_GRAY = toSvgDataUri(
  `<svg width="17" height="17" viewBox="0 0 20 20" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M16.5 9.5a6.5 6.5 0 0 0-11-4.7M3.5 10.5a6.5 6.5 0 0 0 11 4.7" stroke="#4E5969" stroke-width="1.6" stroke-linecap="round"/><path d="M16.5 5v4.5H12M3.5 15v-4.5H8" stroke="#4E5969" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
)

/** 实时数据：红心心率图标 */
export const ICON_HEART_PULSE = toSvgDataUri(
  `<svg width="16" height="16" viewBox="0 0 20 20" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M10 17s-6.5-4.1-6.5-8.5A3.6 3.6 0 0 1 10 6.2a3.6 3.6 0 0 1 6.5 2.3C16.5 12.9 10 17 10 17Z" fill="#FFFFFF"/><path d="M5.5 10h2.2l1-2 1.8 4 1-2h2.5" stroke="#F53F3F" stroke-width="1.2" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
)

/** 历史记录：时钟图标 */
export const ICON_CLOCK_GRAY = toSvgDataUri(
  `<svg width="15" height="15" viewBox="0 0 16 16" fill="none" xmlns="http://www.w3.org/2000/svg"><circle cx="8" cy="8" r="6.2" stroke="#86909C" stroke-width="1.3"/><path d="M8 4.8v3.4l2.2 1.3" stroke="#86909C" stroke-width="1.3" stroke-linecap="round"/></svg>`,
)

/** 我的用药：右上角竖三点菜单图标 */
export const ICON_MORE_VERTICAL = toSvgDataUri(
  `<svg width="20" height="20" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg"><circle cx="12" cy="5.5" r="1.7" fill="#4E5969"/><circle cx="12" cy="12" r="1.7" fill="#4E5969"/><circle cx="12" cy="18.5" r="1.7" fill="#4E5969"/></svg>`,
)

/** 我的用药：菜单编辑笔图标 */
export const ICON_EDIT_GRAY = toSvgDataUri(
  `<svg width="17" height="17" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M12 20h9" stroke="#4E5969" stroke-width="1.8" stroke-linecap="round"/><path d="M16.5 3.5a2.121 2.121 0 1 1 3 3L7 19l-4 1 1-4L16.5 3.5z" stroke="#4E5969" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
)

/** 我的用药：提醒铃铛图标 */
export const ICON_BELL_GRAY = toSvgDataUri(
  `<svg width="17" height="17" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9" stroke="#4E5969" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"/><path d="M13.73 21a2 2 0 0 1-3.46 0" stroke="#4E5969" stroke-width="1.8" stroke-linecap="round"/></svg>`,
)

/** 我的用药：悬浮新增白色加号 */
export const ICON_PLUS_WHITE = toSvgDataUri(
  `<svg width="26" height="26" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M12 4v16M4 12h16" stroke="#FFFFFF" stroke-width="2" stroke-linecap="round"/></svg>`,
)

/** 抽屉今日用药：蓝色胶囊图标 */
export const ICON_PILL_BLUE = toSvgDataUri(
  `<svg width="16" height="16" viewBox="0 0 20 20" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M6.8 13.2 13.2 6.8a3.2 3.2 0 1 1 4.5 4.5l-6.4 6.4a3.2 3.2 0 0 1-4.5-4.5Z" stroke="#165DFF" stroke-width="1.6" transform="translate(-2 -2)"/><path d="M8.5 8.5l3 3" stroke="#165DFF" stroke-width="1.6" stroke-linecap="round"/></svg>`,
)

/** 智能设备：智能手表图标 */
export const ICON_DEVICE_WATCH = toSvgDataUri(
  `<svg width="24" height="24" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg"><rect x="7" y="5" width="10" height="14" rx="2.5" stroke="#4E5969" stroke-width="1.7"/><path d="M9 5V2.8A.8.8 0 0 1 9.8 2h4.4a.8.8 0 0 1 .8.8V5M9 19v2.2a.8.8 0 0 0 .8.8h4.4a.8.8 0 0 0 .8-.8V19" stroke="#4E5969" stroke-width="1.7" stroke-linecap="round"/><path d="M12 9.5v2.8l1.8 1.2" stroke="#165DFF" stroke-width="1.7" stroke-linecap="round"/></svg>`,
)

/** 智能设备：体重秤图标 */
export const ICON_DEVICE_SCALE = toSvgDataUri(
  `<svg width="24" height="24" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg"><rect x="4" y="4" width="16" height="16" rx="3" stroke="#4E5969" stroke-width="1.7"/><rect x="8" y="6.8" width="8" height="3.6" rx="1.2" stroke="#165DFF" stroke-width="1.5"/><path d="M12 10.4 13.3 8" stroke="#165DFF" stroke-width="1.4" stroke-linecap="round"/></svg>`,
)

/** 智能设备：血压计图标 */
export const ICON_DEVICE_BP = toSvgDataUri(
  `<svg width="24" height="24" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg"><rect x="4" y="6" width="9" height="12" rx="2" stroke="#4E5969" stroke-width="1.7"/><rect x="6.2" y="8.4" width="4.6" height="3.6" rx="0.8" stroke="#165DFF" stroke-width="1.4"/><path d="M13 13.5h2.2a2.8 2.8 0 0 0 2.8-2.8V8.5M16 5.5h4v5a2 2 0 0 1-4 0v-5Z" stroke="#4E5969" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
)

/** 智能设备：血糖仪图标 */
export const ICON_DEVICE_GLUCOSE = toSvgDataUri(
  `<svg width="24" height="24" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M12 3.5c2.8 3.6 5.5 6.8 5.5 10a5.5 5.5 0 1 1-11 0c0-3.2 2.7-6.4 5.5-10Z" stroke="#4E5969" stroke-width="1.7" stroke-linejoin="round"/><path d="M9.8 14.2a2.6 2.6 0 0 0 2.6 2.3" stroke="#165DFF" stroke-width="1.6" stroke-linecap="round"/></svg>`,
)

/** 智能设备：指夹式血氧仪图标 */
export const ICON_DEVICE_OXIMETER = toSvgDataUri(
  `<svg width="24" height="24" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg"><rect x="5" y="6" width="14" height="12" rx="3" stroke="#4E5969" stroke-width="1.7"/><path d="M7.5 12h2.2l1.1-2.4 1.8 4.8 1.2-2.4h2.7" stroke="#165DFF" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
)

/** 在线专家与医院：蓝色对勾图标 */
export const ICON_CHECK_BLUE = toSvgDataUri(
  `<svg width="18" height="18" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M5 12.5l4.5 4.5L19 7.5" stroke="#165DFF" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
)

/** 在线专家：金黄色五角星评分图标（#F7BA1E） */
export const ICON_STAR_GOLD = toSvgDataUri(
  `<svg width="15" height="15" viewBox="0 0 24 24" fill="#F7BA1E" xmlns="http://www.w3.org/2000/svg"><path d="M12 2.5l2.93 5.94 6.56.95-4.74 4.62 1.12 6.53L12 17.45l-5.87 3.09 1.12-6.53L2.51 9.39l6.56-.95L12 2.5z"/></svg>`,
)

/** 在线专家：蓝色实心电话语音咨询图标 */
export const ICON_PHONE_BLUE = toSvgDataUri(
  `<svg width="20" height="20" viewBox="0 0 24 24" fill="#165DFF" xmlns="http://www.w3.org/2000/svg"><path d="M6.62 10.79a15.05 15.05 0 0 0 6.59 6.59l2.2-2.2a1 1 0 0 1 1.02-.24c1.12.37 2.33.57 3.57.57a1 1 0 0 1 1 1V20a1 1 0 0 1-1 1C10.61 21 3 13.39 3 4a1 1 0 0 1 1-1h3.5a1 1 0 0 1 1 1c0 1.24.2 2.45.57 3.57a1 1 0 0 1-.25 1.02l-2.2 2.2z"/></svg>`,
)

/** 在线专家：蓝色实心视频咨询图标 */
export const ICON_VIDEO_BLUE = toSvgDataUri(
  `<svg width="22" height="22" viewBox="0 0 24 24" fill="#165DFF" xmlns="http://www.w3.org/2000/svg"><path d="M17 10.5V7a2 2 0 0 0-2-2H5a2 2 0 0 0-2 2v10a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-3.5l4 4v-11l-4 4z"/></svg>`,
)

/** 在线专家咨询：顶栏蓝色圆形菱形闪电积分徽章图标 */
export const ICON_POINTS_CIRCLE_BLUE = toSvgDataUri(
  `<svg width="24" height="24" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg"><circle cx="12" cy="12" r="12" fill="#165DFF"/><rect x="6" y="6" width="12" height="12" rx="2.6" transform="rotate(45 12 12)" stroke="#FFFFFF" stroke-width="1.5"/><path d="M12.6 8.1L9.4 12.5h2.5l-.5 3.4 3.2-4.4h-2.5l.5-3.4z" stroke="#FFFFFF" stroke-width="1.3" stroke-linejoin="round"/></svg>`,
)

/** 附近医院：灰色定位钉图标 */
export const ICON_PIN_GRAY = toSvgDataUri(
  `<svg width="16" height="16" viewBox="0 0 24 24" fill="#4E5969" xmlns="http://www.w3.org/2000/svg"><path d="M12 2C8.13 2 5 5.13 5 9c0 5.25 7 13 7 13s7-7.75 7-13c0-3.87-3.13-7-7-7zm0 9.5a2.5 2.5 0 1 1 0-5 2.5 2.5 0 0 1 0 5z"/></svg>`,
)

/** 附近医院：白底蓝十字去挂号图标 */
export const ICON_CROSS_BADGE_WHITE = toSvgDataUri(
  `<svg width="17" height="17" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg"><rect x="3" y="3" width="18" height="18" rx="3.5" fill="#FFFFFF"/><path d="M12 7.5v9M7.5 12h9" stroke="#165DFF" stroke-width="2.4" stroke-linecap="round"/></svg>`,
)

/** 附近医院：白色导航纸飞机图标 */
export const ICON_NAV_PLANE_WHITE = toSvgDataUri(
  `<svg width="17" height="17" viewBox="0 0 24 24" fill="#FFFFFF" xmlns="http://www.w3.org/2000/svg"><path d="M21.5 3.5L3 10.6c-.9.35-.86 1.63.06 1.92l7.15 2.27 2.27 7.15c.29.92 1.57.96 1.92.06L21.5 3.5z"/></svg>`,
)

/** 订阅页：权益列表深色对勾图标 */
export const ICON_CHECK_DARK = toSvgDataUri(
  `<svg width="16" height="16" viewBox="0 0 16 16" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M3 8.2 6.5 11.5 13 4.8" stroke="#4E5969" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
)

/** 订阅页：支付宝白色标识图标 */
export const ICON_ALIPAY_WHITE = toSvgDataUri(
  `<svg width="16" height="16" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M5 7h14M12 4.5V10M7.2 10h9.6c-.9 4.1-3.3 7.1-7.4 8.7-2.2.8-4.1.1-4.6-1.3-.5-1.5.5-3.2 2.6-3.7 2.8-.6 6.6.8 11.6 3.5" stroke="#FFFFFF" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
)

/** 订阅页：银行卡蓝色图标 */
export const ICON_BANK_BLUE = toSvgDataUri(
  `<svg width="16" height="16" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg"><rect x="3" y="5.5" width="18" height="13" rx="2.5" stroke="#165DFF" stroke-width="1.9"/><path d="M3 10h18M7 14.5h4" stroke="#165DFF" stroke-width="1.9" stroke-linecap="round"/></svg>`,
)

/** 订阅页：商品订单蓝底白十字徽标 */
export const ICON_MEDICAL_BADGE_BLUE = toSvgDataUri(
  `<svg width="24" height="24" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg"><rect x="2" y="2" width="20" height="20" rx="5" fill="#165DFF"/><path d="M12 7v10M7 12h10" stroke="#FFFFFF" stroke-width="2.4" stroke-linecap="round"/></svg>`,
)

/** 订阅页：右上角半透明大闪电装饰水印（对齐 static/pages/mine.html） */
export const ICON_BOLT_WATERMARK = toSvgDataUri(
  `<svg width="136" height="148" viewBox="0 0 136 148" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M84 8 22 86h46l-10 54 62-78H74L84 8Z" stroke="rgba(255,255,255,0.88)" stroke-width="13" stroke-linejoin="round"/></svg>`,
)

/** 反馈页：缩略图右上角白色删除叉号图标 */
export const ICON_CLOSE_WHITE_SM = toSvgDataUri(
  `<svg width="10" height="10" viewBox="0 0 12 12" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M2.5 2.5 9.5 9.5M9.5 2.5l-7 7" stroke="#FFFFFF" stroke-width="1.6" stroke-linecap="round"/></svg>`,
)

/** 我的积分：品牌蓝线性闪电图标 */
export const ICON_BOLT_BLUE_SM = toSvgDataUri(
  `<svg width="14" height="14" viewBox="0 0 16 16" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M9 1.6 3.5 8.8h4.2l-.9 5.6 5.7-7.2H8.3L9 1.6Z" stroke="#165DFF" stroke-width="1.5" stroke-linejoin="round"/></svg>`,
)

/** 我的积分：柔和灰信息圆圈图标 */
export const ICON_INFO_GRAY_SM = toSvgDataUri(
  `<svg width="14" height="14" viewBox="0 0 16 16" fill="none" xmlns="http://www.w3.org/2000/svg"><circle cx="8" cy="8" r="6.2" stroke="#94A3B8" stroke-width="1.4"/><path d="M8 7.3v3.5" stroke="#94A3B8" stroke-width="1.4" stroke-linecap="round"/><circle cx="8" cy="5.1" r="0.8" fill="#94A3B8"/></svg>`,
)

/** 我的积分：积分获取沉稳翡翠绿加号图标 */
export const ICON_LEDGER_IN_GREEN = toSvgDataUri(
  `<svg width="14" height="14" viewBox="0 0 16 16" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M8 3.5v9M3.5 8h9" stroke="#0D9458" stroke-width="1.7" stroke-linecap="round"/></svg>`,
)

/** 我的积分：积分消耗红色减号图标 */
export const ICON_LEDGER_OUT_RED = toSvgDataUri(
  `<svg width="14" height="14" viewBox="0 0 16 16" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M3.5 8h9" stroke="#E53935" stroke-width="1.7" stroke-linecap="round"/></svg>`,
)

/** 实时体征：白色血压计/脉搏波图标 */
export const ICON_METRIC_BP_WHITE = toSvgDataUri(
  `<svg width="18" height="18" viewBox="0 0 20 20" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M2.5 10.5h3.2l1.8-4.8 3 8.6 2-5.3 1.4 1.5h3.6" stroke="#FFFFFF" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
)

/** 实时体征：白色血糖水滴图标 */
export const ICON_METRIC_BG_WHITE = toSvgDataUri(
  `<svg width="18" height="18" viewBox="0 0 20 20" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M10 2.8S5 8.2 5 11.9a5 5 0 0 0 10 0C15 8.2 10 2.8 10 2.8Z" fill="#FFFFFF"/><path d="M8.1 12.2a2.2 2.2 0 0 0 2.1 2" stroke="#FF9A2E" stroke-width="1.3" stroke-linecap="round"/></svg>`,
)

/** 实时体征：白色血氧气泡图标 */
export const ICON_METRIC_SPO2_WHITE = toSvgDataUri(
  `<svg width="18" height="18" viewBox="0 0 20 20" fill="none" xmlns="http://www.w3.org/2000/svg"><circle cx="8.2" cy="11.2" r="4.2" stroke="#FFFFFF" stroke-width="1.8"/><circle cx="14.2" cy="6.2" r="2.2" fill="#FFFFFF"/></svg>`,
)

/** 密码输入框：显示明文眼睛图标 */
export const ICON_EYE_ON = toSvgDataUri(
  `<svg width="18" height="18" viewBox="0 0 18 18" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M1.7 9C2.5 7.3 5.2 4.2 9 4.2s6.5 3.1 7.3 4.8c-.8 1.7-3.5 4.8-7.3 4.8S2.5 10.7 1.7 9Z" stroke="#86909C" stroke-width="1.4" stroke-linejoin="round"/><circle cx="9" cy="9" r="2.3" stroke="#86909C" stroke-width="1.4"/></svg>`,
)

/** 密码输入框：隐藏密文眼睛图标 */
export const ICON_EYE_OFF = toSvgDataUri(
  `<svg width="18" height="18" viewBox="0 0 18 18" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M2.2 2.2L15.8 15.8" stroke="#86909C" stroke-width="1.4" stroke-linecap="round"/><path d="M7.5 4.4A7.6 7.6 0 0 1 9 4.2c3.8 0 6.5 3.1 7.3 4.8-.4.8-1.2 1.9-2.3 2.8M4.5 5.8C3.2 6.8 2.2 8 1.7 9c.8 1.7 3.5 4.8 7.3 4.8 1.1 0 2.1-.3 3-.7" stroke="#86909C" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round"/><path d="M7.4 7.4a2.3 2.3 0 0 0 3.2 3.2" stroke="#86909C" stroke-width="1.4" stroke-linecap="round"/></svg>`,
)
