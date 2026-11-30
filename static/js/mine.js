/**
 * 模块3：个人中心（我的/开通订阅/订阅确认）与设置/关于我们/反馈 交互逻辑
 * 依赖 common.js 提供的 AppCommon 工具对象
 */
(function (global) {
  'use strict';

  var STORAGE_NICKNAME_KEY = 'health_app_nickname';

  /**
   * 安全读取本地保存的昵称，默认返回“章小雨”
   * @returns {string}
   */
  function loadNickname() {
    try {
      return global.localStorage.getItem(STORAGE_NICKNAME_KEY) || '章小雨';
    } catch (e) {
      return '章小雨';
    }
  }

  /**
   * 安全写入本地昵称
   * @param {string} name
   */
  function saveNickname(name) {
    try {
      global.localStorage.setItem(STORAGE_NICKNAME_KEY, name);
    } catch (e) {
      // 忽略无存储权限环境
    }
  }

  /**
   * 初始化个人中心页面（mine.html：state=19/20/21）
   */
  function initMinePage() {
    var maskSub = document.getElementById('mask-sub-benefits');
    var maskPay = document.getElementById('mask-pay-checkout');
    var nameEl = document.getElementById('mine-user-name');
    var pointsEl = document.getElementById('mine-points-num');
    var payAccountEl = document.getElementById('pay-account-name');
    var agreeRow = document.getElementById('row-sub-agree');
    var agreeBox = document.getElementById('box-sub-agree');
    var agreed = true;
    var selectedMethod = '微信支付';

    var currentNickname = loadNickname();
    if (nameEl) {
      nameEl.textContent = currentNickname;
    }
    if (payAccountEl) {
      payAccountEl.textContent = currentNickname + ' (159****9998)';
    }

    /**
     * 切换个人中心状态（19: 我的底图, 20: 开通订阅Sheet, 21: 通用确认支付弹窗）
     * @param {string} stateCode
     */
    function renderState(stateCode) {
      var code = global.AppCommon.normalizeState(stateCode);
      if (code !== '19' && code !== '20' && code !== '21') {
        code = '19';
      }
      if (code === '21' && payAccountEl) {
        payAccountEl.textContent = loadNickname() + ' (159****9998)';
      }
      maskSub.classList.toggle('show', code === '20');
      maskPay.classList.toggle('show', code === '21');
      global.AppCommon.notifyParentState(code);
    }

    // 绑定顶部导航与页面内跳转
    var btnBack = document.getElementById('btn-mine-back');
    var btnSettings = document.getElementById('btn-mine-settings');
    var btnWarning = document.getElementById('btn-mine-warning');
    var bannerSub = document.getElementById('btn-open-sub-sheet');
    var btnSubCta = document.getElementById('btn-open-sub-cta');
    var cardProfile = document.getElementById('card-health-profile');
    var cardLibrary = document.getElementById('card-health-library');
    var cellMedication = document.getElementById('cell-medication');
    var cellDevices = document.getElementById('cell-devices');
    var cellShare = document.getElementById('cell-share');
    var cellAbout = document.getElementById('cell-about');
    var cellFeedback = document.getElementById('cell-feedback');

    if (btnBack) {
      btnBack.addEventListener('click', function () {
        global.AppCommon.goPage('ai-chat.html', '11');
      });
    }
    if (btnSettings) {
      btnSettings.addEventListener('click', function () {
        global.AppCommon.goPage('settings.html', '32');
      });
    }
    if (btnWarning) {
      btnWarning.addEventListener('click', function () {
        global.AppCommon.goPage('warning.html', '15');
      });
    }

    // 点击紫蓝订阅横幅或立即开通按钮，弹出 state=20
    if (bannerSub) {
      bannerSub.addEventListener('click', function () {
        renderState('20');
      });
    }
    if (btnSubCta) {
      btnSubCta.addEventListener('click', function (ev) {
        ev.stopPropagation();
        renderState('20');
      });
    }

    if (cardProfile) {
      cardProfile.addEventListener('click', function () {
        global.AppCommon.goPage('health-profile.html', '22');
      });
    }
    if (cardLibrary) {
      cardLibrary.addEventListener('click', function () {
        global.AppCommon.goPage('library.html', '35');
      });
    }
    if (cellMedication) {
      cellMedication.addEventListener('click', function () {
        global.AppCommon.goPage('medication.html', '40');
      });
    }
    if (cellDevices) {
      cellDevices.addEventListener('click', function () {
        global.AppCommon.goPage('devices.html', '45');
      });
    }
    if (cellShare) {
      cellShare.addEventListener('click', function () {
        global.AppCommon.showToast('分享链接已复制');
      });
    }
    if (cellAbout) {
      cellAbout.addEventListener('click', function () {
        global.AppCommon.goPage('settings.html', '33');
      });
    }
    if (cellFeedback) {
      cellFeedback.addEventListener('click', function () {
        global.AppCommon.goPage('settings.html', '34');
      });
    }

    // state=20 开通订阅 Sheet 内部交互
    function toggleAgree() {
      agreed = !agreed;
      agreeBox.classList.toggle('unchecked', !agreed);
      agreeRow.setAttribute('aria-checked', String(agreed));
    }

    if (agreeRow) {
      agreeRow.addEventListener('click', toggleAgree);
    }

    var btnSubNow = document.getElementById('btn-sub-now');
    if (btnSubNow) {
      btnSubNow.addEventListener('click', function () {
        if (!agreed) {
          global.AppCommon.showToast('请先阅读并同意相关协议');
          return;
        }
        renderState('21');
      });
    }

    // 点击遮罩空白处关闭弹窗
    maskSub.addEventListener('click', function (ev) {
      if (ev.target === maskSub) {
        renderState('19');
      }
    });

    maskPay.addEventListener('click', function (ev) {
      if (ev.target === maskPay) {
        renderState('20');
      }
    });

    // 关闭按钮返回开通订阅 Sheet
    var btnPayClose = document.getElementById('btn-pay-close');
    if (btnPayClose) {
      btnPayClose.addEventListener('click', function () {
        renderState('20');
      });
    }

    // 切换支付方式单选
    var methodItems = document.querySelectorAll('.pay-method-item[data-method]');
    methodItems.forEach(function (item) {
      item.addEventListener('click', function () {
        selectedMethod = item.getAttribute('data-method') || '微信支付';
        methodItems.forEach(function (btn) {
          var isSelected = btn === item;
          btn.classList.toggle('selected', isSelected);
          btn.setAttribute('aria-checked', String(isSelected));
        });
      });
    });

    // state=21 确认支付按钮
    var btnConfirmPay = document.getElementById('btn-confirm-pay');
    if (btnConfirmPay) {
      btnConfirmPay.addEventListener('click', function () {
        if (pointsEl) {
          var current = parseInt(pointsEl.textContent, 10) || 10;
          if (current < 310) {
            pointsEl.textContent = String(current + 300);
          }
        }
        renderState('19');
        global.AppCommon.showToast('已通过' + selectedMethod + '支付成功，解锁全部高级功能');
      });
    }

    global.AppCommon.onExternalStateChange(renderState);
    renderState(global.AppCommon.getState('19'));
  }

  /**
   * 初始化设置/关于我们/反馈页面（settings.html：state=32/33/34）
   */
  function initSettingsPage() {
    var views = document.querySelectorAll('.state-view[data-state]');
    var maskAvatar = document.getElementById('mask-avatar-sheet');
    var maskNickname = document.getElementById('mask-nickname-dialog');
    var maskPolicy = document.getElementById('mask-policy-dialog');

    var nicknameValEl = document.getElementById('settings-nickname-val');
    var nicknameInputEl = document.getElementById('input-nickname');
    if (nicknameValEl) {
      nicknameValEl.textContent = loadNickname();
    }

    /**
     * 关闭所有临时弹层
     */
    function closeAllModals() {
      if (maskAvatar) maskAvatar.classList.remove('show');
      if (maskNickname) maskNickname.classList.remove('show');
      if (maskPolicy) maskPolicy.classList.remove('show');
    }

    /**
     * 切换当前展示的状态视图（32: 设置, 33: 关于我们, 34: 反馈）
     * @param {string} stateCode
     */
    function renderState(stateCode) {
      var code = global.AppCommon.normalizeState(stateCode);
      if (code !== '32' && code !== '33' && code !== '34') {
        code = '32';
      }
      closeAllModals();
      views.forEach(function (view) {
        view.classList.toggle('active', view.getAttribute('data-state') === code);
      });
      global.AppCommon.notifyParentState(code);
    }

    // 统一绑定所有返回按钮 -> mine.html?state=19
    document.querySelectorAll('.js-back-mine').forEach(function (btn) {
      btn.addEventListener('click', function () {
        global.AppCommon.goPage('mine.html', '19');
      });
    });

    // ---------- state=32 设置页交互 ----------
    var btnSetAvatar = document.getElementById('btn-set-avatar');
    var btnAvatarCancel = document.getElementById('btn-avatar-cancel');
    if (btnSetAvatar && maskAvatar) {
      btnSetAvatar.addEventListener('click', function () {
        maskAvatar.classList.add('show');
      });
      maskAvatar.addEventListener('click', function (ev) {
        if (ev.target === maskAvatar) {
          maskAvatar.classList.remove('show');
        }
      });
    }
    if (btnAvatarCancel && maskAvatar) {
      btnAvatarCancel.addEventListener('click', function () {
        maskAvatar.classList.remove('show');
      });
    }
    document.querySelectorAll('[data-avatar-action]').forEach(function (item) {
      item.addEventListener('click', function () {
        if (maskAvatar) maskAvatar.classList.remove('show');
        global.AppCommon.showToast('头像已更新');
      });
    });

    // 修改昵称弹窗
    var btnSetNickname = document.getElementById('btn-set-nickname');
    var btnNicknameCancel = document.getElementById('btn-nickname-cancel');
    var btnNicknameSave = document.getElementById('btn-nickname-save');
    if (btnSetNickname && maskNickname && nicknameInputEl && nicknameValEl) {
      btnSetNickname.addEventListener('click', function () {
        nicknameInputEl.value = nicknameValEl.textContent.trim();
        maskNickname.classList.add('show');
        setTimeout(function () {
          nicknameInputEl.focus();
        }, 50);
      });
      maskNickname.addEventListener('click', function (ev) {
        if (ev.target === maskNickname) {
          maskNickname.classList.remove('show');
        }
      });
    }
    if (btnNicknameCancel && maskNickname) {
      btnNicknameCancel.addEventListener('click', function () {
        maskNickname.classList.remove('show');
      });
    }
    if (btnNicknameSave && maskNickname && nicknameInputEl && nicknameValEl) {
      btnNicknameSave.addEventListener('click', function () {
        var nextName = nicknameInputEl.value.trim();
        if (!nextName) {
          global.AppCommon.showToast('昵称不能为空');
          return;
        }
        nicknameValEl.textContent = nextName;
        saveNickname(nextName);
        maskNickname.classList.remove('show');
        global.AppCommon.showToast('昵称已修改');
      });
    }

    // 退出登录 -> login.html?state=03
    var btnLogout = document.getElementById('btn-logout');
    if (btnLogout) {
      btnLogout.addEventListener('click', function () {
        global.AppCommon.goPage('login.html', '03');
      });
    }

    // ---------- state=33 关于我们交互 ----------
    var policyTitleEl = document.getElementById('policy-dialog-title');
    var policyContentEl = document.getElementById('policy-dialog-content');
    var btnTerms = document.getElementById('btn-terms');
    var btnPrivacy = document.getElementById('btn-privacy');
    var btnPolicyClose = document.getElementById('btn-policy-close');

    function openPolicyDialog(title, content) {
      if (!maskPolicy || !policyTitleEl || !policyContentEl) return;
      policyTitleEl.textContent = title;
      policyContentEl.textContent = content;
      maskPolicy.classList.add('show');
    }

    if (btnTerms) {
      btnTerms.addEventListener('click', function () {
        openPolicyDialog(
          '服务条款',
          '欢迎使用健康问诊APP。本应用提供的 AI 智能健康咨询、用药提醒与健康档案管理仅供健康参考，不能替代专业执业医师的面对面诊断与急救治疗。'
        );
      });
    }
    if (btnPrivacy) {
      btnPrivacy.addEventListener('click', function () {
        openPolicyDialog(
          '隐私政策',
          '我们严格遵守相关法律法规保护您的个人健康隐私。您的病历资料、检查报告及问诊记录均经加密存储，未经您的明确授权不会向任何第三方提供。'
        );
      });
    }
    if (btnPolicyClose && maskPolicy) {
      btnPolicyClose.addEventListener('click', function () {
        maskPolicy.classList.remove('show');
      });
      maskPolicy.addEventListener('click', function (ev) {
        if (ev.target === maskPolicy) {
          maskPolicy.classList.remove('show');
        }
      });
    }

    // ---------- state=34 反馈页交互 ----------
    var feedbackInput = document.getElementById('feedback-input');
    var feedbackCounter = document.getElementById('feedback-counter');
    var uploadGrid = document.getElementById('feedback-upload-grid');
    var btnFeedbackAdd = document.getElementById('btn-feedback-add');
    var fileInput = document.getElementById('feedback-file-input');
    var btnFeedbackSubmit = document.getElementById('btn-feedback-submit');

    function updateCounter() {
      if (!feedbackInput || !feedbackCounter) return;
      var len = feedbackInput.value.length;
      feedbackCounter.textContent = len + '/100';
    }

    if (feedbackInput) {
      feedbackInput.addEventListener('input', updateCounter);
      updateCounter();
    }

    /**
     * 创建一个反馈图片预览节点
     * @param {string} [dataUrl] 图片数据 URL，缺省时为占位块
     * @returns {HTMLElement}
     */
    function createThumbElement(dataUrl) {
      var thumb = document.createElement('div');
      thumb.className = 'feedback-thumb';
      if (dataUrl) {
        var img = document.createElement('img');
        img.src = dataUrl;
        img.alt = '反馈附图';
        thumb.appendChild(img);
      } else {
        thumb.setAttribute('data-placeholder', 'true');
      }

      var closeBtn = document.createElement('button');
      closeBtn.type = 'button';
      closeBtn.className = 'feedback-thumb-close';
      closeBtn.setAttribute('aria-label', '删除图片');
      closeBtn.innerHTML =
        '<svg width="10" height="10" viewBox="0 0 12 12" fill="none">' +
          '<path d="M2.5 2.5 9.5 9.5M9.5 2.5l-7 7" stroke="#FFFFFF" stroke-width="1.6" stroke-linecap="round"/>' +
        '</svg>';
      thumb.appendChild(closeBtn);
      return thumb;
    }

    if (uploadGrid) {
      uploadGrid.addEventListener('click', function (ev) {
        var closeBtn = ev.target.closest('.feedback-thumb-close');
        if (closeBtn) {
          var thumb = closeBtn.closest('.feedback-thumb');
          if (thumb) {
            thumb.remove();
            if (btnFeedbackAdd) {
              btnFeedbackAdd.style.display = '';
            }
          }
        }
      });
    }

    if (btnFeedbackAdd && fileInput && uploadGrid) {
      btnFeedbackAdd.addEventListener('click', function () {
        var count = uploadGrid.querySelectorAll('.feedback-thumb').length;
        if (count >= 4) {
          global.AppCommon.showToast('最多上传 4 张图片');
          return;
        }
        fileInput.value = '';
        fileInput.click();
      });

      fileInput.addEventListener('change', function () {
        var file = fileInput.files && fileInput.files[0];
        if (!file) return;
        var reader = new FileReader();
        reader.onload = function (e) {
          var thumb = createThumbElement(e.target && e.target.result ? String(e.target.result) : '');
          uploadGrid.insertBefore(thumb, btnFeedbackAdd);
          if (uploadGrid.querySelectorAll('.feedback-thumb').length >= 4) {
            btnFeedbackAdd.style.display = 'none';
          }
        };
        reader.readAsDataURL(file);
      });
    }

    if (btnFeedbackSubmit && feedbackInput) {
      btnFeedbackSubmit.addEventListener('click', function () {
        var text = feedbackInput.value.trim();
        if (!text) {
          global.AppCommon.showToast('请填写您的反馈意见');
          return;
        }
        feedbackInput.value = '';
        updateCounter();
        global.AppCommon.showToast('感谢您的反馈，我们已收到！');
      });
    }

    global.AppCommon.onExternalStateChange(renderState);
    renderState(global.AppCommon.getState('32'));
  }

  document.addEventListener('DOMContentLoaded', function () {
    if (document.getElementById('mask-sub-benefits')) {
      initMinePage();
    } else if (document.getElementById('view-state-32')) {
      initSettingsPage();
    }
  });
})(window);
