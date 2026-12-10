(() => {
  const STAGE_ITEMS = [
    {
      src: 'assets/hero-chrome-mode6.webp',
      en: 'Chrome confined cleanly to upper 67% (mode=6) + Titan 2 keyboard-surface scroll.',
      zh: 'Chrome 精準限縮於上方 67%（mode=6），直接在鍵盤表面滑動捲動網頁。'
    },
    {
      src: 'assets/feature-wave-home.webp',
      en: 'OLED Home Launcher with Niagara-style right-edge Gaussian A–Z haptic wave scrubber.',
      zh: '純黑 OLED 桌面搭配右側 Niagara 風格高斯波浪字母條與震動定位。'
    },
    {
      src: 'assets/feature-uhid-termux.webp',
      en: 'Kernel /dev/uhid virtual physical keyboard typing in Termux + Spacebar cursor scrub + Ctrl+L.',
      zh: '內核級 /dev/uhid 虛擬實體鍵盤直打 Termux、空白鍵滑動游標與 Ctrl+L。'
    },
    {
      src: 'assets/feature-calculator.webp',
      en: '177/200 tested apps (including Samsung Calculator, Gallery, Clock) resize above the deck.',
      zh: '實測 200 個應用中有 177 個（含三星計算機、相簿、時鐘）可直接縮進上方視口。'
    },
    {
      src: 'assets/feature-recents-autohide.webp',
      en: 'Honest OS limits: Recents, Camera & Settings auto-hide the deck cleanly with zero blocking.',
      zh: '誠實面對系統邊界：多任務卡片、相機與系統設定自動隱藏鍵盤、完全不擋按鈕。'
    },
    {
      src: 'assets/feature-gboard-handoff.webp',
      en: 'Auto-detaches /dev/uhid in fullscreen/allowlist apps so native Gboard pops up on demand.',
      zh: '進入全螢幕或白名單應用自動卸載 /dev/uhid，點搜尋框立刻彈出完整原生 Gboard。'
    }
  ];

  const SIM_MODES = {
    mode6: {
      full: false,
      deckHidden: false,
      badges: ['mode=6 [0,0][1440,2090]', '/dev/uhid ATTACHED', 'softIme=0'],
      warn: false,
      enTitle: 'Chrome / WeChat / Termux / Gallery (177/200 apps)',
      zhTitle: 'Chrome / 微信 / Termux / 相簿（實測 177/200 款 App）',
      enBody: 'Upper app gets real window bounds above the keyboard. Tap keys below to test the cosplaying physical deck.',
      zhBody: '上方 App 拿到真實視窗邊界不遮擋底部列。可直接點下方按鍵體驗「軟體假裝實體鍵盤」。'
    },
    settings: {
      full: true,
      deckHidden: true,
      badges: ['mode=1 FULLSCREEN', 'HIDE_NON_SYSTEM_OVERLAY', '/dev/uhid DETACHED -> Gboard'],
      warn: true,
      enTitle: 'System Settings / SAF File Picker / Permission Dialogs',
      zhTitle: '系統設定 / SAF 檔案選擇器 / 權限確認視窗',
      enBody: 'Android blocks non-root touchable overlays here. KeyDeck steps aside cleanly and detaches /dev/uhid so native Gboard pops up automatically.',
      zhBody: 'Android 防劫持機制會攔截免 root 懸浮觸控。KeyDeck 主動退場全螢幕並卸載 /dev/uhid，讓原生 Gboard 自動彈出。'
    },
    camera: {
      full: true,
      deckHidden: true,
      badges: ['mode=1 FULLSCREEN', 'OEM REFUSES MULTI-WINDOW', 'Recents / Camera / Pay'],
      warn: true,
      enTitle: 'Recents Overview / Samsung Camera / AR Drawing / Pay',
      zhTitle: '多任務卡片 / 三星相機 / AR 塗鴉 / Samsung Pay',
      enBody: 'Some system surfaces and OEM apps explicitly refuse multi-window in code. KeyDeck auto-hides so nothing gets blocked or broken.',
      zhBody: '系統多工頁與部分三星 App 在程式碼裡主動拒絕分屏，KeyDeck 自動讓位不擋畫面。'
    }
  };

  const I18N_ZH = {
    'nav.features': '核心亮點',
    'nav.simulator': '原理模擬',
    'nav.limits': '誠實邊界',
    'nav.gallery': '實機截圖',
    'nav.install': '快速體驗',
    'hero.eyebrow': '免 Root Android · 軟體硬裝實體鍵盤 · GPL-3.0 開源',
    'hero.titleLead': '用純軟體在直板玻璃機上，',
    'hero.titleAccent': 'Cosplay 一台黑莓實體鍵盤手機。',
    'hero.lead': 'KeyDeck 把你手上的高長 Android 手機切成兩半：上方 67% 讓 App 在真實 Display-0 視窗裡乖乖讓位，下方 33% 常駐一塊走 Linux 內核 /dev/uhid 的虛擬「實體鍵盤」。不用 Root、不刷機，當然——系統設定、多任務卡片跟相機這種管不動的，它也老老實實全螢幕讓位。',
    'hero.download': '下載 APK (v0.5.0)',
    'hero.github': 'GitHub 原始碼',
    'hero.hub': '更多作品 ↗',
    'stat.1': 'S24U 實測正常縮進上方',
    'stat.2': '免 Root · ADB / Shizuku 即可',
    'stat.3': '真 Linux 內核實體鍵盤驅動',
    'feat.kicker': '所有亮點一次看',
    'feat.title': '一塊不肯收起來的鍵盤，到底塞了多少怪東西',
    'feat.sub': '靈感來自 BlackBerry Passport / KEY2 與 Unihertz Titan 2，在 Samsung Galaxy S24 Ultra（Android 17 / One UI 9.0）200 款實裝應用上逐一磨出來的非 Root 實驗。',
    'f1.title': 'Display-0 原生 mode=6 視口',
    'f1.desc': '透過 IWindowOrganizerController 直接設定前景任務邊界，沒有自由視窗標題列、不破 FLAG_SECURE，保留原生 120Hz 與狀態列。',
    'f2.title': '/dev/uhid 內核級實體鍵盤',
    'f2.desc': '直接註冊成 Linux 實體藍牙鍵盤，讓原生 Gboard / Fcitx5 / Rime 自動切進物理鍵盤模式（小鶴雙拼、選詞、Ctrl+C/V/L、Esc、Tab、方向鍵通通可用）。',
    'f3.title': 'Titan 2 風格鍵盤觸控板捲動',
    'f3.desc': '手指直接在 QWERTY 鍵帽表面上下滑就能捲動上方網頁、社群或終端，左右滑動空白鍵精準逐字移游標。',
    'f4.title': 'OLED 鍵盤桌面 + Niagara 波浪字母條',
    'f4.desc': '直接打字 0ms 篩選啟動 App（含中英文拼音別名），右側高斯波浪字母條伴隨線性馬達震動，左滑鎖定字母鬆手直達。',
    'f5.title': '自動卸載 UHID 無縫切換原生 Gboard',
    'f5.desc': '遇到系統設定、檔案選擇器、手動 FULL 全螢幕或橫屏隱藏鍵盤時，毫秒級卸載 /dev/uhid，點搜尋框自動彈出完整原生 Gboard。',
    'f6.title': '長按 FULL 記住白名單 + 角落恢復膠囊',
    'f6.desc': '任何不適合壓扁的 App（遊戲、看片），長按 FULL 記住永久全螢幕；需要時點右下角 ⌨ DECK 膠囊一秒切回鍵盤模式。',
    'sim.kicker': '互動小實驗',
    'sim.title': '軟體假裝自己是硬體，碰壁時怎麼辦？',
    'sim.sub': '點選左邊三種情境，看 KeyDeck 如何切換 Display-0 視窗模式與 /dev/uhid 實體鍵盤狀態。',
    'lim.kicker': '先說醜話 · 200 款 App 實測邊界',
    'lim.title': '哪些地方真的改不了？（免 Root 物理上限）',
    'lim.sub': '我們在 S24 Ultra（One UI 9.0）跑完 200 個已安裝應用與系統彈窗實測——坦白交代限制，比硬凹好看得多。',
    'gal.kicker': 'S24 Ultra 實拍截圖',
    'gal.title': '每張都是真機實跑，點圖可放大檢視',
    'gal.sub': '支援鍵盤 Esc 與點背景關閉燈箱，零追蹤器、零後端伺服器。',
    'inst.kicker': '開源歡迎折騰',
    'inst.title': '三步在自己的 Android 手機上體驗',
    'inst.sub': '專案採用 GPL-3.0 開源（因涉及隱藏視窗 API 與 /dev/uhid，不會上架 Google Play）。隨時可用一鍵復原腳本完全恢復原本桌面與輸入法。'
  };

  let lang = 'en';
  const enCache = {};
  document.querySelectorAll('[data-i18n]').forEach((el) => {
    enCache[el.dataset.i18n] = el.textContent;
  });

  function applyLang(next) {
    lang = next;
    document.documentElement.lang = next === 'zh' ? 'zh-Hant' : 'en';
    document.querySelectorAll('[data-i18n]').forEach((el) => {
      const key = el.dataset.i18n;
      el.textContent = next === 'zh' && I18N_ZH[key] ? I18N_ZH[key] : enCache[key];
    });
    const langBtn = document.getElementById('langToggle');
    if (langBtn) langBtn.textContent = next === 'zh' ? 'EN' : '繁中';
    renderStage(currentStage);
    renderSim(currentSim);
  }

  // Hero stage switcher
  let currentStage = 0;
  const stageImg = document.getElementById('stageImg');
  const stageCap = document.getElementById('stageCaption');
  const stageTabs = document.querySelectorAll('.stage-tab');
  function renderStage(idx) {
    currentStage = idx;
    const item = STAGE_ITEMS[idx];
    if (!item || !stageImg || !stageCap) return;
    stageImg.src = item.src;
    stageImg.alt = lang === 'zh' ? item.zh : item.en;
    stageCap.textContent = lang === 'zh' ? item.zh : item.en;
    stageTabs.forEach((b, i) => b.setAttribute('aria-pressed', String(i === idx)));
  }
  stageTabs.forEach((btn, idx) => btn.addEventListener('click', () => renderStage(idx)));

  // Interactive simulator
  let currentSim = 'mode6';
  let typedBuffer = 'echo keydeck';
  const simViewport = document.getElementById('simViewport');
  const simDeck = document.getElementById('simDeck');
  const simTitle = document.getElementById('simTitle');
  const simBody = document.getElementById('simBody');
  const simBadges = document.getElementById('simBadges');
  const simTyped = document.getElementById('simTyped');
  const simButtons = document.querySelectorAll('.sim-mode');

  function renderSim(key) {
    currentSim = key;
    const m = SIM_MODES[key];
    if (!m || !simViewport) return;
    simViewport.classList.toggle('is-full', m.full);
    simDeck.classList.toggle('is-hidden', m.deckHidden);
    simTitle.textContent = lang === 'zh' ? m.zhTitle : m.enTitle;
    simBody.textContent = lang === 'zh' ? m.zhBody : m.enBody;
    simBadges.innerHTML = '';
    m.badges.forEach((b) => {
      const sp = document.createElement('span');
      sp.className = 'sim-badge' + (m.warn ? ' warn' : '');
      sp.textContent = b;
      simBadges.appendChild(sp);
    });
    simButtons.forEach((btn) => btn.setAttribute('aria-pressed', String(btn.dataset.sim === key)));
  }
  simButtons.forEach((btn) => btn.addEventListener('click', () => renderSim(btn.dataset.sim)));

  document.querySelectorAll('.sim-keys button').forEach((btn) => {
    btn.addEventListener('click', () => {
      const k = btn.dataset.key;
      if (k === 'BS') typedBuffer = typedBuffer.slice(0, -1);
      else if (k === 'CLR') typedBuffer = '';
      else typedBuffer = (typedBuffer + k).slice(-28);
      if (simTyped) simTyped.textContent = '$ ' + typedBuffer + '█';
    });
  });

  // Theme toggle
  const themeBtn = document.getElementById('themeToggle');
  const mql = window.matchMedia('(prefers-color-scheme: dark)');
  let manualTheme = null;
  function effectiveTheme() {
    return manualTheme || (mql.matches ? 'dark' : 'light');
  }
  function syncThemeLabel() {
    if (!themeBtn) return;
    themeBtn.textContent = effectiveTheme() === 'dark' ? '☀ Light' : '☾ Dark';
  }
  if (themeBtn) {
    themeBtn.addEventListener('click', () => {
      manualTheme = effectiveTheme() === 'dark' ? 'light' : 'dark';
      document.documentElement.setAttribute('data-theme', manualTheme);
      syncThemeLabel();
    });
  }
  mql.addEventListener('change', syncThemeLabel);
  syncThemeLabel();

  const langBtn = document.getElementById('langToggle');
  if (langBtn) {
    langBtn.addEventListener('click', () => applyLang(lang === 'en' ? 'zh' : 'en'));
  }

  // Native <dialog closedby="any"> lightbox + Safari light-dismiss fallback
  const dialog = document.getElementById('lightbox');
  const lbImg = document.getElementById('lightboxImg');
  const lbCap = document.getElementById('lightboxCaption');
  function openLightbox(src, caption) {
    if (!dialog || !lbImg || !lbCap) return;
    lbImg.src = src;
    lbImg.alt = caption;
    lbCap.textContent = caption;
    dialog.showModal();
  }
  document.querySelectorAll('[data-lightbox]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const img = btn.querySelector('img');
      if (img) openLightbox(img.currentSrc || img.src, img.alt || '');
    });
  });
  const closeBtn = document.getElementById('lightboxClose');
  if (closeBtn && dialog) closeBtn.addEventListener('click', () => dialog.close());
  if (dialog && !('closedBy' in HTMLDialogElement.prototype)) {
    dialog.addEventListener('click', (event) => {
      if (event.target !== dialog) return;
      const rect = dialog.getBoundingClientRect();
      const inside =
        rect.top <= event.clientY &&
        event.clientY <= rect.top + rect.height &&
        rect.left <= event.clientX &&
        event.clientX <= rect.left + rect.width;
      if (!inside) dialog.close();
    });
  }

  // Copy command buttons
  document.querySelectorAll('[data-copy]').forEach((btn) => {
    btn.addEventListener('click', async () => {
      const target = document.getElementById(btn.dataset.copy);
      if (!target) return;
      try {
        await navigator.clipboard.writeText(target.textContent.trim());
        const prev = btn.textContent;
        btn.textContent = 'Copied ✓';
        setTimeout(() => { btn.textContent = prev; }, 1400);
      } catch (_) {}
    });
  });

  renderStage(0);
  renderSim('mode6');
})();
