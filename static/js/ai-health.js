/**
 * 模块2：AI 健康问诊、健康预警与侧边抽屉交互逻辑
 * 覆盖页面：ai-chat.html (state=11,12,13,14,17,18) 与 warning.html (state=15,16)
 */
(function (global) {
  'use strict';

  /**
   * 简单 HTML 转义，防止动态消息注入风险
   * @param {string} str
   * @returns {string}
   */
  function escapeHtml(str) {
    return String(str)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  /* ==================== 1. AI 问诊页面逻辑 (ai-chat.html) ==================== */
  function initAiChatPage() {
    var root = document.getElementById('aiChatPage');
    if (!root) return;

    var state = {
      current: '11',
      hasAttachment: false,
      attachmentName: '检查报告.doc',
      hasCustomMessages: false
    };

    // 关键 DOM 引用
    var scrollArea = document.getElementById('chatScroll');
    var suggestSection = document.getElementById('suggestSection');
    var chatMessages = document.getElementById('chatMessages');
    var dynamicMessages = document.getElementById('dynamicMessages');
    var pillSymptom = document.getElementById('pillSymptom');
    var pillRecord = document.getElementById('pillRecord');
    var plusBtn = document.getElementById('plusToggleBtn');
    var uploadMenu = document.getElementById('uploadMenu');
    var attachmentBar = document.getElementById('composerAttachment');
    var attachmentNameEl = document.getElementById('attachmentName');
    var attachmentDelBtn = document.getElementById('attachmentDelBtn');
    var inputBox = document.getElementById('composerInputBox');
    var chatInput = document.getElementById('chatInput');
    var sendBtn = document.getElementById('sendBtn');
    var softKeyboard = document.getElementById('softKeyboard');
    var kbHideBtn = document.getElementById('kbHideBtn');
    var drawerOverlay = document.getElementById('drawerOverlay');
    var drawerTabRealtime = document.getElementById('drawerTabRealtime');
    var drawerTabHistory = document.getElementById('drawerTabHistory');
    var panelRealtime = document.getElementById('panelRealtime');
    var panelHistory = document.getElementById('panelHistory');

    /**
     * 更新发送按钮与模拟光标显隐
     */
    function syncComposerStatus() {
      var hasText = chatInput.value.trim().length > 0;
      var shouldShowSend = hasText || state.hasAttachment || state.current === '13';
      sendBtn.classList.toggle('show', shouldShowSend);

      // 仅在状态 13 且未手动清空时显示蓝色光标，贴合原型图 13 视觉
      var showFakeCaret = state.current === '13' && document.activeElement !== chatInput;
      inputBox.classList.toggle('show-caret', showFakeCaret);
    }

    /**
     * 切换加号按钮图标（+ 或 ×）
     * @param {boolean} isOpen
     */
    function setPlusOpen(isOpen) {
      plusBtn.classList.toggle('open', isOpen);
      uploadMenu.classList.toggle('show', isOpen);
      plusBtn.innerHTML = isOpen
        ? '<svg width="14" height="14" viewBox="0 0 14 14" fill="none"><path d="M3 3l8 8M11 3l-8 8" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/></svg>'
        : '<svg width="14" height="14" viewBox="0 0 14 14" fill="none"><path d="M7 2v10M2 7h10" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/></svg>';
    }

    /**
     * 根据状态码切换视图（覆盖 11, 12, 13, 14, 17, 18）
     * @param {string} rawCode
     */
    function renderState(rawCode) {
      var code = AppCommon.normalizeState(rawCode || '11');
      if (['11', '12', '13', '14', '17', '18'].indexOf(code) === -1) {
        code = '11';
      }
      state.current = code;

      // 重置浮层与键盘默认态
      setPlusOpen(code === '12');
      softKeyboard.classList.toggle('show', code === '13');
      drawerOverlay.classList.toggle('show', code === '17' || code === '18');

      // 胶囊按钮高亮状态
      pillSymptom.classList.toggle('active', code === '14');
      pillRecord.classList.toggle('active', code === '13');

      // 附件栏与默认输入内容（State 13）
      if (code === '13') {
        state.hasAttachment = true;
        attachmentNameEl.textContent = state.attachmentName || '检查报告.doc';
        attachmentBar.classList.add('show');
        if (!chatInput.value.trim()) {
          chatInput.value = '请帮我分析这个报告';
        }
      } else {
        attachmentBar.classList.toggle('show', state.hasAttachment);
        if (code === '11' && chatInput.value === '请帮我分析这个报告' && !state.hasCustomMessages) {
          chatInput.value = '';
        }
      }

      // 控制引导气泡与症状分析多轮对话显隐
      // 注：State 17/18 右侧背景同步显示症状分析对话，高度还原原型图 17/18 右侧背景
      var showChatFlow = code === '14' || code === '17' || code === '18' || state.hasCustomMessages;
      suggestSection.classList.toggle('hidden', showChatFlow);
      chatMessages.classList.toggle('active', showChatFlow);

      // 抽屉 Tab 切换（17=实时数据，18=历史记录）
      if (code === '17' || code === '18') {
        var isRealtime = code === '17';
        drawerTabRealtime.classList.toggle('active', isRealtime);
        drawerTabHistory.classList.toggle('active', !isRealtime);
        panelRealtime.classList.toggle('active', isRealtime);
        panelHistory.classList.toggle('active', !isRealtime);
      }

      syncComposerStatus();

      // 控制滚动定位：13 滚到底部看提示，14 定位到症状分析对话起点
      requestAnimationFrame(function () {
        if (code === '13') {
          scrollArea.scrollTop = scrollArea.scrollHeight;
        } else if (code === '14' && !state.hasCustomMessages) {
          var tipCard = document.getElementById('dailyTipCard');
          scrollArea.scrollTop = tipCard ? Math.max(0, tipCard.offsetHeight - 36) : 0;
        } else if (code === '11' && !state.hasCustomMessages) {
          scrollArea.scrollTop = 0;
        }
      });

      AppCommon.notifyParentState(code);
    }

    /**
     * 动态向对话区追加一条用户消息与 AI 智能回复
     * @param {string} userText
     * @param {string} [customReply]
     */
    function appendConversation(userText, customReply) {
      var text = (userText || '').trim();
      if (!text && !state.hasAttachment) return;

      var displayUserText = text || '请帮我分析附件：' + state.attachmentName;
      state.hasCustomMessages = true;

      // 切换到展示对话流的视图（若原本在 11/12/13 则进入 14 展示对话）
      if (state.current !== '14') {
        renderState('14');
      } else {
        suggestSection.classList.add('hidden');
        chatMessages.classList.add('active');
      }

      // 清空当前输入和附件
      chatInput.value = '';
      state.hasAttachment = false;
      attachmentBar.classList.remove('show');
      syncComposerStatus();

      // 追加用户气泡
      var userRow = document.createElement('div');
      userRow.className = 'msg-row user';
      userRow.innerHTML = '<div class="user-bubble">' + escapeHtml(displayUserText) + '</div>';
      dynamicMessages.appendChild(userRow);

      // 生成匹配的 AI 回复文案
      var reply = customReply;
      if (!reply) {
        if (displayUserText.indexOf('报告') !== -1 || displayUserText.indexOf('检查') !== -1) {
          reply = '已收到您的检查报告内容。初步指标显示整体较为稳定，建议重点关注血压波动情况，保持低盐饮食并按时记录早晚血压数据。';
        } else if (displayUserText.indexOf('血压') !== -1 || displayUserText.indexOf('7天') !== -1) {
          reply = '最近7天您的收缩压平均为 138 mmHg，舒张压平均为 88 mmHg，较上周略有上升。建议减少熬夜并按医嘱规律服药。';
        } else if (displayUserText.indexOf('嗓子') !== -1 || displayUserText.indexOf('疼') !== -1 || displayUserText.indexOf('头') !== -1) {
          reply = '出现咽喉不适或疼痛时，建议多喝温开水、减少辛辣刺激食物，并注意室内空气湿润；若伴随持续高热，请及时前往附近医院就诊。';
        } else {
          reply = '已记录您的描述：“' + escapeHtml(displayUserText) + '”。建议保持规律作息与清淡饮食，密切观察体温和血压变化；若症状加重请及时咨询专业医生。';
        }
      }

      var aiRow = document.createElement('div');
      aiRow.className = 'msg-row';
      aiRow.innerHTML =
        '<div class="ai-avatar">AI</div>' +
        '<div class="ai-bubble">' + escapeHtml(reply) + '</div>';
      dynamicMessages.appendChild(aiRow);

      scrollArea.scrollTop = scrollArea.scrollHeight;
    }

    // 绑定顶部导航与横幅事件
    document.getElementById('navDrawerBtn').addEventListener('click', function () {
      renderState('17');
    });

    document.getElementById('navMineBtn').addEventListener('click', function () {
      AppCommon.goPage('mine.html', '19');
    });

    document.getElementById('warningBanner').addEventListener('click', function () {
      AppCommon.goPage('warning.html', '15');
    });

    // 引导气泡点击直接提问
    root.querySelectorAll('.suggest-pill').forEach(function (btn) {
      btn.addEventListener('click', function () {
        appendConversation(btn.textContent.trim());
      });
    });

    // 症状绿色标签点击发送
    root.querySelectorAll('.symptom-tag').forEach(function (tag) {
      tag.addEventListener('click', function () {
        var symptom = tag.textContent.trim();
        appendConversation('我最近有' + symptom + '的情况，需要怎么处理？');
      });
    });

    // 底部快捷胶囊切换
    pillSymptom.addEventListener('click', function () {
      renderState('14');
    });

    pillRecord.addEventListener('click', function () {
      renderState('13');
    });

    // 加号 / 关闭上传浮层切换
    plusBtn.addEventListener('click', function (ev) {
      ev.stopPropagation();
      renderState(state.current === '12' ? '11' : '12');
    });

    // 上传菜单项点击：模拟选中文件并进入 State 13
    uploadMenu.querySelectorAll('.upload-menu-item').forEach(function (item) {
      item.addEventListener('click', function () {
        var label = item.getAttribute('data-upload-type') || '检查报告.doc';
        state.attachmentName = label;
        state.hasAttachment = true;
        renderState('13');
      });
    });

    // 点击页面其他区域收起 State 12 上传菜单
    document.addEventListener('click', function (ev) {
      if (state.current === '12' && !uploadMenu.contains(ev.target) && !plusBtn.contains(ev.target)) {
        renderState('11');
      }
    });

    // 删除已附带文件
    attachmentDelBtn.addEventListener('click', function () {
      state.hasAttachment = false;
      attachmentBar.classList.remove('show');
      syncComposerStatus();
    });

    // 输入框交互：点击聚焦弹出输入状态 13
    chatInput.addEventListener('focus', function () {
      if (state.current !== '13') {
        renderState('13');
      }
      syncComposerStatus();
    });

    chatInput.addEventListener('input', syncComposerStatus);

    chatInput.addEventListener('keydown', function (ev) {
      if (ev.key === 'Enter') {
        ev.preventDefault();
        appendConversation(chatInput.value);
      }
    });

    // 发送按钮
    sendBtn.addEventListener('click', function () {
      appendConversation(chatInput.value);
    });

    // 语音按钮提示
    document.getElementById('micBtn').addEventListener('click', function () {
      AppCommon.showToast('语音输入已就绪，请说话');
    });

    // 虚拟键盘交互（支持真实打字与退格）
    kbHideBtn.addEventListener('click', function () {
      renderState('11');
    });

    softKeyboard.querySelectorAll('.kb-key').forEach(function (keyEl) {
      keyEl.addEventListener('click', function () {
        var keyVal = keyEl.getAttribute('data-key');
        if (keyVal === 'BACKSPACE') {
          chatInput.value = chatInput.value.slice(0, -1);
        } else if (keyVal) {
          chatInput.value += keyVal;
        }
        syncComposerStatus();
      });
    });

    // 左侧抽屉遮罩点击关闭
    drawerOverlay.addEventListener('click', function (ev) {
      if (ev.target === drawerOverlay) {
        renderState('11');
      }
    });

    // 抽屉 Tab 切换
    drawerTabRealtime.addEventListener('click', function () {
      renderState('17');
    });

    drawerTabHistory.addEventListener('click', function () {
      renderState('18');
    });

    // 抽屉：健康数据刷新按钮
    var refreshHealthBtn = document.getElementById('refreshHealthBtn');
    if (refreshHealthBtn) {
      refreshHealthBtn.addEventListener('click', function () {
        var syncEl = document.getElementById('healthSyncTime');
        if (syncEl) syncEl.textContent = '刚刚已同步';
        AppCommon.showToast('健康数据已同步更新');
      });
    }

    // 抽屉：历史记录点击跳转对应对话
    var historyDiagCard = document.getElementById('historyDiagCard');
    if (historyDiagCard) {
      historyDiagCard.addEventListener('click', function () {
        state.hasCustomMessages = false;
        dynamicMessages.innerHTML = '';
        renderState('14');
      });
    }

    root.querySelectorAll('.history-chat-item').forEach(function (item) {
      item.addEventListener('click', function () {
        var title = item.querySelector('.history-chat-title').textContent.trim();
        appendConversation(
          title,
          '服用阿司匹林一般建议在餐后温水送服以减少对胃肠道的刺激，不可随意咀嚼肠溶片；若有胃溃疡病史或异常出血倾向，请及时联系医生调整用药。'
        );
      });
    });

    // 附近医院 & 专家咨询统一跳转
    root.querySelectorAll('[data-go-page]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        var page = btn.getAttribute('data-go-page');
        var targetState = btn.getAttribute('data-go-state');
        AppCommon.goPage(page, targetState);
      });
    });

    // 注册外部状态切换与初始化
    AppCommon.onExternalStateChange(renderState);
    renderState(AppCommon.getState('11'));
  }

  /* ==================== 2. 健康预警页逻辑 (warning.html) ==================== */
  function initWarningPage() {
    var root = document.getElementById('warningPage');
    if (!root) return;

    var viewList = document.getElementById('warningListView');
    var viewDetail = document.getElementById('warningDetailView');

    /**
     * 渲染预警页面状态（15=列表，16=详情）
     * @param {string} rawCode
     */
    function renderState(rawCode) {
      var code = AppCommon.normalizeState(rawCode || '15');
      if (code !== '15' && code !== '16') {
        code = '15';
      }

      viewList.classList.toggle('active', code === '15');
      viewDetail.classList.toggle('active', code === '16');

      AppCommon.notifyParentState(code);
    }

    // 15 -> 返回问一问
    document.getElementById('warningBackBtn').addEventListener('click', function () {
      AppCommon.goPage('ai-chat.html', '11');
    });

    // 15 -> 16 查看数据报告
    document.getElementById('viewReportBtn').addEventListener('click', function () {
      renderState('16');
    });

    // 16 -> 15 返回健康预警列表
    document.getElementById('detailBackBtn').addEventListener('click', function () {
      renderState('15');
    });

    AppCommon.onExternalStateChange(renderState);
    renderState(AppCommon.getState('15'));
  }

  // 页面加载完成后自动初始化对应页面
  function bootstrap() {
    initAiChatPage();
    initWarningPage();
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', bootstrap);
  } else {
    bootstrap();
  }
})(window);
