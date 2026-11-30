/**
 * 模块5A：健康资料库（35~39）与智能监测设备管理（45~48）交互脚本
 * 纯原生 JavaScript 实现，支持 ?state=XX 直达、外层预览壳联动与完整交互
 */
(function (global) {
  'use strict';

  /* ==================== 工具函数 ==================== */
  function $(selector, root) {
    return (root || document).querySelector(selector);
  }

  function $all(selector, root) {
    return Array.prototype.slice.call((root || document).querySelectorAll(selector));
  }

  function escapeHtml(str) {
    return String(str || '')
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  /**
   * 解析日期文本为 YYYY-MM-DD 列表展示格式
   * @param {string} cnDate 如 "2021年4月12日"
   * @returns {string} 如 "2021-04-12"
   */
  function formatDisplayDate(cnDate) {
    const match = String(cnDate || '').match(/(\d{4})年(\d{1,2})月(\d{1,2})日/);
    if (!match) return '2024-04-20';
    const y = match[1];
    const m = match[2].length === 1 ? '0' + match[2] : match[2];
    const d = match[3].length === 1 ? '0' + match[3] : match[3];
    return y + '-' + m + '-' + d;
  }

  /**
   * 通用滚轮列控制器：保持中心选中项及相邻色阶高亮
   */
  function initWheelColumn(colEl, items, defaultVal, onChange) {
    if (!colEl) return;
    const ITEM_H = 40;
    colEl.innerHTML = items
      .map(function (item, idx) {
        return '<div class="picker-opt" data-idx="' + idx + '" data-val="' + escapeHtml(item) + '">' + escapeHtml(item) + '</div>';
      })
      .join('');

    const optEls = $all('.picker-opt', colEl);
    let activeIdx = Math.max(0, items.indexOf(defaultVal));

    function updateVisual(idx) {
      activeIdx = Math.max(0, Math.min(items.length - 1, idx));
      optEls.forEach(function (el, i) {
        el.classList.remove('active', 'near');
        if (i === activeIdx) {
          el.classList.add('active');
        } else if (Math.abs(i - activeIdx) === 1) {
          el.classList.add('near');
        }
      });
      if (typeof onChange === 'function') {
        onChange(items[activeIdx], activeIdx);
      }
    }

    function scrollToIdx(idx, smooth) {
      const clamped = Math.max(0, Math.min(items.length - 1, idx));
      colEl.scrollTo({
        top: clamped * ITEM_H,
        behavior: smooth ? 'smooth' : 'auto'
      });
      updateVisual(clamped);
    }

    let scrollTimer = null;
    colEl.onscroll = function () {
      const idx = Math.round(colEl.scrollTop / ITEM_H);
      updateVisual(idx);
      clearTimeout(scrollTimer);
      scrollTimer = setTimeout(function () {
        const snapIdx = Math.round(colEl.scrollTop / ITEM_H);
        if (Math.abs(colEl.scrollTop - snapIdx * ITEM_H) > 1) {
          colEl.scrollTo({ top: snapIdx * ITEM_H, behavior: 'smooth' });
        }
      }, 90);
    };

    optEls.forEach(function (el) {
      el.addEventListener('click', function () {
        const idx = Number(el.getAttribute('data-idx'));
        scrollToIdx(idx, true);
      });
    });

    // 初始化立即定位到指定索引
    scrollToIdx(activeIdx, false);

    return {
      getValue: function () {
        return items[activeIdx];
      },
      setValue: function (val) {
        const idx = items.indexOf(val);
        if (idx >= 0) scrollToIdx(idx, false);
      }
    };
  }

  /* ================================================================
   *  模块 A：健康资料库 (library.html, ?state=35..39)
   * ================================================================ */
  function initLibraryPage() {
    const app = $('#library-app');
    if (!app) return;

    // 初始资料列表数据（前两条 1:1 复刻 35_健康资料库.png）
    const records = [
      {
        id: 'rec-1',
        title: '普通门诊病历',
        category: '门诊病历',
        date: '2024-04-20',
        patient: '章小雨',
        complaint: '发热、咳嗽3天',
        diagnosis: '上呼吸道感染',
        treatment: '布洛芬 0.2g tid、感冒颗粒 1袋 tid',
        fileLabel: '图片文件 x1'
      },
      {
        id: 'rec-2',
        title: '普通门诊病历',
        category: '门诊病历',
        date: '2024-04-20',
        patient: '章小雨',
        complaint: '发热、咳嗽3天',
        diagnosis: '上呼吸道感染',
        treatment: '布洛芬 0.2g tid、感冒颗粒 1袋 tid',
        fileLabel: '图片文件 x1'
      }
    ];

    // 点击“加载更多”后可追加的历史记录
    const extraRecords = [
      {
        id: 'rec-3',
        title: '呼吸内科住院病历',
        category: '住院病历',
        date: '2024-03-15',
        patient: '章小雨',
        complaint: '反复胸闷气促1周',
        diagnosis: '急性支气管炎',
        treatment: '阿奇霉素 0.5g qd、雾化吸入治疗',
        fileLabel: 'PDF文档 x1'
      },
      {
        id: 'rec-4',
        title: '血常规及CRP检验报告',
        category: '检查报告',
        date: '2024-02-28',
        patient: '章小雨',
        complaint: '咽痛、乏力2天',
        diagnosis: '病毒性咽炎',
        treatment: '建议多饮水、清咽滴丸含服',
        fileLabel: '图片文件 x2'
      }
    ];

    let loadedExtra = false;
    let currentState = '35';
    let activeTab = '全部';
    let activeFilter = '全部类型';
    let searchKeyword = '';
    let activeRecordId = null;

    // 表单状态（默认值严格匹配 36_新增资料.png）
    const formState = {
      fileName: '',
      fileSource: '',
      type: '门诊病历',
      date: '2021年4月12日',
      remark: ''
    };

    // DOM 节点
    const viewList = $('#view-library');
    const viewAdd = $('#view-library-add');
    const listContainer = $('#lib-card-list');
    const loadMoreBtn = $('#lib-load-more');
    const searchInput = $('#lib-search-input');
    const filterBtn = $('#lib-filter-btn');
    const filterDropdown = $('#lib-filter-dropdown');

    const uploadBox = $('#lib-upload-box');
    const formTypeVal = $('#lib-form-type-val');
    const formDateVal = $('#lib-form-date-val');
    const formRemarkInput = $('#lib-form-remark');

    const maskUpload = $('#mask-upload');
    const maskTypePicker = $('#mask-type-picker');
    const maskDatePicker = $('#mask-date-picker');
    const maskDetail = $('#mask-lib-detail');
    const detailBody = $('#lib-detail-body');
    const maskCardAction = $('#mask-lib-card-action');

    // 初始化类型选择器（默认聚焦“检查报告”，1:1 还原 38_资料类型选择.png）
    const typeOptions = ['门诊病历', '住院病历', '检查报告', '化验单', '体检报告'];
    let typeWheel = null;

    // 初始化日期选择器（默认聚焦 2020年 4月 7日，1:1 还原 39_资料表单日期选择.png）
    const yearOptions = [];
    for (let y = 2015; y <= 2026; y++) {
      yearOptions.push(y + '年');
    }
    const monthOptions = [];
    for (let m = 1; m <= 12; m++) {
      monthOptions.push(m + '月');
    }
    function buildDayOptions(yearStr, monthStr) {
      const y = parseInt(yearStr, 10) || 2020;
      const m = parseInt(monthStr, 10) || 4;
      const daysInMonth = new Date(y, m, 0).getDate();
      const arr = [];
      for (let d = 1; d <= daysInMonth; d++) {
        arr.push(d + '日');
      }
      return arr;
    }

    let yearWheel = null;
    let monthWheel = null;
    let dayWheel = null;
    let selectedYear = '2020年';
    let selectedMonth = '4月';
    let selectedDay = '7日';

    function setupTypePicker() {
      typeWheel = initWheelColumn(
        $('#lib-type-wheel'),
        typeOptions,
        currentState === '38' ? '检查报告' : formState.type
      );
    }

    function setupDatePicker() {
      // 当直接进入 state=39 展示原型时，使用 2020年 4月 7日 1:1 对齐原图
      const useDemoDate = currentState === '39' && formState.date === '2021年4月12日';
      if (useDemoDate) {
        selectedYear = '2020年';
        selectedMonth = '4月';
        selectedDay = '7日';
      } else {
        const m = formState.date.match(/(\d{4}年)(\d{1,2}月)(\d{1,2}日)/);
        if (m) {
          selectedYear = m[1];
          selectedMonth = m[2];
          selectedDay = m[3];
        }
      }

      yearWheel = initWheelColumn($('#lib-year-wheel'), yearOptions, selectedYear, function (val) {
        selectedYear = val;
        refreshDayWheel();
      });
      monthWheel = initWheelColumn($('#lib-month-wheel'), monthOptions, selectedMonth, function (val) {
        selectedMonth = val;
        refreshDayWheel();
      });
      dayWheel = initWheelColumn(
        $('#lib-day-wheel'),
        buildDayOptions(selectedYear, selectedMonth),
        selectedDay,
        function (val) {
          selectedDay = val;
        }
      );
    }

    function refreshDayWheel() {
      if (!dayWheel) return;
      const days = buildDayOptions(selectedYear, selectedMonth);
      const keep = days.indexOf(selectedDay) >= 0 ? selectedDay : days[days.length - 1];
      dayWheel = initWheelColumn($('#lib-day-wheel'), days, keep, function (val) {
        selectedDay = val;
      });
    }

    /** 渲染资料卡片列表 */
    function renderRecords() {
      const kw = searchKeyword.trim().toLowerCase();
      const filtered = records.filter(function (item) {
        const matchTab = activeTab === '全部' || item.category === activeTab;
        const matchFilter =
          activeFilter === '全部类型' ||
          item.category === activeFilter ||
          (activeFilter === '近半年' && item.date >= '2024-01-01');
        const haystack = [
          item.title,
          item.category,
          item.date,
          item.patient,
          item.complaint,
          item.diagnosis,
          item.treatment
        ]
          .join(' ')
          .toLowerCase();
        const matchKw = !kw || haystack.indexOf(kw) !== -1;
        return matchTab && matchFilter && matchKw;
      });

      if (!filtered.length) {
        listContainer.innerHTML = '<div class="ld-empty">未找到符合条件的健康资料</div>';
        loadMoreBtn.style.display = 'none';
        return;
      }

      loadMoreBtn.style.display = 'block';
      listContainer.innerHTML = filtered
        .map(function (item) {
          return (
            '<div class="lib-card" data-id="' + escapeHtml(item.id) + '">' +
              '<div class="lib-card-head">' +
                '<div class="lib-card-title">' + escapeHtml(item.title) + '</div>' +
                '<button class="lib-card-more" type="button" data-action="more" aria-label="更多操作">' +
                  '<svg width="18" height="18" viewBox="0 0 18 18" fill="none">' +
                    '<circle cx="4" cy="9" r="1.3" fill="currentColor"/>' +
                    '<circle cx="9" cy="9" r="1.3" fill="currentColor"/>' +
                    '<circle cx="14" cy="9" r="1.3" fill="currentColor"/>' +
                  '</svg>' +
                '</button>' +
              '</div>' +
              '<div class="lib-card-meta">' +
                '<span>' + escapeHtml(item.category) + '</span>' +
                '<span>' + escapeHtml(item.date) + '</span>' +
              '</div>' +
              '<div class="lib-card-info">' +
                '<div class="lib-info-row"><span class="lib-info-label">患者：</span><span class="lib-info-val">' + escapeHtml(item.patient) + '</span></div>' +
                '<div class="lib-info-row"><span class="lib-info-label">主诉：</span><span class="lib-info-val">' + escapeHtml(item.complaint) + '</span></div>' +
                '<div class="lib-info-row"><span class="lib-info-label">诊断：</span><span class="lib-info-val">' + escapeHtml(item.diagnosis) + '</span></div>' +
                '<div class="lib-info-row"><span class="lib-info-label">处理：</span><span class="lib-info-val">' + escapeHtml(item.treatment) + '</span></div>' +
              '</div>' +
              '<div class="lib-card-foot">' +
                '<span class="lib-file-badge">' +
                  '<svg width="15" height="15" viewBox="0 0 16 16" fill="none">' +
                    '<rect x="2" y="2.2" width="12" height="11.6" rx="1.6" stroke="currentColor" stroke-width="1.3"/>' +
                    '<circle cx="5.6" cy="6" r="1.1" fill="currentColor"/>' +
                    '<path d="M3.2 12.2l3.1-3.3 2.1 2.1 2.2-2.4 2.2 3.6" stroke="currentColor" stroke-width="1.2" stroke-linecap="round" stroke-linejoin="round"/>' +
                  '</svg>' +
                  '<span>' + escapeHtml(item.fileLabel) + '</span>' +
                '</span>' +
                '<button class="lib-view-btn" type="button" data-action="view">' +
                  '<span>查看</span>' +
                  '<svg width="12" height="12" viewBox="0 0 12 12" fill="none">' +
                    '<path d="M4.5 2.5L8 6l-3.5 3.5" stroke="currentColor" stroke-width="1.3" stroke-linecap="round" stroke-linejoin="round"/>' +
                  '</svg>' +
                '</button>' +
              '</div>' +
            '</div>'
          );
        })
        .join('');
    }

    /** 刷新表单显示 */
    function renderForm() {
      formTypeVal.textContent = formState.type;
      formDateVal.textContent = formState.date;
      formRemarkInput.value = formState.remark;

      if (formState.fileName) {
        uploadBox.innerHTML =
          '<div class="lib-upload-selected">' +
            '<svg width="16" height="16" viewBox="0 0 16 16" fill="none">' +
              '<path d="M9.5 1.5H4a1.5 1.5 0 0 0-1.5 1.5v10A1.5 1.5 0 0 0 4 14.5h8a1.5 1.5 0 0 0 1.5-1.5V5.5L9.5 1.5Z" stroke="currentColor" stroke-width="1.3"/>' +
              '<path d="M9.5 1.5v4h4" stroke="currentColor" stroke-width="1.3"/>' +
            '</svg>' +
            '<span>' + escapeHtml(formState.fileName) + '</span>' +
          '</div>' +
          '<div class="lib-upload-reselect">点击重新选择文档（' + escapeHtml(formState.fileSource) + '）</div>';
      } else {
        uploadBox.innerHTML =
          '<svg width="28" height="28" viewBox="0 0 28 28" fill="none" aria-hidden="true">' +
            '<path d="M14 4v20M4 14h20" stroke="#86909C" stroke-width="1.6" stroke-linecap="round"/>' +
          '</svg>';
      }
    }

    function openDetailModal(rec) {
      if (!rec) return;
      detailBody.innerHTML =
        '<div style="text-align:left; font-size:13px; color:#4E5969; line-height:1.7;">' +
          '<div><strong style="color:#1D2129;">资料名称：</strong>' + escapeHtml(rec.title) + '</div>' +
          '<div><strong style="color:#1D2129;">资料类型：</strong>' + escapeHtml(rec.category) + '</div>' +
          '<div><strong style="color:#1D2129;">就诊日期：</strong>' + escapeHtml(rec.date) + '</div>' +
          '<div><strong style="color:#1D2129;">患者：</strong>' + escapeHtml(rec.patient) + '</div>' +
          '<div><strong style="color:#1D2129;">主诉：</strong>' + escapeHtml(rec.complaint) + '</div>' +
          '<div><strong style="color:#1D2129;">诊断：</strong>' + escapeHtml(rec.diagnosis) + '</div>' +
          '<div><strong style="color:#1D2129;">处理：</strong>' + escapeHtml(rec.treatment) + '</div>' +
          '<div><strong style="color:#1D2129;">附件：</strong>' + escapeHtml(rec.fileLabel) + '</div>' +
        '</div>';
      maskDetail.classList.add('show');
    }

    /** 切换核心状态（35~39） */
    function renderState(code) {
      const normalized = global.AppCommon.normalizeState(code);
      const valid = ['35', '36', '37', '38', '39'].indexOf(normalized) !== -1 ? normalized : '35';
      currentState = valid;

      // 关闭全部临时层
      maskUpload.classList.remove('show');
      maskTypePicker.classList.remove('show');
      maskDatePicker.classList.remove('show');
      maskDetail.classList.remove('show');
      maskCardAction.classList.remove('show');
      filterDropdown.classList.remove('show');

      if (valid === '35') {
        viewList.classList.add('active');
        viewAdd.classList.remove('active');
        renderRecords();
      } else {
        viewList.classList.remove('active');
        viewAdd.classList.add('active');
        renderForm();

        if (valid === '37') {
          maskUpload.classList.add('show');
        } else if (valid === '38') {
          maskTypePicker.classList.add('show');
          setupTypePicker();
        } else if (valid === '39') {
          maskDatePicker.classList.add('show');
          setupDatePicker();
        }
      }

      global.AppCommon.notifyParentState(valid);
    }

    /* ---------- 事件绑定 ---------- */
    // 返回我的页面
    $('#lib-back-btn').addEventListener('click', function () {
      global.AppCommon.goPage('mine.html', '19');
    });

    // 右上角 + 新增资料
    $('#lib-add-btn').addEventListener('click', function () {
      renderState('36');
    });

    // 新增页面返回资料库
    $('#lib-add-back-btn').addEventListener('click', function () {
      renderState('35');
    });

    // 搜索框实时过滤
    searchInput.addEventListener('input', function () {
      searchKeyword = searchInput.value;
      renderRecords();
    });

    // 分类 Tabs 过滤
    $all('.lib-tab').forEach(function (tabBtn) {
      tabBtn.addEventListener('click', function () {
        $all('.lib-tab').forEach(function (b) {
          b.classList.remove('active');
        });
        tabBtn.classList.add('active');
        activeTab = tabBtn.getAttribute('data-tab');
        filterDropdown.classList.remove('show');
        renderRecords();
      });
    });

    // 筛选下拉菜单
    filterBtn.addEventListener('click', function (ev) {
      ev.stopPropagation();
      filterDropdown.classList.toggle('show');
    });

    $all('.lib-filter-opt').forEach(function (optBtn) {
      optBtn.addEventListener('click', function (ev) {
        ev.stopPropagation();
        $all('.lib-filter-opt').forEach(function (b) {
          b.classList.remove('active');
        });
        optBtn.classList.add('active');
        activeFilter = optBtn.getAttribute('data-filter');
        filterBtn.classList.toggle('active', activeFilter !== '全部类型');
        filterDropdown.classList.remove('show');
        renderRecords();
      });
    });

    document.addEventListener('click', function () {
      filterDropdown.classList.remove('show');
    });

    // 卡片点击（查看 & 更多菜单）
    listContainer.addEventListener('click', function (ev) {
      const cardEl = ev.target.closest('.lib-card');
      if (!cardEl) return;
      const recId = cardEl.getAttribute('data-id');
      const rec = records.find(function (r) {
        return r.id === recId;
      });
      if (!rec) return;

      if (ev.target.closest('[data-action="more"]')) {
        activeRecordId = recId;
        maskCardAction.classList.add('show');
      } else if (ev.target.closest('[data-action="view"]')) {
        openDetailModal(rec);
      }
    });

    // 加载更多
    loadMoreBtn.addEventListener('click', function () {
      if (!loadedExtra) {
        loadedExtra = true;
        extraRecords.forEach(function (item) {
          records.push(item);
        });
        loadMoreBtn.textContent = '已显示全部资料';
        renderRecords();
        global.AppCommon.showToast('已加载更多历史资料');
      } else {
        global.AppCommon.showToast('没有更多资料了');
      }
    });

    // 资料卡片操作弹窗
    $('#lib-action-view').addEventListener('click', function () {
      maskCardAction.classList.remove('show');
      const rec = records.find(function (r) {
        return r.id === activeRecordId;
      });
      openDetailModal(rec);
    });

    $('#lib-action-delete').addEventListener('click', function () {
      const idx = records.findIndex(function (r) {
        return r.id === activeRecordId;
      });
      if (idx >= 0) {
        records.splice(idx, 1);
        renderRecords();
        global.AppCommon.showToast('资料已删除');
      }
      maskCardAction.classList.remove('show');
    });

    $('#lib-action-cancel').addEventListener('click', function () {
      maskCardAction.classList.remove('show');
    });

    maskCardAction.addEventListener('click', function (ev) {
      if (ev.target === maskCardAction) {
        maskCardAction.classList.remove('show');
      }
    });

    // 详情弹窗关闭
    $('#lib-detail-close').addEventListener('click', function () {
      maskDetail.classList.remove('show');
    });
    maskDetail.addEventListener('click', function (ev) {
      if (ev.target === maskDetail) {
        maskDetail.classList.remove('show');
      }
    });

    // 新增表单页触发表单交互
    uploadBox.addEventListener('click', function () {
      renderState('37');
    });

    $('#lib-form-type-row').addEventListener('click', function () {
      renderState('38');
    });

    $('#lib-form-date-row').addEventListener('click', function () {
      renderState('39');
    });

    formRemarkInput.addEventListener('input', function () {
      formState.remark = formRemarkInput.value;
    });

    // 上传文档弹窗（state=37）
    $('#upload-close-btn').addEventListener('click', function () {
      renderState('36');
    });

    maskUpload.addEventListener('click', function (ev) {
      if (ev.target === maskUpload) {
        renderState('36');
      }
    });

    $all('.upload-grid-btn').forEach(function (btn) {
      btn.addEventListener('click', function () {
        const source = btn.getAttribute('data-source');
        const mapName = {
          '照片': '健康病历照片_01.jpg',
          '拍照': '现场拍摄病历.png',
          '文件': '门诊检查报告.pdf'
        };
        formState.fileSource = source;
        formState.fileName = mapName[source] || '病历附件.jpg';
        global.AppCommon.showToast('已通过「' + source + '」选取文档');
        renderState('36');
      });
    });

    // 类型选择器弹窗（state=38）
    $('#type-picker-cancel').addEventListener('click', function () {
      renderState('36');
    });

    $('#type-picker-confirm').addEventListener('click', function () {
      if (typeWheel) {
        formState.type = typeWheel.getValue();
      }
      renderState('36');
    });

    maskTypePicker.addEventListener('click', function (ev) {
      if (ev.target === maskTypePicker) {
        renderState('36');
      }
    });

    // 日期选择器弹窗（state=39）
    $('#date-picker-cancel').addEventListener('click', function () {
      renderState('36');
    });

    $('#date-picker-confirm').addEventListener('click', function () {
      if (yearWheel && monthWheel && dayWheel) {
        formState.date = yearWheel.getValue() + monthWheel.getValue() + dayWheel.getValue();
      }
      renderState('36');
    });

    maskDatePicker.addEventListener('click', function (ev) {
      if (ev.target === maskDatePicker) {
        renderState('36');
      }
    });

    // 保存提交按钮：上传资料
    $('#lib-submit-btn').addEventListener('click', function () {
      const remarkText = formRemarkInput.value.trim();
      const newRec = {
        id: 'rec-' + Date.now(),
        title: formState.type + '记录',
        category: formState.type,
        date: formatDisplayDate(formState.date),
        patient: '章小雨',
        complaint: remarkText || '常规复诊随访记录',
        diagnosis: formState.type === '检查报告' ? '各项指标基本正常' : '阶段性健康评估良好',
        treatment: formState.fileName ? '已上传电子附件：' + formState.fileName : '请遵医嘱定期复查',
        fileLabel: formState.fileName && formState.fileName.endsWith('.pdf') ? 'PDF文档 x1' : '图片文件 x1'
      };

      records.unshift(newRec);

      // 切换回全部 tab 确保新增记录立即可见
      activeTab = '全部';
      $all('.lib-tab').forEach(function (b) {
        b.classList.toggle('active', b.getAttribute('data-tab') === '全部');
      });

      // 重置表单临时附件与备注
      formState.fileName = '';
      formState.fileSource = '';
      formState.remark = '';

      global.AppCommon.showToast('资料上传成功');
      renderState('35');
    });

    // 监听外部壳切换状态指令
    global.AppCommon.onExternalStateChange(renderState);

    // 初始渲染
    renderState(global.AppCommon.getState('35'));
  }

  /* ================================================================
   *  模块 B：智能监测设备管理 (devices.html, ?state=45..48)
   * ================================================================ */
  function initDevicesPage() {
    const app = $('#devices-app');
    if (!app) return;

    // 已绑定设备列表（初始 2 台严格匹配 45_智能监测设备管理.png）
    const myDevices = [
      {
        id: 'dev-1',
        name: 'Apple Watch Series 8',
        connected: true,
        syncText: '同步于2分钟前'
      },
      {
        id: 'dev-2',
        name: '小米体重秤 2',
        connected: true,
        syncText: '同步于2分钟前'
      }
    ];

    // 可添加设备列表（推荐 Tab 默认展示前两项，1:1 匹配 47/48 原图）
    const catalogDevices = [
      {
        id: 'cat-1',
        name: 'Apple Watch SE',
        typeLabel: '运动手表',
        category: '手表',
        recommended: true,
        connected: true
      },
      {
        id: 'cat-2',
        name: '欧姆龙 U32',
        typeLabel: '电子血压计',
        category: '血压计',
        recommended: true,
        connected: false
      },
      {
        id: 'cat-3',
        name: '华为 Watch GT 4',
        typeLabel: '智能手表',
        category: '手表',
        recommended: false,
        connected: false
      },
      {
        id: 'cat-4',
        name: '小米体脂秤 S400',
        typeLabel: '智能体脂秤',
        category: '体重秤',
        recommended: false,
        connected: false
      },
      {
        id: 'cat-5',
        name: '鱼跃 YE680A',
        typeLabel: '电子血压计',
        category: '血压计',
        recommended: false,
        connected: false
      },
      {
        id: 'cat-6',
        name: '硅基动感血糖仪',
        typeLabel: '动态血糖监测',
        category: '其他',
        recommended: false,
        connected: false
      }
    ];

    let currentState = '45';
    let activeDeviceId = myDevices[0].id;
    let activeAddTab = '推荐';
    let addSearchKw = '';
    let scanTimer = null;

    // DOM 节点
    const viewList = $('#view-devices');
    const viewAdd = $('#view-device-add');
    const devListEl = $('#dev-card-list');
    const addListEl = $('#dev-add-list');
    const addSearchInput = $('#dev-add-search');
    const scanFloatEl = $('#dev-scan-float');

    const maskAction = $('#mask-dev-action');
    const toggleConnBtn = $('#dev-action-toggle-conn');
    const maskRename = $('#mask-dev-rename');
    const renameInput = $('#dev-rename-input');
    const maskHelp = $('#mask-dev-help');

    /** 渲染设备管理列表 (state=45/46) */
    function renderMyDevices() {
      if (!myDevices.length) {
        devListEl.innerHTML = '<div class="ld-empty">暂无已绑定设备，请点击下方“+ 添加”</div>';
        return;
      }

      devListEl.innerHTML = myDevices
        .map(function (dev) {
          const statusLine = dev.connected
            ? '已连接 · ' + dev.syncText
            : '未连接 · 点击右侧菜单重连';
          return (
            '<div class="dev-card" data-id="' + escapeHtml(dev.id) + '">' +
              '<div class="dev-avatar" aria-hidden="true"></div>' +
              '<div class="dev-info">' +
                '<div class="dev-name">' + escapeHtml(dev.name) + '</div>' +
                '<div class="dev-status">' +
                  '<span class="dev-dot' + (dev.connected ? '' : ' offline') + '"></span>' +
                  '<span>' + escapeHtml(statusLine) + '</span>' +
                '</div>' +
              '</div>' +
              '<button class="dev-more-btn" type="button" data-action="menu" aria-label="设备操作">' +
                '<svg width="16" height="18" viewBox="0 0 16 18" fill="none">' +
                  '<circle cx="10" cy="4" r="1.4" fill="currentColor"/>' +
                  '<circle cx="10" cy="9" r="1.4" fill="currentColor"/>' +
                  '<circle cx="10" cy="14" r="1.4" fill="currentColor"/>' +
                '</svg>' +
              '</button>' +
            '</div>'
          );
        })
        .join('');
    }

    /** 渲染添加设备列表 (state=47/48) */
    function renderCatalogDevices() {
      const kw = addSearchKw.trim().toLowerCase();
      const filtered = catalogDevices.filter(function (item) {
        const matchTab =
          activeAddTab === '推荐'
            ? item.recommended || kw.length > 0
            : item.category === activeAddTab;
        const matchKw =
          !kw ||
          item.name.toLowerCase().indexOf(kw) !== -1 ||
          item.typeLabel.toLowerCase().indexOf(kw) !== -1;
        return matchTab && matchKw;
      });

      if (!filtered.length) {
        addListEl.innerHTML = '<div class="ld-empty">未找到匹配的监测设备</div>';
        return;
      }

      addListEl.innerHTML = filtered
        .map(function (item) {
          return (
            '<div class="dev-match-card" data-id="' + escapeHtml(item.id) + '">' +
              '<div class="dev-avatar" aria-hidden="true"></div>' +
              '<div class="dev-info">' +
                '<div class="dev-name">' + escapeHtml(item.name) + '</div>' +
                '<div class="dev-match-sub">' + escapeHtml(item.typeLabel) + '</div>' +
              '</div>' +
              '<button class="dev-conn-btn' + (item.connected ? ' connected' : '') + '" type="button" data-action="connect">' +
                (item.connected ? '已连接' : '连接') +
              '</button>' +
            '</div>'
          );
        })
        .join('');
    }

    /** 渲染底部自动匹配悬浮卡片 (47 vs 48) */
    function renderScanBanner(stateCode) {
      if (stateCode === '48') {
        scanFloatEl.innerHTML =
          '<div class="scan-spinner idle" aria-hidden="true"></div>' +
          '<div class="scan-text">' +
            '<div>搜不到设备？可在上方</div>' +
            '<div>搜索设备或<button class="scan-help-link" type="button" id="dev-help-btn">查看帮助</button></div>' +
          '</div>' +
          '<button class="scan-retry-btn" type="button" id="dev-retry-btn">重新搜索</button>';

        $('#dev-help-btn').addEventListener('click', function () {
          maskHelp.classList.add('show');
        });
        $('#dev-retry-btn').addEventListener('click', function () {
          renderState('47');
          clearTimeout(scanTimer);
          scanTimer = setTimeout(function () {
            if (currentState === '47') {
              renderState('48');
            }
          }, 2200);
        });
      } else {
        scanFloatEl.innerHTML =
          '<div class="scan-spinner" aria-hidden="true"></div>' +
          '<div class="scan-text">正在搜索可发现的设备...</div>';
      }
    }

    /** 同步状态切换 (45~48) */
    function renderState(code) {
      const normalized = global.AppCommon.normalizeState(code);
      const valid = ['45', '46', '47', '48'].indexOf(normalized) !== -1 ? normalized : '45';
      currentState = valid;

      maskAction.classList.remove('show');
      maskRename.classList.remove('show');
      maskHelp.classList.remove('show');

      if (valid === '45' || valid === '46') {
        clearTimeout(scanTimer);
        viewList.classList.add('active');
        viewAdd.classList.remove('active');
        renderMyDevices();

        if (valid === '46') {
          const target = myDevices.find(function (d) {
            return d.id === activeDeviceId;
          }) || myDevices[0];
          if (target) {
            activeDeviceId = target.id;
            toggleConnBtn.textContent = target.connected ? '断开链接' : '重新连接';
          } else {
            toggleConnBtn.textContent = '断开链接';
          }
          maskAction.classList.add('show');
        }
      } else {
        viewList.classList.remove('active');
        viewAdd.classList.add('active');
        renderCatalogDevices();
        renderScanBanner(valid);
      }

      global.AppCommon.notifyParentState(valid);
    }

    /* ---------- 事件绑定 ---------- */
    // 返回我的页面
    $('#dev-back-btn').addEventListener('click', function () {
      global.AppCommon.goPage('mine.html', '19');
    });

    // 底部 + 添加按钮 -> state=47
    $('#dev-add-entry-btn').addEventListener('click', function () {
      clearTimeout(scanTimer);
      renderState('47');
    });

    // 点击加载更多
    $('#dev-load-more').addEventListener('click', function () {
      global.AppCommon.showToast('已显示全部已绑定设备');
    });

    // 点击卡片右侧 ⋮ -> state=46
    devListEl.addEventListener('click', function (ev) {
      const btn = ev.target.closest('[data-action="menu"]');
      if (!btn) return;
      const card = btn.closest('.dev-card');
      if (!card) return;
      activeDeviceId = card.getAttribute('data-id');
      renderState('46');
    });

    // 设备操作弹窗事件 (state=46)
    $('#dev-action-sync').addEventListener('click', function () {
      const dev = myDevices.find(function (d) {
        return d.id === activeDeviceId;
      });
      if (dev) {
        dev.connected = true;
        dev.syncText = '同步于刚刚';
        global.AppCommon.showToast('「' + dev.name + '」同步完成');
      }
      renderState('45');
    });

    $('#dev-action-rename').addEventListener('click', function () {
      const dev = myDevices.find(function (d) {
        return d.id === activeDeviceId;
      });
      maskAction.classList.remove('show');
      renameInput.value = dev ? dev.name : '';
      maskRename.classList.add('show');
      renameInput.focus();
    });

    $('#dev-rename-cancel').addEventListener('click', function () {
      renderState('45');
    });

    $('#dev-rename-confirm').addEventListener('click', function () {
      const nextName = renameInput.value.trim();
      if (!nextName) {
        global.AppCommon.showToast('设备名称不能为空');
        return;
      }
      const dev = myDevices.find(function (d) {
        return d.id === activeDeviceId;
      });
      if (dev) {
        dev.name = nextName;
        global.AppCommon.showToast('设备已重命名');
      }
      renderState('45');
    });

    toggleConnBtn.addEventListener('click', function () {
      const dev = myDevices.find(function (d) {
        return d.id === activeDeviceId;
      });
      if (dev) {
        dev.connected = !dev.connected;
        if (dev.connected) {
          dev.syncText = '同步于刚刚';
          global.AppCommon.showToast('已重新连接 ' + dev.name);
        } else {
          global.AppCommon.showToast('已断开 ' + dev.name);
        }
      }
      renderState('45');
    });

    $('#dev-action-delete').addEventListener('click', function () {
      const idx = myDevices.findIndex(function (d) {
        return d.id === activeDeviceId;
      });
      if (idx >= 0) {
        const removed = myDevices.splice(idx, 1)[0];
        // 同步更新可添加列表里的连接状态
        catalogDevices.forEach(function (c) {
          if (c.name === removed.name) c.connected = false;
        });
        global.AppCommon.showToast('已删除 ' + removed.name);
      }
      renderState('45');
    });

    $('#dev-action-cancel').addEventListener('click', function () {
      renderState('45');
    });

    maskAction.addEventListener('click', function (ev) {
      if (ev.target === maskAction) {
        renderState('45');
      }
    });

    // 添加设备页面返回 -> state=45
    $('#dev-add-back-btn').addEventListener('click', function () {
      clearTimeout(scanTimer);
      renderState('45');
    });

    // 添加设备搜索
    addSearchInput.addEventListener('input', function () {
      addSearchKw = addSearchInput.value;
      renderCatalogDevices();
    });

    // 添加设备分类 Tabs
    $all('.dev-add-tab').forEach(function (tabBtn) {
      tabBtn.addEventListener('click', function () {
        $all('.dev-add-tab').forEach(function (b) {
          b.classList.remove('active');
        });
        tabBtn.classList.add('active');
        activeAddTab = tabBtn.getAttribute('data-tab');
        renderCatalogDevices();
      });
    });

    // 点击“连接”设备
    addListEl.addEventListener('click', function (ev) {
      const btn = ev.target.closest('[data-action="connect"]');
      if (!btn || btn.classList.contains('connected')) return;
      const card = btn.closest('.dev-match-card');
      if (!card) return;
      const catId = card.getAttribute('data-id');
      const target = catalogDevices.find(function (c) {
        return c.id === catId;
      });
      if (!target) return;

      target.connected = true;
      const exists = myDevices.some(function (d) {
        return d.name === target.name;
      });
      if (!exists) {
        myDevices.push({
          id: 'dev-' + Date.now(),
          name: target.name,
          connected: true,
          syncText: '同步于刚刚'
        });
      }
      renderCatalogDevices();
      global.AppCommon.showToast('已成功连接 ' + target.name);
    });

    // 查看帮助弹窗关闭
    $('#dev-help-close').addEventListener('click', function () {
      maskHelp.classList.remove('show');
    });
    maskHelp.addEventListener('click', function (ev) {
      if (ev.target === maskHelp) {
        maskHelp.classList.remove('show');
      }
    });

    // 监听外部壳切换状态指令
    global.AppCommon.onExternalStateChange(renderState);

    // 初始渲染
    renderState(global.AppCommon.getState('45'));
  }

  /* ==================== 页面入口自动初始化 ==================== */
  document.addEventListener('DOMContentLoaded', function () {
    initLibraryPage();
    initDevicesPage();
  });
})(window);
