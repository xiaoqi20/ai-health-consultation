/**
 * 模块5B：我的用药与提醒设置交互脚本
 * 覆盖状态：40（我的用药列表）、41（添加用药）、42（服用频率-自定义）、43（表单时间选择）、44（用药提醒设置）
 */
(function (global) {
  'use strict';

  var STORAGE_LIST_KEY = 'miss_med_list_v1';
  var STORAGE_SETTING_KEY = 'miss_med_remind_setting_v1';

  /** 默认初始用药数据（与原型 40 完全一致） */
  var DEFAULT_MED_LIST = [
    {
      id: 'med-1',
      name: '阿司匹林',
      startDate: '2021年4月12日',
      dose: '1片',
      freq: '每天',
      customDays: '',
      period: '早餐后',
      clock: '08 : 00',
      remark: '',
      desc: '每天1次，早餐后服用'
    },
    {
      id: 'med-2',
      name: '维生素D',
      startDate: '2021年4月12日',
      dose: '1粒',
      freq: '每天',
      customDays: '',
      period: '晚餐后',
      clock: '19 : 00',
      remark: '',
      desc: '每天1次，晚餐后服用'
    },
    {
      id: 'med-3',
      name: '布洛芬',
      startDate: '2021年4月12日',
      dose: '1粒',
      freq: '每天',
      customDays: '',
      period: '早/晚餐后',
      clock: '',
      remark: '',
      desc: '每天2次，早/晚餐后服用'
    }
  ];

  /** 默认提醒设置（与原型 44 完全一致） */
  var DEFAULT_SETTING = {
    enabled: true,
    leadTime: '提前5分钟',
    sound: '铃声'
  };

  /** 可选服用时段 */
  var PERIOD_OPTIONS = ['早餐前', '早餐后', '午餐前', '午餐后', '晚餐前', '晚餐后', '睡前'];

  /** 可选提前提醒时间 */
  var LEAD_TIME_OPTIONS = ['准时提醒', '提前5分钟', '提前10分钟', '提前15分钟', '提前30分钟'];

  /** 滚轮每行高度（px） */
  var WHEEL_ITEM_HEIGHT = 44;

  /** 页面运行时状态 */
  var currentState = '40';
  var lastFormState = '41';
  var editingMedId = null;
  var isListEditMode = false;

  /** 表单草稿数据 */
  var formDraft = createEmptyDraft();

  /** 加载与持久化数据 */
  var medList = loadMedList();
  var remindSetting = loadRemindSetting();

  /** 滚轮选中索引缓存（状态 43 默认 08:39） */
  var pickerHourIndex = 8;
  var pickerMinuteIndex = 39;

  /** 常用 DOM 引用 */
  var dom = {};

  /**
   * 创建空白表单草稿对象
   */
  function createEmptyDraft() {
    return {
      name: '',
      startDate: '2021年4月12日',
      dose: '',
      freq: '每天',
      customDays: '',
      period: '早餐前',
      clock: '',
      remark: ''
    };
  }

  /**
   * 从 localStorage 读取用药列表
   */
  function loadMedList() {
    try {
      var raw = global.localStorage.getItem(STORAGE_LIST_KEY);
      if (raw) {
        var parsed = JSON.parse(raw);
        if (Array.isArray(parsed) && parsed.length > 0) {
          return parsed;
        }
      }
    } catch (e) {
      // 忽略存储读取异常
    }
    return DEFAULT_MED_LIST.map(function (item) {
      return Object.assign({}, item);
    });
  }

  /**
   * 保存用药列表到 localStorage
   */
  function saveMedList() {
    try {
      global.localStorage.setItem(STORAGE_LIST_KEY, JSON.stringify(medList));
    } catch (e) {
      // 忽略存储写入异常
    }
  }

  /**
   * 从 localStorage 读取提醒设置
   */
  function loadRemindSetting() {
    try {
      var raw = global.localStorage.getItem(STORAGE_SETTING_KEY);
      if (raw) {
        var parsed = JSON.parse(raw);
        if (parsed && typeof parsed === 'object') {
          return Object.assign({}, DEFAULT_SETTING, parsed);
        }
      }
    } catch (e) {
      // 忽略存储读取异常
    }
    return Object.assign({}, DEFAULT_SETTING);
  }

  /**
   * 保存提醒设置到 localStorage
   */
  function saveRemindSetting() {
    try {
      global.localStorage.setItem(STORAGE_SETTING_KEY, JSON.stringify(remindSetting));
    } catch (e) {
      // 忽略存储写入异常
    }
  }

  /**
   * 两位补零格式化
   * @param {number} num
   * @returns {string}
   */
  function pad2(num) {
    return num < 10 ? '0' + num : String(num);
  }

  /**
   * 缓存页面 DOM 元素引用
   */
  function cacheDom() {
    dom.viewList = document.getElementById('view-list');
    dom.viewForm = document.getElementById('view-form');
    dom.viewSetting = document.getElementById('view-setting');

    dom.listViewMain = document.getElementById('med-list-view');
    dom.cardList = document.getElementById('med-card-list');
    dom.loadMore = document.getElementById('med-load-more');
    dom.popMenu = document.getElementById('med-pop-menu');
    dom.btnMoreMenu = document.getElementById('btn-more-menu');
    dom.menuEdit = document.getElementById('menu-item-edit');
    dom.menuRemind = document.getElementById('menu-item-remind');
    dom.btnListBack = document.getElementById('btn-list-back');
    dom.btnFabAdd = document.getElementById('btn-fab-add');

    dom.formTitle = document.getElementById('med-form-title');
    dom.btnFormBack = document.getElementById('btn-form-back');
    dom.nameInput = document.getElementById('med-name-input');
    dom.dateRow = document.getElementById('med-date-row');
    dom.dateText = document.getElementById('med-date-text');
    dom.doseInput = document.getElementById('med-dose-input');
    dom.freqGroup = document.getElementById('med-freq-group');
    dom.customFreqRow = document.getElementById('med-custom-freq-row');
    dom.customDaysInput = document.getElementById('med-custom-days');
    dom.periodRow = document.getElementById('med-period-row');
    dom.periodText = document.getElementById('med-period-text');
    dom.clockRow = document.getElementById('med-clock-row');
    dom.clockText = document.getElementById('med-clock-text');
    dom.remarkInput = document.getElementById('med-remark-input');
    dom.btnFormSubmit = document.getElementById('btn-form-submit');

    dom.btnSettingBack = document.getElementById('btn-setting-back');
    dom.remindSwitch = document.getElementById('med-remind-switch');
    dom.remindLeadRow = document.getElementById('med-remind-lead-row');
    dom.remindLeadText = document.getElementById('med-remind-lead-text');
    dom.soundGroup = document.getElementById('med-sound-group');

    dom.timePickerMask = document.getElementById('med-time-picker-mask');
    dom.tpHour = document.getElementById('med-tp-hour');
    dom.tpMinute = document.getElementById('med-tp-minute');
    dom.btnTpCancel = document.getElementById('btn-tp-cancel');
    dom.btnTpOk = document.getElementById('btn-tp-ok');

    dom.datePickerMask = document.getElementById('med-date-picker-mask');
    dom.dpYear = document.getElementById('med-dp-year');
    dom.dpMonth = document.getElementById('med-dp-month');
    dom.dpDay = document.getElementById('med-dp-day');
    dom.btnDpCancel = document.getElementById('btn-dp-cancel');
    dom.btnDpOk = document.getElementById('btn-dp-ok');

    dom.actionMask = document.getElementById('med-action-mask');
    dom.actionOptions = document.getElementById('med-action-options');
    dom.btnActionCancel = document.getElementById('btn-action-cancel');
  }

  /**
   * 渲染我的用药列表卡片
   */
  function renderMedList() {
    dom.cardList.innerHTML = '';

    medList.forEach(function (item) {
      var card = document.createElement('div');
      card.className = 'med-card';
      card.setAttribute('data-id', item.id);

      var info = document.createElement('div');
      info.className = 'med-card-info';

      var nameEl = document.createElement('div');
      nameEl.className = 'med-card-name';
      nameEl.textContent = item.name;

      var descEl = document.createElement('div');
      descEl.className = 'med-card-desc';
      descEl.textContent = item.desc;

      info.appendChild(nameEl);
      info.appendChild(descEl);
      card.appendChild(info);

      var actions = document.createElement('div');
      actions.className = 'med-card-actions';

      var editBtn = document.createElement('button');
      editBtn.type = 'button';
      editBtn.className = 'med-card-action-btn primary';
      editBtn.textContent = '编辑';
      editBtn.addEventListener('click', function (ev) {
        ev.stopPropagation();
        openEditForm(item.id);
      });

      var delBtn = document.createElement('button');
      delBtn.type = 'button';
      delBtn.className = 'med-card-action-btn danger';
      delBtn.textContent = '删除';
      delBtn.addEventListener('click', function (ev) {
        ev.stopPropagation();
        deleteMedication(item.id);
      });

      actions.appendChild(editBtn);
      actions.appendChild(delBtn);
      card.appendChild(actions);

      // 非编辑态点击卡片弹出轻提示；编辑态点击卡片直接打开编辑页
      card.addEventListener('click', function () {
        if (isListEditMode) {
          openEditForm(item.id);
        } else {
          var detail = item.name + ' · ' + item.desc;
          if (item.dose) {
            detail += '（' + item.dose + '）';
          }
          AppCommon.showToast(detail);
        }
      });

      dom.cardList.appendChild(card);
    });

    if (isListEditMode) {
      dom.listViewMain.classList.add('is-editing');
    } else {
      dom.listViewMain.classList.remove('is-editing');
    }
  }

  /**
   * 删除指定药物记录
   * @param {string} id
   */
  function deleteMedication(id) {
    medList = medList.filter(function (item) {
      return item.id !== id;
    });
    saveMedList();
    renderMedList();
    AppCommon.showToast('已删除该用药记录');
  }

  /**
   * 打开新增用药表单
   */
  function openCreateForm() {
    editingMedId = null;
    formDraft = createEmptyDraft();
    syncFormDomFromDraft();
    renderState('41');
  }

  /**
   * 打开编辑已有用药表单
   * @param {string} id
   */
  function openEditForm(id) {
    var target = medList.find(function (item) {
      return item.id === id;
    });
    if (!target) return;

    editingMedId = target.id;
    formDraft = {
      name: target.name || '',
      startDate: target.startDate || '2021年4月12日',
      dose: target.dose || '',
      freq: target.freq || '每天',
      customDays: target.customDays || '',
      period: target.period || '早餐前',
      clock: target.clock || '',
      remark: target.remark || ''
    };
    syncFormDomFromDraft();
    renderState(formDraft.freq === '自定义' ? '42' : '41');
  }

  /**
   * 将草稿数据同步到表单 DOM 控件
   */
  function syncFormDomFromDraft() {
    dom.formTitle.textContent = editingMedId ? '编辑用药' : '添加用药';
    dom.nameInput.value = formDraft.name;
    dom.dateText.textContent = formDraft.startDate;
    dom.doseInput.value = formDraft.dose;
    dom.customDaysInput.value = formDraft.customDays;
    dom.periodText.textContent = formDraft.period;
    dom.clockText.textContent = formDraft.clock || '-- : --';
    dom.remarkInput.value = formDraft.remark;

    var btns = dom.freqGroup.querySelectorAll('.med-pill-btn');
    btns.forEach(function (btn) {
      var isMatch = btn.getAttribute('data-freq') === formDraft.freq;
      btn.classList.toggle('active', isMatch);
    });

    dom.customFreqRow.classList.toggle('show', formDraft.freq === '自定义');
  }

  /**
   * 从表单输入实时回写到草稿对象
   */
  function syncDraftFromInputs() {
    formDraft.name = dom.nameInput.value.trim();
    formDraft.dose = dom.doseInput.value.trim();
    formDraft.customDays = dom.customDaysInput.value.trim();
    formDraft.remark = dom.remarkInput.value.trim();
  }

  /**
   * 根据表单字段拼接列表卡片副标题文案
   * @param {Object} draft
   * @returns {string}
   */
  function buildDescText(draft) {
    var freqText = '';
    if (draft.freq === '自定义') {
      var days = parseInt(draft.customDays, 10) || 1;
      freqText = '每' + days + '天1次';
    } else {
      freqText = draft.freq + '1次';
    }
    var periodPart = draft.period ? draft.period + '服用' : '按时服用';
    if (draft.clock) {
      return freqText + '，' + periodPart + '（' + draft.clock.replace(/\s+/g, '') + '）';
    }
    return freqText + '，' + periodPart;
  }

  /**
   * 提交保存新增或编辑用药
   */
  function handleFormSubmit() {
    syncDraftFromInputs();

    if (!formDraft.name) {
      AppCommon.showToast('请输入药物名称');
      dom.nameInput.focus();
      return;
    }

    if (formDraft.freq === '自定义') {
      var daysVal = parseInt(formDraft.customDays, 10);
      if (!daysVal || daysVal < 1) {
        AppCommon.showToast('请输入自定义服用天数');
        dom.customDaysInput.focus();
        return;
      }
      formDraft.customDays = String(daysVal);
    }

    var record = {
      id: editingMedId || 'med-' + Date.now(),
      name: formDraft.name,
      startDate: formDraft.startDate,
      dose: formDraft.dose,
      freq: formDraft.freq,
      customDays: formDraft.customDays,
      period: formDraft.period,
      clock: formDraft.clock,
      remark: formDraft.remark,
      desc: buildDescText(formDraft)
    };

    if (editingMedId) {
      medList = medList.map(function (item) {
        return item.id === editingMedId ? record : item;
      });
      AppCommon.showToast('已更新用药信息');
    } else {
      medList.unshift(record);
      AppCommon.showToast('已添加用药');
    }

    saveMedList();
    editingMedId = null;
    isListEditMode = false;
    renderMedList();
    renderState('40', { keepMenuClosed: true });
  }

  /**
   * 渲染用药提醒设置页（状态 44）
   */
  function renderRemindSetting() {
    dom.remindSwitch.classList.toggle('checked', Boolean(remindSetting.enabled));
    dom.remindSwitch.setAttribute('aria-checked', String(Boolean(remindSetting.enabled)));
    dom.remindLeadText.textContent = remindSetting.leadTime;

    var soundBtns = dom.soundGroup.querySelectorAll('.med-sound-btn');
    soundBtns.forEach(function (btn) {
      var isMatch = btn.getAttribute('data-sound') === remindSetting.sound;
      btn.classList.toggle('active', isMatch);
    });
  }

  /**
   * 初始化时间选择滚轮选项（00-23 时，00-59 分）
   */
  function initTimeWheelColumns() {
    buildWheelColumn(dom.tpHour, 0, 23, function (val) {
      return pad2(val);
    }, function (idx) {
      pickerHourIndex = idx;
    });

    buildWheelColumn(dom.tpMinute, 0, 59, function (val) {
      return pad2(val);
    }, function (idx) {
      pickerMinuteIndex = idx;
    });
  }

  /**
   * 构建单个滚轮列并绑定滚动吸附高亮逻辑
   * @param {HTMLElement} colEl 列容器
   * @param {number} min 起始值
   * @param {number} max 结束值
   * @param {Function} formatter 文本格式化函数
   * @param {Function} onSelectChange 中心索引变更回调
   */
  function buildWheelColumn(colEl, min, max, formatter, onSelectChange) {
    colEl.innerHTML = '';
    var total = max - min + 1;

    for (var i = 0; i < total; i++) {
      var opt = document.createElement('div');
      opt.className = 'med-tp-opt';
      opt.textContent = formatter(min + i);
      opt.setAttribute('data-idx', String(i));
      (function (targetIdx) {
        opt.addEventListener('click', function () {
          scrollWheelToIndex(colEl, targetIdx, true);
          onSelectChange(targetIdx);
        });
      })(i);
      colEl.appendChild(opt);
    }

    var rafId = null;
    colEl.addEventListener('scroll', function () {
      if (rafId) {
        global.cancelAnimationFrame(rafId);
      }
      rafId = global.requestAnimationFrame(function () {
        var idx = Math.round(colEl.scrollTop / WHEEL_ITEM_HEIGHT);
        if (idx < 0) idx = 0;
        if (idx >= total) idx = total - 1;
        updateWheelVisual(colEl, idx);
        onSelectChange(idx);
      });
    });
  }

  /**
   * 滚动滚轮列到指定索引并刷新层次高亮
   * @param {HTMLElement} colEl
   * @param {number} index
   * @param {boolean} smooth
   */
  function scrollWheelToIndex(colEl, index, smooth) {
    var top = index * WHEEL_ITEM_HEIGHT;
    if (smooth && colEl.scrollTo) {
      colEl.scrollTo({ top: top, behavior: 'smooth' });
    } else {
      colEl.scrollTop = top;
    }
    updateWheelVisual(colEl, index);
  }

  /**
   * 更新滚轮各行渐隐视觉样式（中心行黑色、邻近浅灰、外围极浅灰）
   * @param {HTMLElement} colEl
   * @param {number} centerIdx
   */
  function updateWheelVisual(colEl, centerIdx) {
    var opts = colEl.children;
    for (var i = 0; i < opts.length; i++) {
      var diff = Math.abs(i - centerIdx);
      opts[i].classList.remove('is-center', 'is-near');
      if (diff === 0) {
        opts[i].classList.add('is-center');
      } else if (diff === 1) {
        opts[i].classList.add('is-near');
      }
    }
  }

  /**
   * 打开表单时间选择滚轮弹窗（state=43）
   */
  function openTimePickerModal() {
    // 若表单已有选定时间则回显该时间，否则默认 08:39（与原型 43 一致）
    if (formDraft.clock && /^\d{2}\s*:\s*\d{2}$/.test(formDraft.clock)) {
      var parts = formDraft.clock.split(':');
      pickerHourIndex = Math.min(23, Math.max(0, parseInt(parts[0], 10) || 0));
      pickerMinuteIndex = Math.min(59, Math.max(0, parseInt(parts[1], 10) || 0));
    } else {
      pickerHourIndex = 8;
      pickerMinuteIndex = 39;
    }

    dom.timePickerMask.classList.add('show');
    // 需在弹窗可见后设置 scrollTop，确保浏览器已计算滚动尺寸
    global.requestAnimationFrame(function () {
      scrollWheelToIndex(dom.tpHour, pickerHourIndex, false);
      scrollWheelToIndex(dom.tpMinute, pickerMinuteIndex, false);
    });
  }

  /**
   * 初始化辅助日期选择滚轮（点击用药开始日期行时弹出）
   */
  function openDatePickerModal() {
    var match = formDraft.startDate.match(/(\d{4})年(\d{1,2})月(\d{1,2})日/);
    var selYear = match ? parseInt(match[1], 10) : 2021;
    var selMonth = match ? parseInt(match[2], 10) : 4;
    var selDay = match ? parseInt(match[3], 10) : 12;

    var startYear = 2020;
    var endYear = 2030;
    var yIdx = Math.min(endYear - startYear, Math.max(0, selYear - startYear));
    var mIdx = Math.min(11, Math.max(0, selMonth - 1));
    var dIdx = Math.min(30, Math.max(0, selDay - 1));

    fillCommonPickerCol(dom.dpYear, startYear, endYear, '年', yIdx, function (idx) {
      yIdx = idx;
    });
    fillCommonPickerCol(dom.dpMonth, 1, 12, '月', mIdx, function (idx) {
      mIdx = idx;
    });
    fillCommonPickerCol(dom.dpDay, 1, 31, '日', dIdx, function (idx) {
      dIdx = idx;
    });

    dom.datePickerMask.classList.add('show');
    global.requestAnimationFrame(function () {
      dom.dpYear.scrollTop = yIdx * 40;
      dom.dpMonth.scrollTop = mIdx * 40;
      dom.dpDay.scrollTop = dIdx * 40;
    });

    dom.btnDpOk.onclick = function () {
      var year = startYear + yIdx;
      var month = 1 + mIdx;
      var maxDay = new Date(year, month, 0).getDate();
      var day = Math.min(maxDay, 1 + dIdx);
      formDraft.startDate = year + '年' + month + '月' + day + '日';
      dom.dateText.textContent = formDraft.startDate;
      dom.datePickerMask.classList.remove('show');
    };
  }

  /**
   * 填充通用日期滚轮列（复刻 common.css 的 .picker-col 40px 高度）
   */
  function fillCommonPickerCol(colEl, min, max, suffix, initIdx, onChange) {
    colEl.innerHTML = '';
    var total = max - min + 1;
    for (var i = 0; i < total; i++) {
      var opt = document.createElement('div');
      opt.className = 'picker-opt' + (i === initIdx ? ' active' : '');
      opt.textContent = (min + i) + suffix;
      (function (idx) {
        opt.addEventListener('click', function () {
          colEl.scrollTo({ top: idx * 40, behavior: 'smooth' });
          setCommonColActive(colEl, idx);
          onChange(idx);
        });
      })(i);
      colEl.appendChild(opt);
    }

    colEl.onscroll = function () {
      var idx = Math.round(colEl.scrollTop / 40);
      if (idx < 0) idx = 0;
      if (idx >= total) idx = total - 1;
      setCommonColActive(colEl, idx);
      onChange(idx);
    };
  }

  function setCommonColActive(colEl, activeIdx) {
    var children = colEl.children;
    for (var i = 0; i < children.length; i++) {
      children[i].classList.toggle('active', i === activeIdx);
    }
  }

  /**
   * 打开底部 Action Sheet 选项列表
   * @param {string[]} options 选项文本数组
   * @param {string} currentValue 当前选中项
   * @param {Function} onPick 选择回调
   */
  function openActionSheet(options, currentValue, onPick) {
    dom.actionOptions.innerHTML = '';
    options.forEach(function (label) {
      var btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'action-sheet-item' + (label === currentValue ? ' primary' : '');
      btn.textContent = label;
      btn.addEventListener('click', function () {
        dom.actionMask.classList.remove('show');
        onPick(label);
      });
      dom.actionOptions.appendChild(btn);
    });
    dom.actionMask.classList.add('show');
  }

  /**
   * 隐藏全部底部弹窗遮罩
   */
  function hideAllModals() {
    dom.timePickerMask.classList.remove('show');
    dom.datePickerMask.classList.remove('show');
    dom.actionMask.classList.remove('show');
  }

  /**
   * 核心状态切换渲染函数，覆盖 state=40..44
   * @param {string|number} rawState 目标状态码
   * @param {Object} [options] 附加控制项：{ keepMenuClosed: boolean }
   */
  function renderState(rawState, options) {
    var code = AppCommon.normalizeState(rawState);
    if (['40', '41', '42', '43', '44'].indexOf(code) === -1) {
      code = '40';
    }

    currentState = code;
    var opts = options || {};

    dom.viewList.classList.remove('active');
    dom.viewForm.classList.remove('active');
    dom.viewSetting.classList.remove('active');
    hideAllModals();

    if (code === '40') {
      dom.viewList.classList.add('active');
      isListEditMode = false;
      renderMedList();
      // 原型 40 中右上角弹出菜单默认为展开态；仅当表单提交返回等场景传入 keepMenuClosed 时收起
      if (opts.keepMenuClosed) {
        dom.popMenu.classList.remove('show');
      } else {
        dom.popMenu.classList.add('show');
      }
    } else if (code === '41') {
      lastFormState = '41';
      if (formDraft.freq === '自定义') {
        formDraft.freq = '每天';
      }
      syncFormDomFromDraft();
      dom.viewForm.classList.add('active');
    } else if (code === '42') {
      lastFormState = '42';
      formDraft.freq = '自定义';
      syncFormDomFromDraft();
      dom.viewForm.classList.add('active');
    } else if (code === '43') {
      syncFormDomFromDraft();
      dom.viewForm.classList.add('active');
      openTimePickerModal();
    } else if (code === '44') {
      renderRemindSetting();
      dom.viewSetting.classList.add('active');
    }

    AppCommon.notifyParentState(code);
  }

  /**
   * 绑定全部页面交互事件
   */
  function bindEvents() {
    // 1. 我的用药列表（state=40）
    dom.btnListBack.addEventListener('click', function () {
      AppCommon.goPage('mine.html', '19');
    });

    dom.btnMoreMenu.addEventListener('click', function (ev) {
      ev.stopPropagation();
      if (isListEditMode) {
        isListEditMode = false;
        renderMedList();
        AppCommon.showToast('已退出编辑模式');
        return;
      }
      dom.popMenu.classList.toggle('show');
    });

    dom.popMenu.addEventListener('click', function (ev) {
      ev.stopPropagation();
    });

    // 点击菜单外空白区域关闭弹出菜单
    document.addEventListener('click', function () {
      if (dom.popMenu.classList.contains('show')) {
        dom.popMenu.classList.remove('show');
      }
    });

    dom.menuEdit.addEventListener('click', function () {
      dom.popMenu.classList.remove('show');
      if (medList.length === 0) {
        AppCommon.showToast('暂无可编辑的用药记录');
        return;
      }
      isListEditMode = true;
      renderMedList();
      AppCommon.showToast('请点击药物卡片进行编辑');
    });

    dom.menuRemind.addEventListener('click', function () {
      dom.popMenu.classList.remove('show');
      renderState('44');
    });

    dom.loadMore.addEventListener('click', function () {
      AppCommon.showToast('已展示全部用药记录');
    });

    dom.btnFabAdd.addEventListener('click', function () {
      dom.popMenu.classList.remove('show');
      openCreateForm();
    });

    // 2. 添加/编辑用药表单（state=41 / 42）
    dom.btnFormBack.addEventListener('click', function () {
      editingMedId = null;
      renderState('40', { keepMenuClosed: true });
    });

    dom.nameInput.addEventListener('input', syncDraftFromInputs);
    dom.doseInput.addEventListener('input', syncDraftFromInputs);
    dom.customDaysInput.addEventListener('input', syncDraftFromInputs);
    dom.remarkInput.addEventListener('input', syncDraftFromInputs);

    dom.dateRow.addEventListener('click', function () {
      openDatePickerModal();
    });

    // 服用频率切换：选“自定义”切到 state=42，其余切回 state=41
    dom.freqGroup.addEventListener('click', function (ev) {
      var btn = ev.target.closest('.med-pill-btn');
      if (!btn) return;
      syncDraftFromInputs();
      var freq = btn.getAttribute('data-freq');
      formDraft.freq = freq;
      renderState(freq === '自定义' ? '42' : '41');
    });

    dom.periodRow.addEventListener('click', function () {
      openActionSheet(PERIOD_OPTIONS, formDraft.period, function (picked) {
        formDraft.period = picked;
        dom.periodText.textContent = picked;
      });
    });

    // 点击“-- : --”时间行切到 state=43 滚轮弹窗
    dom.clockRow.addEventListener('click', function () {
      syncDraftFromInputs();
      lastFormState = formDraft.freq === '自定义' ? '42' : '41';
      renderState('43');
    });

    dom.btnFormSubmit.addEventListener('click', handleFormSubmit);

    // 3. 时间选择滚轮弹窗（state=43）
    dom.btnTpCancel.addEventListener('click', function () {
      renderState(lastFormState || '41');
    });

    dom.btnTpOk.addEventListener('click', function () {
      formDraft.clock = pad2(pickerHourIndex) + ' : ' + pad2(pickerMinuteIndex);
      dom.clockText.textContent = formDraft.clock;
      renderState(lastFormState || '41');
    });

    dom.timePickerMask.addEventListener('click', function (ev) {
      if (ev.target === dom.timePickerMask) {
        renderState(lastFormState || '41');
      }
    });

    // 4. 辅助日期弹窗与底部选项弹窗
    dom.btnDpCancel.addEventListener('click', function () {
      dom.datePickerMask.classList.remove('show');
    });
    dom.datePickerMask.addEventListener('click', function (ev) {
      if (ev.target === dom.datePickerMask) {
        dom.datePickerMask.classList.remove('show');
      }
    });

    dom.btnActionCancel.addEventListener('click', function () {
      dom.actionMask.classList.remove('show');
    });
    dom.actionMask.addEventListener('click', function (ev) {
      if (ev.target === dom.actionMask) {
        dom.actionMask.classList.remove('show');
      }
    });

    // 5. 用药提醒设置（state=44）
    dom.btnSettingBack.addEventListener('click', function () {
      saveRemindSetting();
      AppCommon.showToast('提醒设置已保存');
      renderState('40', { keepMenuClosed: true });
    });

    dom.remindSwitch.addEventListener('click', function () {
      remindSetting.enabled = !remindSetting.enabled;
      saveRemindSetting();
      renderRemindSetting();
      AppCommon.showToast(remindSetting.enabled ? '已开启用药提醒' : '已关闭用药提醒');
    });

    dom.remindLeadRow.addEventListener('click', function () {
      openActionSheet(LEAD_TIME_OPTIONS, remindSetting.leadTime, function (picked) {
        remindSetting.leadTime = picked;
        saveRemindSetting();
        renderRemindSetting();
        AppCommon.showToast('已保存提醒时间');
      });
    });

    dom.soundGroup.addEventListener('click', function (ev) {
      var btn = ev.target.closest('.med-sound-btn');
      if (!btn) return;
      remindSetting.sound = btn.getAttribute('data-sound');
      saveRemindSetting();
      renderRemindSetting();
      AppCommon.showToast('已设置：' + remindSetting.sound);
    });
  }

  /**
   * 页面初始化入口
   */
  function init() {
    cacheDom();
    initTimeWheelColumns();
    bindEvents();

    // 监听外层预览壳发来的状态切换消息
    AppCommon.onExternalStateChange(function (code) {
      renderState(code);
    });

    // 读取 URL ?state= 参数直达目标原型状态
    var initialState = AppCommon.getState('40');
    renderState(initialState);
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})(window);
