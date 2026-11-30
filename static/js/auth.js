/**
 * 模块1：登录、注册、找回密码交互控制脚本
 * 负责状态视图 03~10 切换、外部预览器状态同步、协议勾选联动、验证码倒计时与表单校验跳转
 */
(function (global) {
  'use strict';

  var VALID_STATES = ['03', '04', '05', '06', '07', '08', '09', '10'];
  var DEFAULT_PHONE = '1590000000';

  // 运行时页面状态
  var runtime = {
    currentState: '03',
    agreed: false,
    registerFromState: '03',
    helpFromState: '04',
    recoverTarget: DEFAULT_PHONE,
    recoverIsEmail: false,
    timers: {}
  };

  // 协议弹窗文本内容映射
  var PROTOCOL_DOCS = {
    cmcc: {
      title: '中国移动认证服务条款',
      content: '本服务由中国移动通信集团有限公司提供本机号码一键认证与安全校验能力。在您同意本条款后，系统将基于运营商网络网关核验当前设备手机号码归属，仅用于快速登录身份确认，不会留存无关通信记录。'
    },
    user: {
      title: 'AI智能医疗辅助系统用户协议',
      content: '欢迎使用 AI智能医疗辅助系统。本平台提供智能预问诊、健康咨询与报告辅助解读等信息服务，相关建议仅供健康管理参考，不能替代执业医师的面对面诊断或急救治疗。使用过程中请妥善保管个人账号与密码安全。'
    },
    privacy: {
      title: '隐私政策',
      content: '我们高度重视您的个人隐私与健康信息保护。收集您的手机号码、账号凭证及咨询记录仅用于身份认证、问诊辅助与健康档案同步。未经您的明确授权，我们不会向无关第三方共享或出售您的个人敏感信息。'
    },
    children: {
      title: '儿童个人信息保护政策',
      content: '若未满 14 周岁的未成年人使用本系统服务，请在监护人的陪同与明确同意下进行账号注册与健康咨询。我们将采取严格加密与最小必要原则保护未成年人个人及健康档案数据安全。'
    }
  };

  /**
   * 标准化并验证状态编号是否在 03~10 范围内
   * @param {string} code
   * @returns {string}
   */
  function sanitizeState(code) {
    var normalized = global.AppCommon.normalizeState(code);
    return VALID_STATES.indexOf(normalized) !== -1 ? normalized : '03';
  }

  /**
   * 核心视图渲染函数：切换当前激活的状态视图并通知父级预览壳
   * @param {string} stateCode 目标状态编号（03~10）
   * @param {boolean} [skipNotify] 是否跳过向上层通知
   */
  function renderState(stateCode, skipNotify) {
    var code = sanitizeState(stateCode);
    runtime.currentState = code;

    document.querySelectorAll('.auth-view').forEach(function (section) {
      var viewCode = section.getAttribute('data-state');
      if (viewCode === code) {
        section.classList.add('active');
      } else {
        section.classList.remove('active');
      }
    });

    // 同步找回密码与更多验证方式中的目标账号显示
    syncTargetDisplays();

    if (!skipNotify) {
      global.AppCommon.notifyParentState(code);
    }
  }

  /**
   * 同步状态 08、09、10 中展示的手机号或邮箱
   */
  function syncTargetDisplays() {
    var target = runtime.recoverTarget || DEFAULT_PHONE;
    var methodTitleEl = document.getElementById('find-method-title');
    var methodDescEl = document.getElementById('find-method-desc');
    var targetDisplayEl = document.getElementById('find-target-display');
    var resetPhoneEl = document.getElementById('reset-phone-display');
    var helpPhoneEl = document.getElementById('help-phone-display');

    if (methodTitleEl && methodDescEl && targetDisplayEl) {
      if (runtime.recoverIsEmail) {
        methodTitleEl.textContent = '邮箱找回';
        methodDescEl.textContent = '邮箱验证码已经发送至您的邮箱';
      } else {
        methodTitleEl.textContent = '手机找回';
        methodDescEl.textContent = '短信验证码已经发送至您的手机号';
      }
      targetDisplayEl.textContent = target;
    }

    if (resetPhoneEl) {
      resetPhoneEl.textContent = runtime.recoverIsEmail
        ? '找回邮箱：' + target
        : '找回手机号：+86 ' + target;
    }

    if (helpPhoneEl) {
      var activePhone = getActiveInputPhone() || target;
      helpPhoneEl.textContent = activePhone;
    }
  }

  /**
   * 尝试获取当前页面已输入的手机号
   * @returns {string}
   */
  function getActiveInputPhone() {
    if (runtime.helpFromState === '04') {
      var el04 = document.getElementById('sms-login-phone');
      if (el04 && el04.value.trim()) return el04.value.trim();
    } else if (runtime.helpFromState === '06') {
      var el06 = document.getElementById('reg-phone');
      if (el06 && el06.value.trim()) return el06.value.trim();
    }
    return '';
  }

  /**
   * 同步全部协议勾选框的视觉状态
   */
  function updateAgreementUI() {
    document.querySelectorAll('[data-agree-checkbox]').forEach(function (btn) {
      btn.classList.toggle('checked', runtime.agreed);
      btn.setAttribute('aria-pressed', runtime.agreed ? 'true' : 'false');
    });
  }

  /**
   * 校验是否已勾选用户协议，未勾选时给出轻提示
   * @returns {boolean}
   */
  function ensureAgreed() {
    if (runtime.agreed) return true;
    global.AppCommon.showToast('请先阅读并勾选同意用户协议与隐私政策');
    return false;
  }

  /**
   * 成功登录后统一跳转到 AI 对话页（state=11）
   * @param {string} message 跳转前提示语
   */
  function completeAuthAndRedirect(message) {
    global.AppCommon.showToast(message || '登录成功，正在进入系统');
    setTimeout(function () {
      global.AppCommon.goPage('ai-chat.html', '11');
    }, 350);
  }

  /**
   * 启动 60 秒验证码倒计时
   * @param {HTMLButtonElement} btn 触发倒计时的按钮
   */
  function startCodeCountdown(btn) {
    var key = btn.getAttribute('data-code-btn');
    if (runtime.timers[key]) return;

    // 若按钮绑定了手机号输入框，先校验 11 位手机号格式
    var phoneInputId = btn.getAttribute('data-phone-input');
    if (phoneInputId) {
      var phoneInput = document.getElementById(phoneInputId);
      var phone = phoneInput ? phoneInput.value.trim() : '';
      if (!/^1\d{10}$/.test(phone)) {
        global.AppCommon.showToast('请输入正确的11位手机号');
        if (phoneInput) phoneInput.focus();
        return;
      }
    }

    var seconds = 60;
    btn.disabled = true;
    btn.classList.add('counting');
    btn.textContent = seconds + 's';
    global.AppCommon.showToast('验证码已发送，请注意查收');

    runtime.timers[key] = setInterval(function () {
      seconds -= 1;
      if (seconds <= 0) {
        clearInterval(runtime.timers[key]);
        delete runtime.timers[key];
        btn.disabled = false;
        btn.classList.remove('counting');
        btn.textContent = '获取';
      } else {
        btn.textContent = seconds + 's';
      }
    }, 1000);
  }

  /**
   * 切换密码输入框明文/密文与眼睛图标
   * @param {HTMLButtonElement} btn
   */
  function togglePasswordVisibility(btn) {
    var targetId = btn.getAttribute('data-toggle-pwd');
    var input = document.getElementById(targetId);
    if (!input) return;

    var willShow = input.type === 'password';
    input.type = willShow ? 'text' : 'password';

    var eyeOff = btn.querySelector('.icon-eye-off');
    var eyeOn = btn.querySelector('.icon-eye-on');
    if (eyeOff && eyeOn) {
      eyeOff.style.display = willShow ? 'none' : 'block';
      eyeOn.style.display = willShow ? 'block' : 'none';
    }
  }

  /**
   * 打开协议详情弹窗
   * @param {string} docKey
   */
  function openProtocolModal(docKey) {
    var doc = PROTOCOL_DOCS[docKey] || PROTOCOL_DOCS.user;
    var mask = document.getElementById('protocol-mask');
    var titleEl = document.getElementById('protocol-title');
    var contentEl = document.getElementById('protocol-content');
    if (!mask || !titleEl || !contentEl) return;

    titleEl.textContent = doc.title;
    contentEl.textContent = doc.content;
    mask.classList.add('show');
  }

  /**
   * 绑定全部页面按钮、表单和弹窗事件
   */
  function bindEvents() {
    // 1. 通用跳转按钮（data-goto）
    document.querySelectorAll('[data-goto]').forEach(function (el) {
      el.addEventListener('click', function () {
        var target = el.getAttribute('data-goto');
        // 记录进入注册页前的登录视图，方便点击返回箭头还原
        if (target === '06' && ['03', '04', '05'].indexOf(runtime.currentState) !== -1) {
          runtime.registerFromState = runtime.currentState;
        }
        renderState(target);
      });
    });

    // 2. 注册页返回按钮
    document.querySelectorAll('[data-back]').forEach(function (el) {
      el.addEventListener('click', function () {
        var fallback = el.getAttribute('data-back') || '03';
        renderState(runtime.registerFromState || fallback);
      });
    });

    // 3. 顶部关闭按钮（×）
    document.querySelectorAll('[data-action="close-auth"]').forEach(function (el) {
      el.addEventListener('click', function () {
        if (runtime.currentState !== '03') {
          renderState('03');
        } else {
          global.AppCommon.showToast('请完成登录后使用智能医疗服务');
        }
      });
    });

    // 4. 点击“收不到验证码”进入 state=10
    document.querySelectorAll('[data-goto-help]').forEach(function (el) {
      el.addEventListener('click', function () {
        runtime.helpFromState = el.getAttribute('data-goto-help') || '04';
        renderState('10');
      });
    });

    // 5. 状态 10 返回来源页
    var helpBackBtn = document.getElementById('btn-help-back');
    if (helpBackBtn) {
      helpBackBtn.addEventListener('click', function () {
        renderState(runtime.helpFromState || '04');
      });
    }

    // 6. 协议复选框切换
    document.querySelectorAll('[data-agree-checkbox]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        runtime.agreed = !runtime.agreed;
        updateAgreementUI();
      });
    });

    // 7. 协议链接点击查看详情
    document.querySelectorAll('[data-protocol]').forEach(function (link) {
      link.addEventListener('click', function () {
        openProtocolModal(link.getAttribute('data-protocol'));
      });
    });

    // 8. 协议弹窗关闭与同意
    var protocolMask = document.getElementById('protocol-mask');
    var protocolClose = document.getElementById('protocol-close');
    var protocolAgree = document.getElementById('protocol-agree');
    if (protocolClose && protocolMask) {
      protocolClose.addEventListener('click', function () {
        protocolMask.classList.remove('show');
      });
    }
    if (protocolAgree && protocolMask) {
      protocolAgree.addEventListener('click', function () {
        runtime.agreed = true;
        updateAgreementUI();
        protocolMask.classList.remove('show');
      });
    }
    if (protocolMask) {
      protocolMask.addEventListener('click', function (ev) {
        if (ev.target === protocolMask) protocolMask.classList.remove('show');
      });
    }

    // 9. 获取验证码按钮（60s 倒计时）
    document.querySelectorAll('[data-code-btn]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        startCodeCountdown(btn);
      });
    });

    // 10. 密码显隐切换按钮
    document.querySelectorAll('[data-toggle-pwd]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        togglePasswordVisibility(btn);
      });
    });

    // 11. 一键登录（state=03）
    var oneClickBtn = document.getElementById('btn-oneclick-login');
    if (oneClickBtn) {
      oneClickBtn.addEventListener('click', function () {
        if (!ensureAgreed()) return;
        completeAuthAndRedirect('本机号一键登录成功');
      });
    }

    // 12. 微信 / Apple 快速登录（state=03/04/05）
    document.querySelectorAll('[data-quick-login]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        if (!ensureAgreed()) return;
        var provider = btn.getAttribute('data-quick-login') || '第三方';
        completeAuthAndRedirect(provider + '授权登录成功');
      });
    });

    // 13. 手机验证码登录表单（state=04）
    var smsLoginForm = document.getElementById('form-sms-login');
    if (smsLoginForm) {
      smsLoginForm.addEventListener('submit', function (ev) {
        ev.preventDefault();
        var phone = document.getElementById('sms-login-phone').value.trim();
        var code = document.getElementById('sms-login-code').value.trim();

        if (!/^1\d{10}$/.test(phone)) {
          global.AppCommon.showToast('请输入正确的11位手机号');
          return;
        }
        if (!/^\d{4,6}$/.test(code)) {
          global.AppCommon.showToast('请输入4~6位短信验证码');
          return;
        }
        if (!ensureAgreed()) return;
        completeAuthAndRedirect('验证码登录成功');
      });
    }

    // 14. 账号密码登录表单（state=05）
    var pwdLoginForm = document.getElementById('form-pwd-login');
    if (pwdLoginForm) {
      pwdLoginForm.addEventListener('submit', function (ev) {
        ev.preventDefault();
        var account = document.getElementById('pwd-login-account').value.trim();
        var password = document.getElementById('pwd-login-password').value.trim();

        if (!account) {
          global.AppCommon.showToast('请输入手机号/邮箱/用户名');
          return;
        }
        if (password.length < 6) {
          global.AppCommon.showToast('请输入不少于6位的密码');
          return;
        }
        if (!ensureAgreed()) return;
        completeAuthAndRedirect('账号密码登录成功');
      });
    }

    // 15. 快速注册表单（state=06）
    var registerForm = document.getElementById('form-register');
    if (registerForm) {
      registerForm.addEventListener('submit', function (ev) {
        ev.preventDefault();
        var phone = document.getElementById('reg-phone').value.trim();
        var code = document.getElementById('reg-code').value.trim();

        if (!/^1\d{10}$/.test(phone)) {
          global.AppCommon.showToast('请输入正确的11位手机号');
          return;
        }
        if (!/^\d{4,6}$/.test(code)) {
          global.AppCommon.showToast('请输入4~6位短信验证码');
          return;
        }
        if (!ensureAgreed()) return;
        completeAuthAndRedirect('注册成功，已自动登录');
      });
    }

    // 16. 找回密码第一步：输入手机号/邮箱（state=07）
    var findPwdForm = document.getElementById('form-find-pwd');
    if (findPwdForm) {
      findPwdForm.addEventListener('submit', function (ev) {
        ev.preventDefault();
        var val = document.getElementById('find-account-input').value.trim();
        if (!val) {
          global.AppCommon.showToast('请输入手机号或邮箱');
          return;
        }
        var isEmail = val.indexOf('@') !== -1;
        var isPhone = /^1\d{10}$/.test(val);
        if (!isEmail && !isPhone) {
          global.AppCommon.showToast('请输入有效的11位手机号或邮箱');
          return;
        }
        runtime.recoverTarget = val;
        runtime.recoverIsEmail = isEmail;
        renderState('08');
      });
    }

    // 17. 找回密码第二步：验证码核验（state=08）
    var findVerifyForm = document.getElementById('form-find-verify');
    if (findVerifyForm) {
      findVerifyForm.addEventListener('submit', function (ev) {
        ev.preventDefault();
        var code = document.getElementById('find-verify-code').value.trim();
        if (!/^\d{4,6}$/.test(code)) {
          global.AppCommon.showToast('请输入4~6位验证码');
          return;
        }
        renderState('09');
      });
    }

    // 18. 修改密码第三步：确认修改（state=09）
    var resetPwdForm = document.getElementById('form-reset-pwd');
    if (resetPwdForm) {
      resetPwdForm.addEventListener('submit', function (ev) {
        ev.preventDefault();
        var newPwd = document.getElementById('reset-new-password').value.trim();
        if (newPwd.length < 6) {
          global.AppCommon.showToast('新密码长度不能少于6位');
          return;
        }
        completeAuthAndRedirect('密码修改成功，已自动登录');
      });
    }

    // 19. 更多验证方式：点击“发送短信”（state=10）
    var sendSmsBtn = document.getElementById('btn-send-sms-verify');
    var smsConfirmMask = document.getElementById('sms-confirm-mask');
    var smsConfirmCancel = document.getElementById('sms-confirm-cancel');
    var smsConfirmOk = document.getElementById('sms-confirm-ok');

    if (sendSmsBtn && smsConfirmMask) {
      sendSmsBtn.addEventListener('click', function () {
        smsConfirmMask.classList.add('show');
      });
    }
    if (smsConfirmCancel && smsConfirmMask) {
      smsConfirmCancel.addEventListener('click', function () {
        smsConfirmMask.classList.remove('show');
      });
    }
    if (smsConfirmOk && smsConfirmMask) {
      smsConfirmOk.addEventListener('click', function () {
        smsConfirmMask.classList.remove('show');
        global.AppCommon.showToast('已发送验证短信，请返回输入验证码');
        setTimeout(function () {
          renderState(runtime.helpFromState || '04');
        }, 600);
      });
    }
    if (smsConfirmMask) {
      smsConfirmMask.addEventListener('click', function (ev) {
        if (ev.target === smsConfirmMask) smsConfirmMask.classList.remove('show');
      });
    }
  }

  /**
   * 页面初始化入口
   */
  function init() {
    bindEvents();
    updateAgreementUI();

    // 读取 URL ?state=03~10 并立即渲染
    var initialState = sanitizeState(global.AppCommon.getState('03'));
    renderState(initialState);

    // 响应外层 index.html 预览器的状态切换指令
    global.AppCommon.onExternalStateChange(function (code) {
      renderState(code, true);
    });
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})(window);
