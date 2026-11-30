/**
 * 公共运行时工具库
 * 提供状态参数解析、父级预览壳同步、统一状态栏/Home条渲染、页面跳转与轻提示能力
 */
(function (global) {
  'use strict';

  /**
   * 标准化 2 位状态编号（例如 3 -> '03'）
   * @param {string|number} state
   * @returns {string}
   */
  function normalizeState(state) {
    if (state === null || state === undefined) return '';
    const str = String(state).trim();
    return /^\d$/.test(str) ? '0' + str : str;
  }

  /**
   * 读取当前 URL 中的 ?state= 参数
   * @param {string} defaultState 默认状态编号
   * @returns {string}
   */
  function getState(defaultState) {
    const params = new URLSearchParams(global.location.search);
    const val = params.get('state');
    return val ? normalizeState(val) : normalizeState(defaultState || '');
  }

  /**
   * 同步状态码到地址栏以及外层 index.html 预览壳
   * @param {string} stateCode 两位状态编号，如 '11'
   */
  function notifyParentState(stateCode) {
    const code = normalizeState(stateCode);
    if (!code) return;

    // 同步更新当前 URL ?state= 参数而不刷新页面
    try {
      const url = new URL(global.location.href);
      if (url.searchParams.get('state') !== code) {
        url.searchParams.set('state', code);
        global.history.replaceState(null, '', url.toString());
      }
    } catch (e) {
      // 忽略 file:// 等特殊协议的异常
    }

    // 通知父窗口预览壳切换对应原图对照和目录高亮
    try {
      if (global.parent && global.parent !== global) {
        global.parent.postMessage({ type: 'prototype-state', state: code }, '*');
      }
    } catch (e) {
      // 忽略跨域限制
    }
  }

  /**
   * 跳转到同级 pages/ 目录下的目标页面
   * @param {string} pageFile 目标页面文件名，如 'mine.html'
   * @param {string} [stateCode] 目标状态码，如 '19'
   */
  function goPage(pageFile, stateCode) {
    const code = normalizeState(stateCode);
    const target = code ? `${pageFile}?state=${encodeURIComponent(code)}` : pageFile;
    global.location.href = target;
  }

  /**
   * 渲染 1:1 iOS 顶部状态栏（12:00 + 信号/WiFi/电池）
   * @param {string|HTMLElement} target 选择器或 DOM 元素
   * @param {Object} [options] 配置项：{ variant: 'white' | 'sky' | 'transparent' }
   */
  function renderStatusBar(target, options) {
    const el = typeof target === 'string' ? document.querySelector(target) : target;
    if (!el) return;
    const opts = options || {};
    el.className = 'ios-status-bar' + (opts.variant ? ' ' + opts.variant : '');
    el.innerHTML =
      '<span class="sb-time">12:00</span>' +
      '<span class="sb-icons" aria-hidden="true">' +
        '<svg width="17" height="11" viewBox="0 0 17 11" fill="none">' +
          '<rect x="0.5" y="7" width="3" height="3.5" rx="0.8" fill="currentColor"/>' +
          '<rect x="4.8" y="5" width="3" height="5.5" rx="0.8" fill="currentColor"/>' +
          '<rect x="9.1" y="2.5" width="3" height="8" rx="0.8" fill="currentColor"/>' +
          '<rect x="13.4" y="0.5" width="3" height="10" rx="0.8" fill="currentColor"/>' +
        '</svg>' +
        '<svg width="16" height="11" viewBox="0 0 16 11" fill="none">' +
          '<path d="M8 9.2a1.3 1.3 0 1 0 0 2.6 1.3 1.3 0 0 0 0-2.6Z" transform="translate(0,-1)" fill="currentColor"/>' +
          '<path d="M4.8 7.5a4.6 4.6 0 0 1 6.4 0" stroke="currentColor" stroke-width="1.5" stroke-linecap="round"/>' +
          '<path d="M2.4 5a8 8 0 0 1 11.2 0" stroke="currentColor" stroke-width="1.5" stroke-linecap="round"/>' +
          '<path d="M0.5 2.5a10.8 10.8 0 0 1 15 0" stroke="currentColor" stroke-width="1.5" stroke-linecap="round"/>' +
        '</svg>' +
        '<svg width="25" height="12" viewBox="0 0 25 12" fill="none">' +
          '<rect x="0.6" y="0.6" width="21" height="10.8" rx="2.6" stroke="currentColor" stroke-opacity="0.4" stroke-width="1.1"/>' +
          '<rect x="2.2" y="2.2" width="17.8" height="7.6" rx="1.4" fill="currentColor"/>' +
          '<path d="M23 4v4a1.5 1.5 0 0 0 0-4Z" fill="currentColor" fill-opacity="0.5"/>' +
        '</svg>' +
      '</span>';
  }

  /**
   * 渲染 iOS 底部 Home Indicator
   * @param {string|HTMLElement} target 选择器或 DOM 元素
   * @param {Object} [options] 配置项：{ white: boolean }
   */
  function renderHomeIndicator(target, options) {
    const el = typeof target === 'string' ? document.querySelector(target) : target;
    if (!el) return;
    const opts = options || {};
    el.className = 'ios-home-indicator' + (opts.white ? ' white' : '');
    el.innerHTML = '<div class="home-bar"></div>';
  }

  /**
   * 批量自动初始化页面中带有 data-status-bar / data-home-indicator 属性的占位节点
   */
  function initChrome() {
    document.querySelectorAll('[data-status-bar]').forEach(function (el) {
      renderStatusBar(el, { variant: el.getAttribute('data-status-bar') });
    });
    document.querySelectorAll('[data-home-indicator]').forEach(function (el) {
      renderHomeIndicator(el, { white: el.getAttribute('data-home-indicator') === 'white' });
    });
  }

  let toastTimer = null;

  /**
   * 在移动端画布居中显示轻量提示
   * @param {string} msg 提示文本
   * @param {number} [duration=1800] 显示时长（毫秒）
   */
  function showToast(msg, duration) {
    const host = document.querySelector('.app-shell') || document.body;
    let toast = host.querySelector('.app-toast');
    if (!toast) {
      toast = document.createElement('div');
      toast.className = 'app-toast';
      host.appendChild(toast);
    }
    toast.textContent = msg;
    toast.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () {
      toast.classList.remove('show');
    }, duration || 1800);
  }

  /**
   * 监听外层 index.html 预览壳下发的状态切换指令
   * 页面模块只需注册 AppCommon.onExternalStateChange(fn)
   */
  let externalHandler = null;
  function onExternalStateChange(fn) {
    externalHandler = fn;
  }

  global.addEventListener('message', function (ev) {
    if (ev && ev.data && ev.data.type === 'set-state' && ev.data.state) {
      const code = normalizeState(ev.data.state);
      if (typeof externalHandler === 'function') {
        externalHandler(code);
      }
    }
  });

  // 导出全局工具对象
  global.AppCommon = {
    normalizeState: normalizeState,
    getState: getState,
    notifyParentState: notifyParentState,
    goPage: goPage,
    renderStatusBar: renderStatusBar,
    renderHomeIndicator: renderHomeIndicator,
    initChrome: initChrome,
    showToast: showToast,
    onExternalStateChange: onExternalStateChange
  };

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', initChrome);
  } else {
    initChrome();
  }
})(window);
