/**
 * 模块6：在线专家咨询与附近医院交互逻辑
 * 支持 experts.html（state 49~56）与 hospitals.html（state 57）
 */
(function (global) {
  'use strict';

  /**
   * 专家数据集
   * 前 3 条在默认状态下完全还原原型 49_在线专家.png，同时支持省市/科室/排序/搜索真实过滤
   */
  const EXPERTS_DATA = [
    {
      id: 'exp-1',
      initial: 'Z',
      name: '张医师',
      title: '内科主治医师',
      city: '北京',
      department: '内科',
      ratingText: '4.9',
      ratingScore: 4.95,
      consultText: '2000+',
      consultCount: 2860,
      years: '15年',
      bio: '张医生专注于内科疾病诊治15年，擅长高血压、糖尿病、冠心病等慢性病的诊疗和管理。曾在多家三甲医院任职，发表学术论文20余篇，获得多项医疗创新奖项。',
      skills: ['内分泌疾病', '心血管疾病', '糖尿病管理', '高血压管理']
    },
    {
      id: 'exp-2',
      initial: 'Z',
      name: '张医师',
      title: '内科主治医师',
      city: '上海',
      department: '内科',
      ratingText: '4.9',
      ratingScore: 4.92,
      consultText: '2000+',
      consultCount: 2420,
      years: '15年',
      bio: '张医生专注于内科疾病诊治15年，擅长高血压、糖尿病、冠心病等慢性病的诊疗和管理。曾在多家三甲医院任职，发表学术论文20余篇，获得多项医疗创新奖项。',
      skills: ['内分泌疾病', '心血管疾病', '糖尿病管理', '高血压管理']
    },
    {
      id: 'exp-3',
      initial: 'Z',
      name: '张医师',
      title: '内科主治医师',
      city: '北京',
      department: '内科',
      ratingText: '4.9',
      ratingScore: 4.9,
      consultText: '2000+',
      consultCount: 2150,
      years: '15年',
      bio: '张医生专注于内科疾病诊治15年，擅长高血压、糖尿病、冠心病等慢性病的诊疗和管理。曾在多家三甲医院任职，发表学术论文20余篇，获得多项医疗创新奖项。',
      skills: ['内分泌疾病', '心血管疾病', '糖尿病管理', '高血压管理']
    },
    {
      id: 'exp-4',
      initial: 'L',
      name: '李医师',
      title: '外科副主任医师',
      city: '北京',
      department: '外科',
      ratingText: '4.8',
      ratingScore: 4.88,
      consultText: '1800+',
      consultCount: 1850,
      years: '12年',
      bio: '李医生从事普外科及微创外科临床工作12年，熟悉常见外伤处理、骨关节疼痛评估及术后康复指导，临床经验丰富。',
      skills: ['微创外科', '创伤急救', '骨关节康复', '术后护理']
    },
    {
      id: 'exp-5',
      initial: 'W',
      name: '王医师',
      title: '妇产科主治医师',
      city: '上海',
      department: '妇产科',
      ratingText: '4.9',
      ratingScore: 4.94,
      consultText: '1600+',
      consultCount: 1640,
      years: '10年',
      bio: '王医生专注于女性健康管理、孕期营养指导与常见妇科问题诊疗，耐心细致，深受患者信赖。',
      skills: ['孕产保健', '内分泌调理', '妇科常见病', '备孕指导']
    },
    {
      id: 'exp-6',
      initial: 'C',
      name: '陈医师',
      title: '儿科副主任医师',
      city: '北京',
      department: '儿科',
      ratingText: '5.0',
      ratingScore: 4.98,
      consultText: '3000+',
      consultCount: 3120,
      years: '16年',
      bio: '陈医生擅长儿童发热、呼吸道感染、过敏性鼻炎及生长发育评估，善于与家长沟通科学育儿护理方案。',
      skills: ['儿童发热', '小儿呼吸', '生长发育', '过敏防护']
    },
    {
      id: 'exp-7',
      initial: 'Z',
      name: '周医师',
      title: '皮肤科主治医师',
      city: '上海',
      department: '皮肤科',
      ratingText: '4.8',
      ratingScore: 4.85,
      consultText: '1500+',
      consultCount: 1520,
      years: '9年',
      bio: '周医生擅长湿疹、荨麻疹、痤疮及季节性皮炎等常见皮肤问题的精准分型与日常护肤指导。',
      skills: ['湿疹皮炎', '痤疮治疗', '皮肤过敏', '科学护肤']
    },
    {
      id: 'exp-8',
      initial: 'L',
      name: '刘医师',
      title: '眼科主治医师',
      city: '北京',
      department: '眼科',
      ratingText: '4.9',
      ratingScore: 4.91,
      consultText: '1200+',
      consultCount: 1280,
      years: '11年',
      bio: '刘医生专注于干眼症、视疲劳、屈光不正及常见眼表疾病的在线咨询与用眼保健建议。',
      skills: ['干眼症', '视疲劳缓解', '近视防控', '眼表炎症']
    },
    {
      id: 'exp-9',
      initial: 'S',
      name: '孙医师',
      title: '口腔科主治医师',
      city: '上海',
      department: '口腔科',
      ratingText: '4.8',
      ratingScore: 4.83,
      consultText: '1100+',
      consultCount: 1120,
      years: '8年',
      bio: '孙医生擅长牙周炎、智齿冠周炎、龋齿预防及日常口腔护理指导，解答各类牙痛急性期处理方法。',
      skills: ['牙周护理', '智齿评估', '龋齿预防', '口腔黏膜']
    },
    {
      id: 'exp-10',
      initial: 'W',
      name: '吴医师',
      title: '中医科主任医师',
      city: '北京',
      department: '中医科',
      ratingText: '4.9',
      ratingScore: 4.96,
      consultText: '2500+',
      consultCount: 2560,
      years: '20年',
      bio: '吴医生从事中医临床20年，擅长失眠调理、脾胃虚弱、亚健康体质辨识及四季养生调护。',
      skills: ['失眠调理', '脾胃养护', '体质辨识', '慢病调理']
    }
  ];

  /**
   * 附近医院数据集（初始展示前 2 条，与 57_附近医院.png 保持一致）
   */
  const INITIAL_HOSPITALS = [
    {
      id: 'hosp-1',
      name: '协和医院',
      address: '北京市东城区帅府园一号',
      phone: '010-69156114',
      hours: '24小时',
      distance: '1.2KM'
    },
    {
      id: 'hosp-2',
      name: '协和医院',
      address: '北京市东城区帅府园一号',
      phone: '010-69156114',
      hours: '24小时',
      distance: '1.2KM'
    }
  ];

  const EXTRA_HOSPITALS = [
    {
      id: 'hosp-3',
      name: '北京同仁医院',
      address: '北京市东城区东交民巷1号',
      phone: '010-58266699',
      hours: '08:00-17:00',
      distance: '1.8KM'
    },
    {
      id: 'hosp-4',
      name: '北京医院',
      address: '北京市东城区大华路1号',
      phone: '010-85132266',
      hours: '24小时',
      distance: '2.1KM'
    }
  ];

  /**
   * 安全返回上一页或回到 AI 问诊主界面 (state=11)
   */
  function navigateBackToAiChat() {
    const ref = document.referrer || '';
    if (global.history.length > 1 && ref.indexOf('ai-chat.html') !== -1) {
      global.history.back();
      return;
    }
    AppCommon.goPage('ai-chat.html', '11');
  }

  /**
   * 简单 HTML 转义，避免用户输入注入
   * @param {string} text
   * @returns {string}
   */
  function escapeHtml(text) {
    return String(text)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  /* ==================== 在线专家模块 (experts.html) ==================== */
  function initExpertsPage() {
    const appState = {
      stateCode: '49',
      city: '全国',
      department: '科室',
      sort: '综合排序',
      keyword: '',
      showAll: false,
      activeExpert: EXPERTS_DATA[0],
      points: 10,
      messages: [
        {
          sender: 'doctor',
          text: '您好！我是张医生，很高兴为您服务。请问有什么可以帮您？'
        },
        {
          sender: 'user',
          text: '医生您好，我最近总感觉头晕，该怎么办？'
        }
      ]
    };

    const viewList = document.getElementById('viewList');
    const viewConsult = document.getElementById('viewConsult');
    const viewDetail = document.getElementById('viewDetail');

    const searchInput = document.getElementById('expertSearchInput');
    const filterTabs = document.querySelectorAll('.eh-filter-tab');
    const dropdownMask = document.getElementById('dropdownMask');
    const dropdownPanel = document.getElementById('dropdownPanel');
    const expertListEl = document.getElementById('expertList');
    const loadMoreEl = document.getElementById('expertLoadMore');

    const consultDocCardEl = document.getElementById('consultDocCard');
    const chatListEl = document.getElementById('consultChatList');
    const consultScrollEl = document.getElementById('consultScroll');
    const consultInput = document.getElementById('consultInput');
    const consultSendBtn = document.getElementById('consultSendBtn');
    const pointsDisplayEl = document.getElementById('pointsNumDisplay');
    const modalMask = document.getElementById('consultModalMask');
    const modalCostSheet = document.getElementById('modalCostSheet');
    const modalPointsSheet = document.getElementById('modalPointsSheet');
    const modalAvailablePointsEl = document.getElementById('modalAvailablePoints');
    const modalBalanceValEl = document.getElementById('modalBalanceVal');

    const detailBodyEl = document.getElementById('detailBody');

    /**
     * 获取当前过滤与排序后的医生列表
     */
    function getFilteredExperts() {
      const kw = appState.keyword.trim().toLowerCase();
      let list = EXPERTS_DATA.filter(function (item) {
        if (appState.city !== '全国' && item.city !== appState.city) {
          return false;
        }
        if (appState.department !== '科室' && item.department !== appState.department) {
          return false;
        }
        if (kw) {
          const hay = (
            item.name +
            item.title +
            item.department +
            item.city +
            item.skills.join('')
          ).toLowerCase();
          if (hay.indexOf(kw) === -1) return false;
        }
        return true;
      });

      if (appState.sort === '问诊量') {
        list = list.slice().sort(function (a, b) {
          return b.consultCount - a.consultCount;
        });
      } else if (appState.sort === '评分从高到低') {
        list = list.slice().sort(function (a, b) {
          return b.ratingScore - a.ratingScore;
        });
      }

      return list;
    }

    /**
     * 渲染筛选栏文案与选中高亮
     */
    function renderFilterBar() {
      const activeType =
        appState.stateCode === '50'
          ? 'city'
          : appState.stateCode === '51'
          ? 'department'
          : appState.stateCode === '52'
          ? 'sort'
          : '';

      filterTabs.forEach(function (btn) {
        const type = btn.getAttribute('data-filter');
        const labelEl = btn.querySelector('.eh-filter-label');
        if (type === 'city') labelEl.textContent = appState.city;
        if (type === 'department') labelEl.textContent = appState.department;
        if (type === 'sort') labelEl.textContent = appState.sort;

        if (type === activeType) {
          btn.classList.add('active');
        } else {
          btn.classList.remove('active');
        }
      });
    }

    /**
     * 渲染下拉筛选浮层（50: 省市, 51: 科室, 52: 排序）
     */
    function renderDropdown() {
      const code = appState.stateCode;
      if (code !== '50' && code !== '51' && code !== '52') {
        dropdownMask.classList.remove('show');
        dropdownPanel.classList.remove('show');
        dropdownPanel.innerHTML = '';
        return;
      }

      dropdownMask.classList.add('show');
      dropdownPanel.classList.add('show');

      if (code === '50') {
        const cities = ['全国', '北京', '上海'];
        dropdownPanel.innerHTML =
          '<div class="eh-option-list">' +
          cities
            .map(function (c) {
              const selected = appState.city === c ? ' selected' : '';
              return (
                '<button type="button" class="eh-option-row' +
                selected +
                '" data-opt-type="city" data-opt-val="' +
                c +
                '">' +
                '<span>' +
                c +
                '</span>' +
                '<span class="eh-check" aria-hidden="true">' +
                '<svg width="18" height="18" viewBox="0 0 24 24" fill="none">' +
                '<path d="M5 12.5l4.5 4.5L19 7.5" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"/>' +
                '</svg></span></button>'
              );
            })
            .join('') +
          '</div>';
      } else if (code === '51') {
        const depts = [
          '科室',
          '内科',
          '外科',
          '妇产科',
          '儿科',
          '皮肤科',
          '眼科',
          '口腔科',
          '中医科'
        ];
        dropdownPanel.innerHTML =
          '<div class="eh-dept-grid">' +
          depts
            .map(function (d) {
              const selected = appState.department === d ? ' selected' : '';
              return (
                '<button type="button" class="eh-dept-btn' +
                selected +
                '" data-opt-type="department" data-opt-val="' +
                d +
                '">' +
                d +
                '</button>'
              );
            })
            .join('') +
          '</div>';
      } else if (code === '52') {
        const sorts = ['综合排序', '问诊量', '评分从高到低'];
        dropdownPanel.innerHTML =
          '<div class="eh-option-list">' +
          sorts
            .map(function (s) {
              const selected = appState.sort === s ? ' selected' : '';
              return (
                '<button type="button" class="eh-option-row' +
                selected +
                '" data-opt-type="sort" data-opt-val="' +
                s +
                '">' +
                '<span>' +
                s +
                '</span>' +
                '<span class="eh-check" aria-hidden="true">' +
                '<svg width="18" height="18" viewBox="0 0 24 24" fill="none">' +
                '<path d="M5 12.5l4.5 4.5L19 7.5" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"/>' +
                '</svg></span></button>'
              );
            })
            .join('') +
          '</div>';
      }
    }

    /**
     * 渲染医生列表卡片
     */
    function renderExpertList() {
      const filtered = getFilteredExperts();
      const visible = appState.showAll ? filtered : filtered.slice(0, 3);

      if (visible.length === 0) {
        expertListEl.innerHTML =
          '<div class="eh-empty-tip">暂无符合条件的专家，请调整筛选条件</div>';
        loadMoreEl.style.display = 'none';
        return;
      }

      expertListEl.innerHTML = visible
        .map(function (doc) {
          return (
            '<div class="eh-expert-card" data-expert-id="' +
            doc.id +
            '">' +
            '<div class="eh-avatar">' +
            escapeHtml(doc.initial) +
            '</div>' +
            '<div class="eh-expert-info">' +
            '<div class="eh-expert-top">' +
            '<div>' +
            '<div class="eh-expert-name">' +
            escapeHtml(doc.name) +
            '</div>' +
            '<div class="eh-expert-title">' +
            escapeHtml(doc.title) +
            '</div>' +
            '</div>' +
            '<button type="button" class="eh-btn-consult-sm" data-consult-id="' +
            doc.id +
            '">立即咨询</button>' +
            '</div>' +
            '<div class="eh-expert-meta">' +
            '<span class="eh-expert-rating">' +
            '<svg width="15" height="15" viewBox="0 0 24 24" fill="#F7BA1E">' +
            '<path d="M12 2.5l2.93 5.94 6.56.95-4.74 4.62 1.12 6.53L12 17.45l-5.87 3.09 1.12-6.53L2.51 9.39l6.56-.95L12 2.5z"/>' +
            '</svg>' +
            '<span>' +
            escapeHtml(doc.ratingText) +
            '</span>' +
            '</span>' +
            '<span>问诊量: ' +
            escapeHtml(doc.consultText) +
            '</span>' +
            '</div>' +
            '</div>' +
            '</div>'
          );
        })
        .join('');

      loadMoreEl.style.display = 'block';
      loadMoreEl.textContent =
        appState.showAll || filtered.length <= 3 ? '已显示全部专家' : '点击加载更多';
    }

    /**
     * 渲染咨询页医生卡片、积分显示和聊天气泡 (53~55)
     */
    function renderConsultView() {
      const doc = appState.activeExpert || EXPERTS_DATA[0];
      pointsDisplayEl.textContent = String(appState.points);
      modalAvailablePointsEl.textContent = String(appState.points);
      modalBalanceValEl.textContent = String(appState.points);

      consultDocCardEl.innerHTML =
        '<div class="eh-avatar">' +
        escapeHtml(doc.initial) +
        '</div>' +
        '<div class="eh-doc-card-mid">' +
        '<div class="eh-doc-card-name">' +
        escapeHtml(doc.name) +
        '</div>' +
        '<div class="eh-doc-card-role">' +
        escapeHtml(doc.title) +
        '</div>' +
        '<button type="button" class="eh-doc-detail-link" id="btnGoDetail">查看详情</button>' +
        '</div>' +
        '<div class="eh-doc-actions">' +
        '<button type="button" class="eh-doc-action-btn" id="btnVoiceConsult" aria-label="语音咨询">' +
        '<svg width="20" height="20" viewBox="0 0 24 24" fill="currentColor">' +
        '<path d="M6.62 10.79a15.05 15.05 0 0 0 6.59 6.59l2.2-2.2a1 1 0 0 1 1.02-.24c1.12.37 2.33.57 3.57.57a1 1 0 0 1 1 1V20a1 1 0 0 1-1 1C10.61 21 3 13.39 3 4a1 1 0 0 1 1-1h3.5a1 1 0 0 1 1 1c0 1.24.2 2.45.57 3.57a1 1 0 0 1-.25 1.02l-2.2 2.2z"/>' +
        '</svg>' +
        '</button>' +
        '<button type="button" class="eh-doc-action-btn" id="btnVideoConsult" aria-label="视频咨询">' +
        '<svg width="22" height="22" viewBox="0 0 24 24" fill="currentColor">' +
        '<path d="M17 10.5V7a2 2 0 0 0-2-2H5a2 2 0 0 0-2 2v10a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-3.5l4 4v-11l-4 4z"/>' +
        '</svg>' +
        '</button>' +
        '</div>';

      chatListEl.innerHTML = appState.messages
        .map(function (msg) {
          if (msg.sender === 'doctor') {
            return (
              '<div class="eh-msg-row doctor">' +
              '<div class="eh-avatar sm">' +
              escapeHtml(doc.initial) +
              '</div>' +
              '<div class="eh-bubble doctor">' +
              escapeHtml(msg.text) +
              '</div>' +
              '</div>'
            );
          }
          return (
            '<div class="eh-msg-row user">' +
            '<div class="eh-bubble user">' +
            escapeHtml(msg.text) +
            '</div>' +
            '</div>'
          );
        })
        .join('');

      // 弹窗状态显隐控制 (54 / 55)
      if (appState.stateCode === '54') {
        modalMask.classList.add('show');
        modalCostSheet.style.display = 'block';
        modalPointsSheet.style.display = 'none';
      } else if (appState.stateCode === '55') {
        modalMask.classList.add('show');
        modalCostSheet.style.display = 'none';
        modalPointsSheet.style.display = 'block';
      } else {
        modalMask.classList.remove('show');
        modalCostSheet.style.display = 'none';
        modalPointsSheet.style.display = 'none';
      }
    }

    /**
     * 渲染专家详情页 (56)
     */
    function renderDetailView() {
      const doc = appState.activeExpert || EXPERTS_DATA[0];
      detailBodyEl.innerHTML =
        '<div class="eh-detail-header">' +
        '<div class="eh-avatar lg">' +
        escapeHtml(doc.initial) +
        '</div>' +
        '<div>' +
        '<div class="eh-detail-name">' +
        escapeHtml(doc.name) +
        '</div>' +
        '<div class="eh-detail-role">' +
        escapeHtml(doc.title) +
        '</div>' +
        '</div>' +
        '</div>' +
        '<div class="eh-stat-grid">' +
        '<div class="eh-stat-card">' +
        '<div class="eh-stat-num">' +
        escapeHtml(doc.years) +
        '</div>' +
        '<div class="eh-stat-label">从医经验</div>' +
        '</div>' +
        '<div class="eh-stat-card">' +
        '<div class="eh-stat-num">' +
        escapeHtml(doc.ratingText) +
        '分</div>' +
        '<div class="eh-stat-label">用户评分</div>' +
        '</div>' +
        '<div class="eh-stat-card">' +
        '<div class="eh-stat-num">' +
        escapeHtml(doc.consultText) +
        '</div>' +
        '<div class="eh-stat-label">问诊人数</div>' +
        '</div>' +
        '</div>' +
        '<div class="eh-bio-card">' +
        escapeHtml(doc.bio) +
        '</div>' +
        '<div class="eh-skill-tags">' +
        doc.skills
          .map(function (skill) {
            return '<span class="eh-skill-tag">' + escapeHtml(skill) + '</span>';
          })
          .join('') +
        '</div>';
    }

    /**
     * 发送问诊消息并模拟专家回复
     * @param {string} rawText
     */
    function sendConsultMessage(rawText) {
      const text = (rawText || '').trim();
      if (!text) {
        AppCommon.showToast('请输入您想咨询的问题');
        return;
      }
      appState.messages.push({ sender: 'user', text: text });
      consultInput.value = '';
      renderConsultView();
      consultScrollEl.scrollTop = consultScrollEl.scrollHeight;

      const doc = appState.activeExpert || EXPERTS_DATA[0];
      setTimeout(function () {
        let reply =
          '收到您的描述。建议先注意休息和饮食清淡，如症状持续建议结合近期体检指标进一步评估。';
        if (text.indexOf('感冒') !== -1 || text.indexOf('发烧') !== -1) {
          reply =
            '如体温未超过38.5℃可先物理降温、多喝温水；若持续高热或伴明显乏力，建议及时线下就诊。';
        } else if (text.indexOf('高血压') !== -1) {
          reply =
            '高血压日常建议低盐低脂饮食（每日食盐＜5g），规律监测早晚血压，切勿擅自停用降压药。';
        } else if (text.indexOf('糖尿病') !== -1) {
          reply =
            '糖尿病患者应注意控制精制碳水摄入，少量多餐并坚持适度有氧运动，定期监测空腹与餐后血糖。';
        } else if (text.indexOf('失眠') !== -1) {
          reply =
            '建议保持规律作息，睡前1小时远离电子屏幕，避免浓茶和咖啡，必要时可配合深呼吸放松助眠。';
        }
        appState.messages.push({
          sender: 'doctor',
          text: doc.name.slice(0, 1) + '医生建议：' + reply
        });
        renderConsultView();
        consultScrollEl.scrollTop = consultScrollEl.scrollHeight;
      }, 450);
    }

    /**
     * 统一切换视图状态（支持 49~56）
     * @param {string} code
     * @param {boolean} [skipNotify]
     */
    function renderState(code, skipNotify) {
      const normalized = AppCommon.normalizeState(code || '49');
      const valid = ['49', '50', '51', '52', '53', '54', '55', '56'];
      appState.stateCode = valid.indexOf(normalized) !== -1 ? normalized : '49';

      viewList.classList.remove('active');
      viewConsult.classList.remove('active');
      viewDetail.classList.remove('active');

      if (['49', '50', '51', '52'].indexOf(appState.stateCode) !== -1) {
        viewList.classList.add('active');
        renderFilterBar();
        renderExpertList();
        renderDropdown();
      } else if (['53', '54', '55'].indexOf(appState.stateCode) !== -1) {
        viewConsult.classList.add('active');
        renderConsultView();
      } else if (appState.stateCode === '56') {
        viewDetail.classList.add('active');
        renderDetailView();
      }

      if (!skipNotify) {
        AppCommon.notifyParentState(appState.stateCode);
      }
    }

    // ==================== 事件绑定 ====================
    // 列表页返回
    document.getElementById('btnListBack').addEventListener('click', navigateBackToAiChat);

    // 搜索框实时过滤
    searchInput.addEventListener('input', function () {
      appState.keyword = searchInput.value;
      renderExpertList();
    });

    // 3 栏筛选点击切换
    filterTabs.forEach(function (tab) {
      tab.addEventListener('click', function () {
        const type = tab.getAttribute('data-filter');
        const targetMap = { city: '50', department: '51', sort: '52' };
        const target = targetMap[type];
        if (appState.stateCode === target) {
          renderState('49');
        } else {
          renderState(target);
        }
      });
    });

    // 点击筛选遮罩关闭浮层
    dropdownMask.addEventListener('click', function () {
      renderState('49');
    });

    // 下拉选项点击（事件委托）
    dropdownPanel.addEventListener('click', function (ev) {
      const btn = ev.target.closest('[data-opt-type]');
      if (!btn) return;
      const type = btn.getAttribute('data-opt-type');
      const val = btn.getAttribute('data-opt-val');
      if (type === 'city') appState.city = val;
      if (type === 'department') appState.department = val;
      if (type === 'sort') appState.sort = val;
      renderState('49');
    });

    // 列表点击“立即咨询”
    expertListEl.addEventListener('click', function (ev) {
      const consultBtn = ev.target.closest('[data-consult-id]');
      if (!consultBtn) return;
      const id = consultBtn.getAttribute('data-consult-id');
      const found = EXPERTS_DATA.find(function (item) {
        return item.id === id;
      });
      if (found) {
        appState.activeExpert = found;
        appState.messages[0] = {
          sender: 'doctor',
          text:
            '您好！我是' +
            found.name.slice(0, 1) +
            '医生，很高兴为您服务。请问有什么可以帮您？'
        };
      }
      renderState('53');
    });

    // 点击加载更多
    loadMoreEl.addEventListener('click', function () {
      const filtered = getFilteredExperts();
      if (!appState.showAll && filtered.length > 3) {
        appState.showAll = true;
        renderExpertList();
      } else {
        AppCommon.showToast('已展示全部符合条件的专家');
      }
    });

    // 咨询页返回到列表
    document.getElementById('btnConsultBack').addEventListener('click', function () {
      renderState('49');
    });

    // 咨询页右上角积分按钮 -> state=55
    document.getElementById('btnPointsBadge').addEventListener('click', function () {
      renderState('55');
    });

    // 咨询页医生卡片内部点击（事件委托：查看详情、语音/视频按钮）
    consultDocCardEl.addEventListener('click', function (ev) {
      if (ev.target.closest('#btnGoDetail')) {
        renderState('56');
        return;
      }
      if (ev.target.closest('#btnVoiceConsult') || ev.target.closest('#btnVideoConsult')) {
        renderState('54');
      }
    });

    // 快捷问题胶囊点击发送
    document.getElementById('quickQuestionTags').addEventListener('click', function (ev) {
      const pill = ev.target.closest('.eh-quick-pill');
      if (!pill) return;
      sendConsultMessage(pill.textContent);
    });

    // 发送按钮与回车发送
    consultSendBtn.addEventListener('click', function () {
      sendConsultMessage(consultInput.value);
    });
    consultInput.addEventListener('keydown', function (ev) {
      if (ev.key === 'Enter') {
        ev.preventDefault();
        sendConsultMessage(consultInput.value);
      }
    });

    // 弹窗关闭按钮与遮罩点击
    document.getElementById('btnCloseCostSheet').addEventListener('click', function () {
      renderState('53');
    });
    document.getElementById('btnClosePointsSheet').addEventListener('click', function () {
      renderState('53');
    });
    modalMask.addEventListener('click', function (ev) {
      if (ev.target === modalMask) {
        renderState('53');
      }
    });

    // 54 弹窗“立即咨询”扣除积分
    document.getElementById('btnConfirmCostConsult').addEventListener('click', function () {
      if (appState.points >= 10) {
        appState.points -= 10;
        renderState('53');
        AppCommon.showToast('已发起语音/视频咨询，消耗10积分');
      } else {
        AppCommon.showToast('当前可用积分不足，请先获取积分');
        renderState('55');
      }
    });

    // 55 弹窗“升级订阅用户 ¥19.9/月”
    document.getElementById('btnUpgradeVip').addEventListener('click', function () {
      appState.points += 300;
      renderState('53');
      AppCommon.showToast('订阅开通成功，已赠送300积分');
    });

    // 56 详情页返回与底部立即咨询
    document.getElementById('btnDetailBack').addEventListener('click', function () {
      renderState('53');
    });
    document.getElementById('btnDetailConsult').addEventListener('click', function () {
      renderState('53');
    });

    // 注册外部预览壳状态同步回调
    AppCommon.onExternalStateChange(function (code) {
      renderState(code, true);
    });

    // 首次读取 ?state= 参数初始化
    renderState(AppCommon.getState('49'));
  }

  /* ==================== 附近医院模块 (hospitals.html) ==================== */
  function initHospitalsPage() {
    const state = {
      hospitals: INITIAL_HOSPITALS.slice(),
      loadedMore: false
    };

    const countEl = document.getElementById('hospitalCountNum');
    const listEl = document.getElementById('hospitalList');
    const loadMoreEl = document.getElementById('hospitalLoadMore');

    /**
     * 渲染附近医院卡片列表 (57)
     */
    function renderHospitals() {
      countEl.textContent = String(state.hospitals.length);
      listEl.innerHTML = state.hospitals
        .map(function (item) {
          return (
            '<div class="eh-hospital-card" data-hospital-id="' +
            item.id +
            '">' +
            '<div class="eh-hospital-name">' +
            escapeHtml(item.name) +
            '</div>' +
            '<div class="eh-hospital-meta-row">' +
            '<div class="eh-hospital-info">' +
            '<div>地址：' +
            escapeHtml(item.address) +
            '</div>' +
            '<div>电话：' +
            escapeHtml(item.phone) +
            '</div>' +
            '<div>营业时间：' +
            escapeHtml(item.hours) +
            '</div>' +
            '</div>' +
            '<div class="eh-hospital-dist">' +
            '<svg width="16" height="16" viewBox="0 0 24 24" fill="#4E5969">' +
            '<path d="M12 2C8.13 2 5 5.13 5 9c0 5.25 7 13 7 13s7-7.75 7-13c0-3.87-3.13-7-7-7zm0 9.5a2.5 2.5 0 1 1 0-5 2.5 2.5 0 0 1 0 5z"/>' +
            '</svg>' +
            '<span>' +
            escapeHtml(item.distance) +
            '</span>' +
            '</div>' +
            '</div>' +
            '<div class="eh-hospital-actions">' +
            '<button type="button" class="eh-hospital-btn" data-action="register" data-name="' +
            escapeHtml(item.name) +
            '">' +
            '<svg width="17" height="17" viewBox="0 0 24 24" fill="none">' +
            '<rect x="3" y="3" width="18" height="18" rx="3.5" fill="#FFFFFF"/>' +
            '<path d="M12 7.5v9M7.5 12h9" stroke="#165DFF" stroke-width="2.4" stroke-linecap="round"/>' +
            '</svg>' +
            '<span>去挂号</span>' +
            '</button>' +
            '<button type="button" class="eh-hospital-btn" data-action="navigate" data-name="' +
            escapeHtml(item.name) +
            '" data-dist="' +
            escapeHtml(item.distance) +
            '">' +
            '<svg width="17" height="17" viewBox="0 0 24 24" fill="#FFFFFF">' +
            '<path d="M21.5 3.5L3 10.6c-.9.35-.86 1.63.06 1.92l7.15 2.27 2.27 7.15c.29.92 1.57.96 1.92.06L21.5 3.5z"/>' +
            '</svg>' +
            '<span>导航前往</span>' +
            '</button>' +
            '</div>' +
            '</div>'
          );
        })
        .join('');

      loadMoreEl.textContent = state.loadedMore ? '已加载全部附近医院' : '点击加载更多';
    }

    document.getElementById('btnHospitalBack').addEventListener('click', navigateBackToAiChat);

    listEl.addEventListener('click', function (ev) {
      const btn = ev.target.closest('[data-action]');
      if (!btn) return;
      const action = btn.getAttribute('data-action');
      const name = btn.getAttribute('data-name');
      if (action === 'register') {
        AppCommon.showToast('正在前往【' + name + '】预约挂号');
      } else if (action === 'navigate') {
        const dist = btn.getAttribute('data-dist');
        AppCommon.showToast('已开始导航前往【' + name + '】（' + dist + '）');
      }
    });

    loadMoreEl.addEventListener('click', function () {
      if (!state.loadedMore) {
        state.hospitals = state.hospitals.concat(EXTRA_HOSPITALS);
        state.loadedMore = true;
        renderHospitals();
      } else {
        AppCommon.showToast('已展示全部附近医院');
      }
    });

    function renderState(code, skipNotify) {
      const normalized = AppCommon.normalizeState(code || '57');
      renderHospitals();
      if (!skipNotify) {
        AppCommon.notifyParentState(normalized || '57');
      }
    }

    AppCommon.onExternalStateChange(function (code) {
      renderState(code, true);
    });

    renderState(AppCommon.getState('57'));
  }

  // 根据页面标识自动启动对应控制器
  document.addEventListener('DOMContentLoaded', function () {
    const shell = document.querySelector('.app-shell');
    const pageType = shell ? shell.getAttribute('data-page') : '';
    if (pageType === 'experts') {
      initExpertsPage();
    } else if (pageType === 'hospitals') {
      initHospitalsPage();
    }
  });
})(window);
