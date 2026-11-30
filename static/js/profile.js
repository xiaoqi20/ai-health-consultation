/**
 * 模块4：健康档案、基本信息编辑与慢性病史交互逻辑
 * 覆盖状态：22 ~ 31
 */
(function (global) {
  'use strict';

  var AppCommon = global.AppCommon;

  // 支持的状态白名单
  var VALID_STATES = ['22', '23', '24', '25', '26', '27', '28', '29', '30', '31'];

  // 默认健康档案数据（与原型图初始展示 1:1 一致）
  var profileData = {
    basic: {
      name: '章小雨',
      gender: '男',
      age: 35,
      bloodType: 'A型',
      height: '175cm',
      weight: '75.8kg'
    },
    allergies: ['青霉素', '花粉', '海鲜'],
    chronic: [
      { id: 1, year: '2022年', name: '高血压' },
      { id: 2, year: '2021年', name: '轻度脂肪肝' }
    ],
    family: [
      { relation: '父亲', diseases: '高血压、糖尿病' },
      { relation: '母亲', diseases: '高血压' }
    ]
  };

  // 运行时交互状态
  var currentState = '22';
  var pendingDeleteAllergyIdx = null;
  var swipedChronicIdx = 0; // state=30 默认展开第 1 条
  var editingChronicIdx = null; // null 表示新增，非 null 表示正在编辑的索引
  var formYear = '2022年';
  var hudTimer = null;

  // 当前激活的弹窗上下文
  var activePicker = null; // { type, options, value, onConfirm }
  var activeInputDialog = null; // { type, onConfirm }

  // DOM 缓存
  var dom = {};

  /**
   * 缓存常用 DOM 节点
   */
  function cacheDom() {
    dom.navTitle = document.getElementById('navTitle');
    dom.btnBack = document.getElementById('btnBack');

    dom.viewOverview = document.getElementById('viewOverview');
    dom.viewBasicInfo = document.getElementById('viewBasicInfo');
    dom.viewAllergy = document.getElementById('viewAllergy');
    dom.viewChronic = document.getElementById('viewChronic');
    dom.viewChronicForm = document.getElementById('viewChronicForm');

    dom.overviewBasicGrid = document.getElementById('overviewBasicGrid');
    dom.overviewAllergyTags = document.getElementById('overviewAllergyTags');
    dom.overviewChronicList = document.getElementById('overviewChronicList');
    dom.overviewFamilyList = document.getElementById('overviewFamilyList');

    dom.basicDetailList = document.getElementById('basicDetailList');
    dom.allergyEditTags = document.getElementById('allergyEditTags');
    dom.chronicSwipeList = document.getElementById('chronicSwipeList');

    dom.chronicTimeRow = document.getElementById('chronicTimeRow');
    dom.chronicYearText = document.getElementById('chronicYearText');
    dom.chronicNameInput = document.getElementById('chronicNameInput');
    dom.chronicCharCount = document.getElementById('chronicCharCount');

    dom.footerActionBar = document.getElementById('footerActionBar');
    dom.btnFooterPrimary = document.getElementById('btnFooterPrimary');

    dom.pickerMask = document.getElementById('pickerMask');
    dom.pickerTitle = document.getElementById('pickerTitle');
    dom.pickerCol = document.getElementById('pickerCol');
    dom.pickerCancel = document.getElementById('pickerCancel');
    dom.pickerConfirm = document.getElementById('pickerConfirm');

    dom.inputDialogMask = document.getElementById('inputDialogMask');
    dom.inputDialogTitle = document.getElementById('inputDialogTitle');
    dom.inputDialogField = document.getElementById('inputDialogField');
    dom.inputDialogCancel = document.getElementById('inputDialogCancel');
    dom.inputDialogConfirm = document.getElementById('inputDialogConfirm');

    dom.confirmDialogMask = document.getElementById('confirmDialogMask');
    dom.confirmDialogCancel = document.getElementById('confirmDialogCancel');
    dom.confirmDialogOk = document.getElementById('confirmDialogOk');

    dom.centerStatusHud = document.getElementById('centerStatusHud');
  }

  /**
   * 规范化状态码，若不在 22~31 范围内则回退至 22
   * @param {string|number} code
   * @returns {string}
   */
  function normalizeValidState(code) {
    var normalized = AppCommon.normalizeState(code);
    return VALID_STATES.indexOf(normalized) !== -1 ? normalized : '22';
  }

  /**
   * 创建带文本的简单 DOM 元素
   * @param {string} tag 标签名
   * @param {string} className 类名
   * @param {string} text 文本内容
   * @returns {HTMLElement}
   */
  function createEl(tag, className, text) {
    var el = document.createElement(tag);
    if (className) el.className = className;
    if (text !== undefined && text !== null) el.textContent = text;
    return el;
  }

  /**
   * 渲染右侧灰色向右箭头 SVG
   * @returns {SVGElement}
   */
  function createChevronSvg() {
    var span = document.createElement('span');
    span.className = 'archive-arrow';
    span.innerHTML =
      '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" aria-hidden="true">' +
        '<path d="M9 6L15 12L9 18" stroke="#C9CDD4" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" />' +
      '</svg>';
    return span;
  }

  /**
   * 显示居中深色状态提示块（对应原图 30“已删除”、原图 31“添加成功”）
   * @param {string} text 提示文案
   * @param {Object} [options] { withCheck: boolean, duration: number }
   */
  function showCenterHud(text, options) {
    var opts = options || {};
    clearTimeout(hudTimer);

    var html = '';
    if (opts.withCheck) {
      html +=
        '<svg width="30" height="30" viewBox="0 0 32 32" fill="none" aria-hidden="true">' +
          '<circle cx="16" cy="16" r="13.5" stroke="#FFFFFF" stroke-width="1.8" />' +
          '<path d="M10.5 16.5L14.2 20.2L21.5 12.5" stroke="#FFFFFF" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />' +
        '</svg>';
    }
    html += '<span class="center-status-hud-text"></span>';

    dom.centerStatusHud.innerHTML = html;
    dom.centerStatusHud.querySelector('.center-status-hud-text').textContent = text;
    dom.centerStatusHud.classList.add('show');

    if (opts.duration && opts.duration > 0) {
      hudTimer = setTimeout(function () {
        dom.centerStatusHud.classList.remove('show');
      }, opts.duration);
    }
  }

  /**
   * 隐藏居中深色状态提示块
   */
  function hideCenterHud() {
    clearTimeout(hudTimer);
    dom.centerStatusHud.classList.remove('show');
  }

  // ==================== 各区块数据渲染 ====================

  /**
   * 渲染 state=22 健康档案总览数据
   */
  function renderOverview() {
    // 1. 基本信息网格（严格按原型顺序：姓名、性别、年龄、血型、身高、体重）
    var b = profileData.basic;
    var basicItems = [
      { label: '姓名', value: b.name },
      { label: '性别', value: b.gender },
      { label: '年龄', value: b.age + '岁' },
      { label: '血型', value: b.bloodType },
      { label: '身高', value: b.height },
      { label: '体重', value: b.weight }
    ];
    dom.overviewBasicGrid.innerHTML = '';
    basicItems.forEach(function (item) {
      var cell = createEl('div', 'basic-cell');
      cell.appendChild(createEl('div', 'basic-cell-label', item.label));
      cell.appendChild(createEl('div', 'basic-cell-value', item.value));
      dom.overviewBasicGrid.appendChild(cell);
    });

    // 2. 过敏史淡黄胶囊
    dom.overviewAllergyTags.innerHTML = '';
    if (profileData.allergies.length === 0) {
      dom.overviewAllergyTags.appendChild(createEl('span', 'allergy-empty-tip', '暂无过敏史'));
    } else {
      profileData.allergies.forEach(function (tag) {
        dom.overviewAllergyTags.appendChild(createEl('span', 'allergy-pill', tag));
      });
    }

    // 3. 慢性病史列表
    dom.overviewChronicList.innerHTML = '';
    if (profileData.chronic.length === 0) {
      dom.overviewChronicList.appendChild(createEl('div', 'allergy-empty-tip', '暂无慢性病史'));
    } else {
      profileData.chronic.forEach(function (item) {
        var block = createEl('div', 'history-item');
        block.appendChild(createEl('div', 'history-item-sub', item.year + '确诊'));
        block.appendChild(createEl('div', 'history-item-main', item.name));
        dom.overviewChronicList.appendChild(block);
      });
    }

    // 4. 家族病史列表
    dom.overviewFamilyList.innerHTML = '';
    profileData.family.forEach(function (item) {
      var block = createEl('div', 'history-item');
      block.appendChild(createEl('div', 'history-item-sub', item.relation));
      block.appendChild(createEl('div', 'history-item-main', item.diseases));
      dom.overviewFamilyList.appendChild(block);
    });
  }

  /**
   * 渲染 state=23 基本信息列表
   */
  function renderBasicDetail() {
    var b = profileData.basic;
    var rows = [
      { key: 'name', label: '姓名', value: b.name },
      { key: 'gender', label: '性别', value: b.gender },
      { key: 'bloodType', label: '血型', value: b.bloodType },
      { key: 'height', label: '身高', value: b.height },
      { key: 'weight', label: '体重', value: b.weight }
    ];

    dom.basicDetailList.innerHTML = '';
    rows.forEach(function (row) {
      var rowEl = createEl('div', 'basic-row');
      rowEl.setAttribute('role', 'button');
      rowEl.setAttribute('tabindex', '0');
      rowEl.dataset.field = row.key;

      rowEl.appendChild(createEl('span', 'basic-row-label', row.label));

      var rightEl = createEl('div', 'basic-row-right');
      rightEl.appendChild(createEl('span', 'basic-row-val', row.value));
      rightEl.appendChild(createChevronSvg());
      rowEl.appendChild(rightEl);

      rowEl.addEventListener('click', function () {
        handleBasicRowClick(row.key);
      });

      dom.basicDetailList.appendChild(rowEl);
    });
  }

  /**
   * 渲染 state=26 过敏史管理页标签
   */
  function renderAllergyList() {
    dom.allergyEditTags.innerHTML = '';
    if (profileData.allergies.length === 0) {
      dom.allergyEditTags.appendChild(createEl('span', 'allergy-empty-tip', '暂无过敏史，点击下方按钮添加'));
      return;
    }

    profileData.allergies.forEach(function (tag, idx) {
      var pill = createEl('span', 'allergy-edit-pill');
      pill.appendChild(createEl('span', '', tag));

      var closeBtn = document.createElement('button');
      closeBtn.type = 'button';
      closeBtn.className = 'allergy-pill-close';
      closeBtn.setAttribute('aria-label', '删除' + tag);
      closeBtn.innerHTML =
        '<svg width="13" height="13" viewBox="0 0 16 16" fill="none" aria-hidden="true">' +
          '<path d="M4 4L12 12M12 4L4 12" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" />' +
        '</svg>';

      pill.addEventListener('click', function () {
        pendingDeleteAllergyIdx = idx;
        renderState('27');
      });

      pill.appendChild(closeBtn);
      dom.allergyEditTags.appendChild(pill);
    });
  }

  /**
   * 渲染 state=29 / 30 慢性病史左滑操作列表
   * @param {boolean} isSwipeState 是否处于 state=30 展开态
   */
  function renderChronicList(isSwipeState) {
    dom.chronicSwipeList.innerHTML = '';

    if (profileData.chronic.length === 0) {
      var emptyWrap = createEl('div', 'load-more', '暂无慢性病史，点击下方按钮添加');
      dom.chronicSwipeList.appendChild(emptyWrap);
      return;
    }

    profileData.chronic.forEach(function (item, idx) {
      var rowWrap = createEl('div', 'chronic-swipe-item');
      if (isSwipeState && idx === swipedChronicIdx) {
        rowWrap.classList.add('swiped');
      }

      // 底层右侧操作按钮组（编辑 / 删除）
      var actions = createEl('div', 'chronic-swipe-actions');
      var editBtn = createEl('button', 'chronic-action-btn edit', '编辑');
      editBtn.type = 'button';
      editBtn.addEventListener('click', function (ev) {
        ev.stopPropagation();
        hideCenterHud();
        editingChronicIdx = idx;
        formYear = item.year;
        dom.chronicYearText.textContent = item.year;
        dom.chronicNameInput.value = item.name;
        updateChronicCharCount();
        renderState('31', { isInteractiveEdit: true });
      });

      var delBtn = createEl('button', 'chronic-action-btn delete', '删除');
      delBtn.type = 'button';
      delBtn.addEventListener('click', function (ev) {
        ev.stopPropagation();
        profileData.chronic.splice(idx, 1);
        swipedChronicIdx = 0;
        renderOverview();
        showCenterHud('已删除', { withCheck: false, duration: 900 });
        setTimeout(function () {
          renderState('29');
        }, 650);
      });

      actions.appendChild(editBtn);
      actions.appendChild(delBtn);

      // 顶层滑块内容
      var content = createEl('div', 'chronic-swipe-content');
      content.appendChild(createEl('span', 'chronic-row-year', item.year));
      content.appendChild(createEl('span', 'chronic-row-name', item.name));

      // 支持左滑手势或点击展开/收起
      bindChronicSwipeEvents(rowWrap, content, idx);

      rowWrap.appendChild(actions);
      rowWrap.appendChild(content);
      dom.chronicSwipeList.appendChild(rowWrap);
    });
  }

  /**
   * 为慢性病史条目绑定横向滑动手势与点击展开交互
   * @param {HTMLElement} rowWrap
   * @param {HTMLElement} content
   * @param {number} idx
   */
  function bindChronicSwipeEvents(rowWrap, content, idx) {
    var startX = 0;
    var moved = false;
    var pointerDown = false;

    content.addEventListener('pointerdown', function (ev) {
      startX = ev.clientX;
      moved = false;
      pointerDown = true;
    });

    content.addEventListener('pointermove', function (ev) {
      if (!pointerDown) return;
      var deltaX = ev.clientX - startX;
      if (Math.abs(deltaX) > 10) {
        moved = true;
      }
      if (deltaX < -32) {
        pointerDown = false;
        swipedChronicIdx = idx;
        renderState('30', { fromSwipe: true });
      } else if (deltaX > 32 && rowWrap.classList.contains('swiped')) {
        pointerDown = false;
        renderState('29');
      }
    });

    content.addEventListener('pointerup', function () {
      pointerDown = false;
    });

    content.addEventListener('click', function () {
      if (moved) return;
      hideCenterHud();
      if (currentState === '30' && swipedChronicIdx === idx) {
        renderState('29');
      } else {
        swipedChronicIdx = idx;
        renderState('30', { fromSwipe: true });
      }
    });
  }

  // ==================== 滚轮选择器逻辑 ====================

  /**
   * 打开底部滚轮选择器
   * @param {Object} config { title, options, value, onConfirm }
   */
  function openPicker(config) {
    activePicker = config;
    dom.pickerTitle.textContent = config.title || '';
    dom.pickerCol.innerHTML = '';

    var selectedIdx = config.options.indexOf(config.value);
    if (selectedIdx < 0) selectedIdx = 0;

    config.options.forEach(function (optText, idx) {
      var optEl = createEl('div', 'picker-opt profile-picker-opt', optText);
      if (idx === selectedIdx) {
        optEl.classList.add('active');
      }
      optEl.addEventListener('click', function () {
        scrollPickerToIndex(idx, true);
      });
      dom.pickerCol.appendChild(optEl);
    });

    dom.pickerMask.classList.add('show');

    // 等待布局完成后精准滚动到选中行
    requestAnimationFrame(function () {
      scrollPickerToIndex(selectedIdx, false);
    });
  }

  /**
   * 关闭底部滚轮选择器
   */
  function closePicker() {
    dom.pickerMask.classList.remove('show');
    activePicker = null;
  }

  /**
   * 将滚轮定位到指定索引
   * @param {number} idx
   * @param {boolean} smooth
   */
  function scrollPickerToIndex(idx, smooth) {
    var itemHeight = 44;
    dom.pickerCol.scrollTo({
      top: idx * itemHeight,
      behavior: smooth ? 'smooth' : 'auto'
    });
    updatePickerActiveByIndex(idx);
  }

  /**
   * 更新滚轮选中项高亮
   * @param {number} activeIdx
   */
  function updatePickerActiveByIndex(activeIdx) {
    var opts = dom.pickerCol.querySelectorAll('.profile-picker-opt');
    opts.forEach(function (el, idx) {
      if (idx === activeIdx) {
        el.classList.add('active');
      } else {
        el.classList.remove('active');
      }
    });
  }

  /**
   * 获取当前滚轮居中的选项文本
   * @returns {string}
   */
  function getPickerCurrentValue() {
    if (!activePicker || !activePicker.options.length) return '';
    var itemHeight = 44;
    var idx = Math.round(dom.pickerCol.scrollTop / itemHeight);
    idx = Math.max(0, Math.min(activePicker.options.length - 1, idx));
    return activePicker.options[idx];
  }

  // ==================== 中央输入弹窗逻辑 ====================

  /**
   * 打开中央输入弹窗
   * @param {Object} config { title, value, placeholder, maxLength, onConfirm }
   */
  function openInputDialog(config) {
    activeInputDialog = config;
    dom.inputDialogTitle.textContent = config.title;
    dom.inputDialogField.value = config.value || '';
    dom.inputDialogField.placeholder = config.placeholder || '请输入';
    if (config.maxLength) {
      dom.inputDialogField.maxLength = config.maxLength;
    } else {
      dom.inputDialogField.removeAttribute('maxlength');
    }
    dom.inputDialogMask.classList.add('show');

    setTimeout(function () {
      dom.inputDialogField.focus();
      var len = dom.inputDialogField.value.length;
      if (typeof dom.inputDialogField.setSelectionRange === 'function') {
        dom.inputDialogField.setSelectionRange(0, len);
      }
    }, 40);
  }

  /**
   * 关闭中央输入弹窗
   */
  function closeInputDialog() {
    dom.inputDialogMask.classList.remove('show');
    activeInputDialog = null;
  }

  // ==================== 业务交互处理 ====================

  /**
   * 处理基本信息页行点击
   * @param {string} fieldKey
   */
  function handleBasicRowClick(fieldKey) {
    if (fieldKey === 'gender') {
      renderState('24');
      return;
    }
    if (fieldKey === 'name') {
      renderState('25');
      return;
    }
    if (fieldKey === 'bloodType') {
      openPicker({
        title: '选择血型',
        options: ['A型', 'B型', 'AB型', 'O型'],
        value: profileData.basic.bloodType,
        onConfirm: function (val) {
          profileData.basic.bloodType = val;
          renderBasicDetail();
          renderOverview();
          AppCommon.showToast('血型已更新');
        }
      });
      return;
    }
    if (fieldKey === 'height') {
      var heights = [];
      for (var h = 140; h <= 210; h += 1) {
        heights.push(h + 'cm');
      }
      openPicker({
        title: '选择身高',
        options: heights,
        value: profileData.basic.height,
        onConfirm: function (val) {
          profileData.basic.height = val;
          renderBasicDetail();
          renderOverview();
          AppCommon.showToast('身高已更新');
        }
      });
      return;
    }
    if (fieldKey === 'weight') {
      var numericWeight = String(profileData.basic.weight).replace(/kg$/i, '');
      openInputDialog({
        title: '体重 (kg)',
        value: numericWeight,
        placeholder: '请输入体重，如 75.8',
        maxLength: 8,
        onConfirm: function (val) {
          var clean = val.replace(/kg$/i, '').trim();
          var num = parseFloat(clean);
          if (!clean || isNaN(num) || num <= 0 || num > 300) {
            AppCommon.showToast('请输入有效体重数值');
            return false;
          }
          profileData.basic.weight = num + 'kg';
          renderBasicDetail();
          renderOverview();
          AppCommon.showToast('体重已更新');
          return true;
        }
      });
    }
  }

  /**
   * 更新慢性病史输入字数统计
   */
  function updateChronicCharCount() {
    var len = dom.chronicNameInput.value.length;
    dom.chronicCharCount.textContent = len + '/100';
  }

  /**
   * 生成年份列表（1980年 ~ 2026年）
   * @returns {string[]}
   */
  function getYearOptions() {
    var years = [];
    for (var y = 1980; y <= 2026; y += 1) {
      years.push(y + '年');
    }
    return years;
  }

  /**
   * 提交慢性病史表单（支持多个病史用“、”分开）
   */
  function submitChronicForm() {
    var rawText = dom.chronicNameInput.value.trim();
    if (!rawText) {
      AppCommon.showToast('请输入病史名');
      return;
    }

    // 编辑模式：直接更新原记录
    if (editingChronicIdx !== null && profileData.chronic[editingChronicIdx]) {
      profileData.chronic[editingChronicIdx].year = formYear;
      profileData.chronic[editingChronicIdx].name = rawText;
      editingChronicIdx = null;
      renderOverview();
      showCenterHud('保存成功', { withCheck: true, duration: 900 });
      setTimeout(function () {
        renderState('29');
      }, 850);
      return;
    }

    // 新增模式：按“、”或“,”拆分多个病史
    var parts = rawText
      .split(/[、,，]+/)
      .map(function (s) {
        return s.trim();
      })
      .filter(Boolean);

    if (parts.length === 0) {
      AppCommon.showToast('请输入病史名');
      return;
    }

    // 倒序插入头部，确保输入顺序保持在列表前面
    for (var i = parts.length - 1; i >= 0; i -= 1) {
      profileData.chronic.unshift({
        id: Date.now() + i,
        year: formYear,
        name: parts[i]
      });
    }

    dom.chronicNameInput.value = '';
    updateChronicCharCount();
    renderOverview();
    showCenterHud('添加成功', { withCheck: true, duration: 900 });
    setTimeout(function () {
      renderState('29');
    }, 850);
  }

  // ==================== 核心状态切换渲染器 ====================

  /**
   * 根据状态码切换页面视图与弹窗（22 ~ 31）
   * @param {string|number} stateCode 状态码
   * @param {Object} [opts] 控制选项：{ fromSwipe, isInteractiveEdit, isInteractiveNew }
   */
  function renderState(stateCode, opts) {
    var code = normalizeValidState(stateCode);
    var options = opts || {};
    currentState = code;

    // 重置所有主视图与遮罩
    dom.viewOverview.style.display = 'none';
    dom.viewBasicInfo.style.display = 'none';
    dom.viewAllergy.style.display = 'none';
    dom.viewChronic.style.display = 'none';
    dom.viewChronicForm.style.display = 'none';
    dom.footerActionBar.style.display = 'none';

    closePicker();
    closeInputDialog();
    dom.confirmDialogMask.classList.remove('show');
    hideCenterHud();

    // 按状态码分发视图
    if (code === '22') {
      dom.navTitle.textContent = '健康档案';
      renderOverview();
      dom.viewOverview.style.display = '';
    } else if (code === '23' || code === '24' || code === '25') {
      dom.navTitle.textContent = '基本信息';
      renderBasicDetail();
      dom.viewBasicInfo.style.display = '';

      if (code === '24') {
        openPicker({
          title: '',
          options: ['男', '女'],
          value: profileData.basic.gender,
          onConfirm: function (val) {
            profileData.basic.gender = val;
            renderOverview();
            renderState('23');
          }
        });
      } else if (code === '25') {
        openInputDialog({
          title: '姓名',
          value: profileData.basic.name,
          placeholder: '请输入姓名',
          maxLength: 20,
          onConfirm: function (val) {
            if (!val) {
              AppCommon.showToast('请输入姓名');
              return false;
            }
            profileData.basic.name = val;
            renderOverview();
            renderState('23');
            return true;
          }
        });
      }
    } else if (code === '26' || code === '27' || code === '28') {
      dom.navTitle.textContent = '过敏史';
      renderAllergyList();
      dom.viewAllergy.style.display = 'flex';
      dom.footerActionBar.style.display = 'block';
      dom.btnFooterPrimary.innerHTML = '+ 添加';

      if (code === '27') {
        if (pendingDeleteAllergyIdx === null && profileData.allergies.length > 0) {
          pendingDeleteAllergyIdx = 0;
        }
        dom.confirmDialogMask.classList.add('show');
      } else if (code === '28') {
        openInputDialog({
          title: '添加标签',
          value: '',
          placeholder: '请输入标签名称',
          maxLength: 16,
          onConfirm: function (val) {
            if (!val) {
              AppCommon.showToast('请输入标签名称');
              return false;
            }
            if (profileData.allergies.indexOf(val) !== -1) {
              AppCommon.showToast('该标签已存在');
              return false;
            }
            profileData.allergies.push(val);
            renderOverview();
            renderState('26');
            return true;
          }
        });
      }
    } else if (code === '29' || code === '30') {
      dom.navTitle.textContent = '慢性病史';
      if (code === '30' && swipedChronicIdx >= profileData.chronic.length) {
        swipedChronicIdx = 0;
      }
      renderChronicList(code === '30');
      dom.viewChronic.style.display = 'block';
      dom.footerActionBar.style.display = 'block';
      dom.btnFooterPrimary.innerHTML = '+ 添加';

      // 若是直达 ?state=30 原型静态展示态，显示原图中的“已删除”中央提示方块
      if (code === '30' && !options.fromSwipe) {
        showCenterHud('已删除', { withCheck: false, duration: 0 });
      }
    } else if (code === '31') {
      dom.navTitle.textContent = editingChronicIdx !== null ? '编辑' : '添加';
      if (!options.isInteractiveEdit && !options.isInteractiveNew) {
        editingChronicIdx = null;
        formYear = '2022年';
        dom.chronicNameInput.value = '';
        updateChronicCharCount();
      }
      dom.chronicYearText.textContent = formYear;
      dom.viewChronicForm.style.display = 'block';
      dom.footerActionBar.style.display = 'block';
      dom.btnFooterPrimary.textContent = '确定';

      // 若是直达 ?state=31 原型静态展示态，显示原图中的“✓ 添加成功”中央提示方块
      if (!options.isInteractiveEdit && !options.isInteractiveNew) {
        showCenterHud('添加成功', { withCheck: true, duration: 0 });
      }
    }

    AppCommon.notifyParentState(code);
  }

  // ==================== 全局事件绑定 ====================

  /**
   * 绑定页面所有交互事件
   */
  function bindEvents() {
    // 顶部返回按钮
    dom.btnBack.addEventListener('click', function () {
      hideCenterHud();
      if (currentState === '22') {
        AppCommon.goPage('mine.html', '19');
      } else if (currentState === '23' || currentState === '24' || currentState === '25') {
        renderState('22');
      } else if (currentState === '26' || currentState === '27' || currentState === '28') {
        renderState('22');
      } else if (currentState === '29' || currentState === '30') {
        renderState('22');
      } else if (currentState === '31') {
        editingChronicIdx = null;
        renderState('29');
      }
    });

    // 总览卡片点击导航
    document.getElementById('cardBasicInfo').addEventListener('click', function () {
      renderState('23');
    });
    document.getElementById('cardAllergy').addEventListener('click', function () {
      renderState('26');
    });
    document.getElementById('cardChronic').addEventListener('click', function () {
      renderState('29');
    });
    document.getElementById('cardFamily').addEventListener('click', function () {
      AppCommon.showToast('家族病史仅支持查看');
    });

    // 底部主按钮（+ 添加 / 确定）
    dom.btnFooterPrimary.addEventListener('click', function () {
      hideCenterHud();
      if (currentState === '26') {
        renderState('28');
      } else if (currentState === '29' || currentState === '30') {
        editingChronicIdx = null;
        formYear = '2022年';
        dom.chronicNameInput.value = '';
        updateChronicCharCount();
        renderState('31', { isInteractiveNew: true });
      } else if (currentState === '31') {
        submitChronicForm();
      }
    });

    // 慢性病史添加页：选择时间
    dom.chronicTimeRow.addEventListener('click', function () {
      hideCenterHud();
      openPicker({
        title: '选择时间',
        options: getYearOptions(),
        value: formYear,
        onConfirm: function (val) {
          formYear = val;
          dom.chronicYearText.textContent = val;
        }
      });
    });

    // 慢性病史添加页：输入监听
    dom.chronicNameInput.addEventListener('focus', hideCenterHud);
    dom.chronicNameInput.addEventListener('input', function () {
      hideCenterHud();
      updateChronicCharCount();
    });

    // 滚轮滚动同步高亮项
    var scrollEndTimer = null;
    dom.pickerCol.addEventListener('scroll', function () {
      var itemHeight = 44;
      var idx = Math.round(dom.pickerCol.scrollTop / itemHeight);
      if (activePicker) {
        idx = Math.max(0, Math.min(activePicker.options.length - 1, idx));
        updatePickerActiveByIndex(idx);
      }
      clearTimeout(scrollEndTimer);
      scrollEndTimer = setTimeout(function () {
        if (activePicker) {
          updatePickerActiveByIndex(idx);
        }
      }, 80);
    });

    // 滚轮确认与取消
    dom.pickerCancel.addEventListener('click', function () {
      if (currentState === '24') {
        renderState('23');
      } else {
        closePicker();
      }
    });

    dom.pickerConfirm.addEventListener('click', function () {
      var val = getPickerCurrentValue();
      var callback = activePicker && activePicker.onConfirm;
      closePicker();
      if (typeof callback === 'function') {
        callback(val);
      }
    });

    dom.pickerMask.addEventListener('click', function (ev) {
      if (ev.target === dom.pickerMask) {
        if (currentState === '24') {
          renderState('23');
        } else {
          closePicker();
        }
      }
    });

    // 中央输入弹窗按钮
    dom.inputDialogCancel.addEventListener('click', function () {
      if (currentState === '25') {
        renderState('23');
      } else if (currentState === '28') {
        renderState('26');
      } else {
        closeInputDialog();
      }
    });

    dom.inputDialogConfirm.addEventListener('click', function () {
      var val = dom.inputDialogField.value.trim();
      var callback = activeInputDialog && activeInputDialog.onConfirm;
      if (typeof callback === 'function') {
        var ok = callback(val);
        if (ok !== false) {
          closeInputDialog();
        }
      }
    });

    dom.inputDialogField.addEventListener('keydown', function (ev) {
      if (ev.key === 'Enter') {
        ev.preventDefault();
        dom.inputDialogConfirm.click();
      }
    });

    dom.inputDialogMask.addEventListener('click', function (ev) {
      if (ev.target === dom.inputDialogMask) {
        dom.inputDialogCancel.click();
      }
    });

    // 删除确认弹窗按钮（state=27）
    dom.confirmDialogCancel.addEventListener('click', function () {
      pendingDeleteAllergyIdx = null;
      renderState('26');
    });

    dom.confirmDialogOk.addEventListener('click', function () {
      if (
        pendingDeleteAllergyIdx !== null &&
        pendingDeleteAllergyIdx >= 0 &&
        pendingDeleteAllergyIdx < profileData.allergies.length
      ) {
        profileData.allergies.splice(pendingDeleteAllergyIdx, 1);
      }
      pendingDeleteAllergyIdx = null;
      renderOverview();
      renderState('26');
      AppCommon.showToast('已删除');
    });

    dom.confirmDialogMask.addEventListener('click', function (ev) {
      if (ev.target === dom.confirmDialogMask) {
        dom.confirmDialogCancel.click();
      }
    });

    // state=30 时点击空白处收起静态演示提示
    dom.viewChronic.addEventListener('click', function (ev) {
      if (ev.target === dom.viewChronic) {
        hideCenterHud();
        if (currentState === '30') {
          renderState('29');
        }
      }
    });
  }

  /**
   * 初始化页面模块
   */
  function init() {
    cacheDom();
    bindEvents();

    // 注册外部预览壳状态切换回调
    AppCommon.onExternalStateChange(function (code) {
      renderState(code);
    });

    // 读取地址栏初始 ?state= 参数
    var initState = AppCommon.getState('22');
    renderState(initState);
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})(window);
