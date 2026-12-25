(function () {
  'use strict';

  var Core = window.StardustThemeCore;
  if (!Core || typeof document === 'undefined') return;

  var root = document.getElementById('darkroom');
  if (!root) return;

  function byId(id) { return document.getElementById(id); }

  function h(tag, className, text) {
    var node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined && text !== null) node.textContent = String(text);
    return node;
  }

  function clear(node) {
    while (node && node.firstChild) node.removeChild(node.firstChild);
  }

  root.innerHTML = [
    '<header class="darkroom-topbar">',
    '  <div class="dr-brand-block">',
    '    <button class="dr-back" id="dr-close" type="button" aria-label="关闭光学暗房">返回</button>',
    '    <span class="dr-mark" aria-hidden="true"></span>',
    '    <span class="dr-wordmark">星记 · 光学暗房</span>',
    '    <span class="dr-sub">Optical Darkroom</span>',
    '  </div>',
    '  <div class="dr-title-spacer"></div>',
    '  <div class="dr-top-actions">',
    '    <span class="dr-top-meta"><span id="dr-sse-dot" class="darkroom-sse-dot is-offline"></span><span class="dr-sync-text" id="dr-sse-text">连接中</span></span>',
    '    <button class="dr-bar-btn dr-rail-toggle" id="dr-toggle-left" type="button">参数</button>',
    '    <button class="dr-bar-btn" id="dr-undo" type="button" disabled>撤销</button>',
    '    <button class="dr-bar-btn" id="dr-redo" type="button" disabled>重做</button>',
    '    <button class="dr-bar-btn dr-rail-toggle" id="dr-toggle-right" type="button">校验</button>',
    '    <button class="dr-bar-btn" id="dr-reset" type="button">恢复默认</button>',
    '    <button class="dr-bar-btn dr-bar-btn-primary" id="dr-apply" type="button">应用并保存</button>',
    '  </div>',
    '</header>',
    '<div class="darkroom-workspace">',
    '  <aside class="darkroom-left" id="dr-left" aria-label="主题参数">',
    '    <div class="dr-rail-section">',
    '      <div class="dr-rail-heading"><span>预设基线</span><span class="dr-tnum" id="dr-schema-ver"></span></div>',
    '      <p class="dr-rail-caption">选择预设只替换草稿 B；点击应用并保存后才会写入服务端。</p>',
    '      <div class="dr-preset-list" id="dr-presets"></div>',
    '    </div>',
    '    <div class="dr-rail-section">',
    '      <div class="dr-rail-heading">草稿快照槽</div>',
    '      <p class="dr-rail-caption">仅保存在本页内存，关闭页面即清空。</p>',
    '      <div id="dr-slots"></div>',
    '    </div>',
    '    <div class="dr-rail-section">',
    '      <div class="dr-rail-heading">主题包</div>',
    '      <button class="dr-full-btn" id="dr-export" type="button">导出 .stardust-theme.json</button>',
    '      <button class="dr-full-btn" id="dr-import" type="button">导入主题包</button>',
    '      <input class="dr-file-input" id="dr-file" type="file" accept=".json,.stardust-theme.json,application/json" aria-label="选择主题包文件">',
    '      <textarea class="dr-paste" id="dr-paste" spellcheck="false" aria-label="粘贴并校验主题 JSON" placeholder="粘贴 ThemeSpec 或 .stardust-theme.json 文本"></textarea>',
    '      <button class="dr-full-btn" id="dr-import-paste" type="button">校验并载入草稿</button>',
    '      <div class="dr-notice" id="dr-left-notice" hidden></div>',
    '    </div>',
    '  </aside>',
    '  <main class="darkroom-center" id="dr-center">',
    '    <div class="darkroom-content">',
    '      <div class="dr-heading-row">',
    '        <h1 class="dr-page-title">光学暗房工作台</h1>',
    '        <p class="dr-page-note">ThemeSpec · 声明式主题</p>',
    '      </div>',
    '      <div class="dr-pair">',
    '        <article class="dr-preview dr-preview-a" aria-label="已保存主题对照 A">',
    '          <div class="dr-preview-head"><strong>A · 已保存</strong><span class="dr-tnum" id="dr-a-version"></span></div>',
    '          <canvas class="dr-preview-canvas" id="dr-canvas-a" width="640" height="360" aria-label="已保存主题色板预览"></canvas>',
    '          <div class="dr-preview-body">',
    '            <div class="dr-swatches" id="dr-swatches-a" aria-hidden="true"></div>',
    '            <div class="dr-preview-text">',
    '              <span class="dr-sample-primary" id="dr-a-primary">星点标题</span>',
    '              <span class="dr-sample-secondary" id="dr-a-secondary">次级说明文字</span>',
    '              <span class="dr-sample-muted" id="dr-a-muted">弱化元信息</span>',
    '              <span class="dr-sample-accent" id="dr-a-accent">确认</span>',
    '            </div>',
    '            <div class="dr-ruler-caption"><span>明度色标尺</span><span>06 阶 · 纯色</span></div>',
    '            <div class="dr-ruler" id="dr-ruler-a" aria-hidden="true"></div>',
    '          </div>',
    '        </article>',
    '        <article class="dr-preview dr-preview-b" aria-label="草稿主题对照 B">',
    '          <div class="dr-preview-head"><strong>B · 草稿</strong><span id="dr-b-state">未保存</span></div>',
    '          <canvas class="dr-preview-canvas" id="dr-canvas-b" width="640" height="360" aria-label="草稿主题色板预览"></canvas>',
    '          <div class="dr-preview-body">',
    '            <div class="dr-swatches" id="dr-swatches-b" aria-hidden="true"></div>',
    '            <div class="dr-preview-text">',
    '              <span class="dr-sample-primary" id="dr-b-primary">星点标题</span>',
    '              <span class="dr-sample-secondary" id="dr-b-secondary">次级说明文字</span>',
    '              <span class="dr-sample-muted" id="dr-b-muted">弱化元信息</span>',
    '              <span class="dr-sample-accent" id="dr-b-accent">确认</span>',
    '            </div>',
    '            <div class="dr-ruler-caption"><span>明度色标尺</span><span>06 阶 · 纯色</span></div>',
    '            <div class="dr-ruler" id="dr-ruler-b" aria-hidden="true"></div>',
    '          </div>',
    '        </article>',
    '      </div>',
    '      <div class="dr-controls" id="dr-controls"></div>',
    '    </div>',
    '  </main>',
    '  <aside class="darkroom-right" id="dr-right" aria-label="校验与光学对齐">',
    '    <div class="dr-rail-section">',
    '      <div class="dr-rail-heading">校验与光学对齐</div>',
    '      <div id="dr-feedback"></div>',
    '      <div id="dr-local"></div>',
    '      <button class="dr-pairs-toggle" id="dr-pairs-toggle" type="button" aria-expanded="false">展开全部对比度</button>',
    '      <div class="dr-pairs" id="dr-pairs" hidden></div>',
    '    </div>',
    '  </aside>',
    '</div>',
    '<div class="dr-drawer-backdrop" id="dr-backdrop" hidden></div>',
  ].join('\n');

  var els = {
    close: byId('dr-close'),
    sseDot: byId('dr-sse-dot'),
    sseText: byId('dr-sse-text'),
    toggleLeft: byId('dr-toggle-left'),
    toggleRight: byId('dr-toggle-right'),
    undo: byId('dr-undo'),
    redo: byId('dr-redo'),
    reset: byId('dr-reset'),
    apply: byId('dr-apply'),
    presets: byId('dr-presets'),
    slots: byId('dr-slots'),
    exportBtn: byId('dr-export'),
    importBtn: byId('dr-import'),
    file: byId('dr-file'),
    paste: byId('dr-paste'),
    importPaste: byId('dr-import-paste'),
    leftNotice: byId('dr-left-notice'),
    controls: byId('dr-controls'),
    feedback: byId('dr-feedback'),
    local: byId('dr-local'),
    pairsToggle: byId('dr-pairs-toggle'),
    pairs: byId('dr-pairs'),
    backdrop: byId('dr-backdrop'),
    schemaVersion: byId('dr-schema-ver'),
    aVersion: byId('dr-a-version'),
    bState: byId('dr-b-state'),
    canvasA: byId('dr-canvas-a'),
    canvasB: byId('dr-canvas-b'),
    swatchesA: byId('dr-swatches-a'),
    swatchesB: byId('dr-swatches-b'),
    rulerA: byId('dr-ruler-a'),
    rulerB: byId('dr-ruler-b'),
    text: {
      a: { primary: byId('dr-a-primary'), secondary: byId('dr-a-secondary'), muted: byId('dr-a-muted'), accent: byId('dr-a-accent') },
      b: { primary: byId('dr-b-primary'), secondary: byId('dr-b-secondary'), muted: byId('dr-b-muted'), accent: byId('dr-b-accent') },
    },
  };

  var PALETTE_TITLES = {
    background: '背景分层',
    surface: '表面与面板',
    line: '线条',
    text: '文字层级',
    accent: '强调色',
    danger: '危险态',
    stars: '星点矿物色',
  };

  var STARFIELD_TITLES = {
    grain: 'L0 · 深空微尘',
    l1: 'L1 · 中景暗星',
    parallax: '视差倍率',
    zoomDamping: '缩放阻尼',
    starSize: 'L2 · 主星星等',
    dormancy: '30 天暗化曲线',
    orbit: '星轨线型',
    link: '连线线型',
  };

  var ENUM_LABELS = {
    appearance: { standard: '标准色板 · 受色域锁与对比度约束', nightVision: '暗红夜视 · 使用锁定覆写' },
    origin: { obsidian: '曜石 Obsidian', silverGelatin: '银盐 Silver Gelatin', amberObservatory: '琥珀 Amber Observatory', nightVision: '暗红夜视 Night Vision', custom: '自定义 Custom' },
    starGeometry: { DOT: '圆点 · 原星 RAW', RING: '空心测绘环 · 孵化 INCUBATING', CROSSHAIR: '十字准星 · 已落地 LANDED' },
    pattern: { SOLID: '实线', DASHED: '虚线', DASH_DOT: '点划线' },
    mode: { THRESHOLD: '阈值阶跃', RAMP: '连续暗化 RAMP' },
  };

  var state = {
    authenticated: false,
    open: false,
    loaded: false,
    loading: false,
    saving: false,
    schema: null,
    server: null,
    applied: { version: -1, spec: null },
    draft: null,
    history: [],
    histIndex: -1,
    editOpen: false,
    slots: [null, null, null],
    feedback: null,
    local: null,
    pairsOpen: false,
  };

  var NIGHT_RAMP = ['#0B0303', '#1A0706', '#2E0D0B', '#55201D', '#8A3832', '#B85E58'];

  function resolveNode(node) {
    if (!node || typeof node !== 'object') return node || {};
    var out = Object.assign({}, node);
    if (out.$ref) {
      var ref = out.$ref;
      delete out.$ref;
      var target = state.schema;
      if (ref.indexOf('#/') === 0) {
        ref.slice(2).split('/').forEach(function (seg) {
          target = target && target[decodeURIComponent(seg.replace(/~1/g, '/').replace(/~0/g, '~'))];
        });
      }
      var base = resolveNode(target || {});
      return Object.assign({}, base, out);
    }
    return out;
  }

  function formatTimestamp(ms) {
    try {
      var d = new Date(ms);
      return d.toLocaleTimeString('zh-CN', { hour12: false });
    } catch (_e) {
      return '';
    }
  }

  function setNotice(text, isError) {
    els.leftNotice.hidden = !text;
    els.leftNotice.classList.toggle('is-error', !!isError);
    els.leftNotice.textContent = text || '';
  }

  function isDirty() {
    return !!(state.applied.spec && state.draft && !Core.deepEqual(state.applied.spec, state.draft));
  }

  function setFeedback(next) {
    state.feedback = next || null;
  }

  function resetHistoryFromDraft() {
    state.history = state.draft ? [Core.clone(state.draft)] : [];
    state.histIndex = state.history.length - 1;
    state.editOpen = false;
    updateUndoButtons();
  }

  function recordHistory() {
    if (!state.draft) return;
    if (state.histIndex >= 0 && Core.deepEqual(state.draft, state.history[state.histIndex])) return;
    state.history = state.history.slice(0, state.histIndex + 1);
    state.history.push(Core.clone(state.draft));
    if (state.history.length > 50) state.history.shift();
    state.histIndex = state.history.length - 1;
    updateUndoButtons();
  }

  function updateUndoButtons() {
    els.undo.disabled = state.histIndex <= 0;
    els.redo.disabled = state.histIndex < 0 || state.histIndex >= state.history.length - 1;
    els.apply.disabled = !state.draft || state.saving || state.loading;
  }

  function rgba(hex, alpha) {
    var c = Core.parseHexColor(hex);
    if (!c) return 'rgba(233,235,239,' + alpha + ')';
    return 'rgba(' + c.r + ',' + c.g + ',' + c.b + ',' + alpha + ')';
  }

  function effectivePalette(spec) {
    if (!spec) return null;
    var isNight = !!(spec && spec.appearance === 'nightVision');
    if (isNight) {
      var nv = spec.nightVision;
      var high = nv.starRamp.high;
      var low = nv.starRamp.low;
      return {
        isNight: true,
        bg: nv.background,
        surface: nv.surface,
        line: nv.line,
        text: nv.text,
        accent: nv.accent,
        danger: nv.danger,
        link: nv.accent.primary,
        uncategorized: high,
        minerals: [nv.accent.primary, high, nv.text.secondary, low, nv.danger.stroke],
        ruler: NIGHT_RAMP,
      };
    }
    var p = spec.palette;
    return {
      isNight: false,
      bg: p.background,
      surface: p.surface,
      line: p.line,
      text: p.text,
      accent: p.accent,
      danger: p.danger,
      link: p.line.link,
      uncategorized: p.stars.uncategorized,
      minerals: p.stars.minerals.slice(),
      ruler: null,
    };
  }

  function drawGlyph(ctx, glyph, x, y, radius, color, lineWidth) {
    ctx.save();
    ctx.strokeStyle = color;
    ctx.fillStyle = color;
    ctx.lineWidth = lineWidth;
    ctx.lineCap = 'butt';
    if (glyph === 'RING') {
      ctx.beginPath();
      ctx.arc(x, y, radius, 0, Math.PI * 2);
      ctx.stroke();
      ctx.beginPath();
      ctx.arc(x, y, Math.max(1, radius * 0.34), 0, Math.PI * 2);
      ctx.fill();
    } else if (glyph === 'CROSSHAIR') {
      var arm = radius * 1.35;
      var gap = radius * 0.28;
      ctx.beginPath();
      ctx.moveTo(x - arm, y); ctx.lineTo(x - gap, y);
      ctx.moveTo(x + gap, y); ctx.lineTo(x + arm, y);
      ctx.moveTo(x, y - arm); ctx.lineTo(x, y - gap);
      ctx.moveTo(x, y + gap); ctx.lineTo(x, y + arm);
      ctx.stroke();
      ctx.beginPath();
      ctx.arc(x, y, Math.max(1, radius * 0.22), 0, Math.PI * 2);
      ctx.fill();
    } else {
      ctx.beginPath();
      ctx.arc(x, y, radius, 0, Math.PI * 2);
      ctx.fill();
    }
    ctx.restore();
  }

  function drawPreview(canvas, spec) {
    if (!canvas || !spec) return;
    var ctx = canvas.getContext('2d');
    if (!ctx) return;
    var w = canvas.width;
    var h = canvas.height;
    var colors = effectivePalette(spec);
    var sf = spec.starfield;
    var bg = colors.bg;
    ctx.save();
    ctx.globalAlpha = 1;
    ctx.setLineDash([]);
    var gradient = ctx.createLinearGradient(0, 0, 0, h);
    gradient.addColorStop(0, bg.top);
    gradient.addColorStop(0.5, bg.mid);
    gradient.addColorStop(1, bg.bottom);
    ctx.fillStyle = colors.isNight ? bg.canvas : gradient;
    ctx.fillRect(0, 0, w, h);

    var grain = Math.max(0, Math.min(1, Number(sf.grain.opacity) || 0));
    var dustCount = Math.round(190 * grain);
    for (var i = 0; i < dustCount; i++) {
      var a = ((i * 2654435761) >>> 0) / 4294967296;
      var b = ((i * 40503 + 17) % 1009) / 1009;
      ctx.fillStyle = rgba(colors.isNight ? colors.accent.primary : colors.text.secondary, 0.12 + a * 0.22);
      ctx.fillRect(Math.floor(a * w), Math.floor(b * h), 1, 1);
    }

    var density = Math.max(0, Math.min(1, Number(sf.l1.density) || 0));
    var uniformity = Math.max(0, Math.min(1, Number(sf.l1.uniformity) || 0));
    var cols = 18;
    var rows = 8;
    for (var gy = 0; gy < rows; gy++) {
      for (var gx = 0; gx < cols; gx++) {
        var idx = gy * cols + gx;
        var frac = ((idx * 2246822519) >>> 0) / 4294967296;
        if (frac > density * 0.78 + 0.08) continue;
        var jx = ((idx * 73) % 29) / 29 - 0.5;
        var jy = ((idx * 41) % 31) / 31 - 0.5;
        var px = (gx + 0.5 + jx * (1 - uniformity) * 0.85) * w / cols;
        var py = (gy + 0.5 + jy * (1 - uniformity) * 0.85) * h / rows;
        var r = 0.7 + (((idx * 19) % 7) / 7) * 1.15;
        ctx.fillStyle = rgba(colors.isNight ? colors.accent.primary : colors.text.secondary, 0.22 + (frac * 0.36));
        ctx.beginPath();
        ctx.arc(px, py, r, 0, Math.PI * 2);
        ctx.fill();
      }
    }

    var nodes = [
      { x: 0.29 * w, y: 0.50 * h, n: 1, key: 'RAW' },
      { x: 0.51 * w, y: 0.58 * h, n: 14, key: 'INCUBATING' },
      { x: 0.70 * w, y: 0.36 * h, n: 128, key: 'LANDED' },
      { x: 0.64 * w, y: 0.72 * h, n: 6, key: 'INCUBATING' },
    ];
    ctx.strokeStyle = rgba(colors.link, colors.isNight ? 0.55 : 0.62);
    ctx.lineWidth = Math.max(1, Number(sf.link.widthDp) * 1.7);
    ctx.setLineDash(sf.link.pattern === 'DASHED' ? [7, 5] : sf.link.pattern === 'DASH_DOT' ? [9, 4, 2, 4] : []);
    ctx.beginPath();
    ctx.moveTo(nodes[0].x, nodes[0].y); ctx.lineTo(nodes[1].x, nodes[1].y);
    ctx.moveTo(nodes[1].x, nodes[1].y); ctx.lineTo(nodes[2].x, nodes[2].y);
    ctx.moveTo(nodes[1].x, nodes[1].y); ctx.lineTo(nodes[3].x, nodes[3].y);
    ctx.stroke();
    ctx.setLineDash([]);

    var geo = spec.starGeometry || {};
    nodes.forEach(function (node) {
      var glyph = geo[node.key] || 'DOT';
      var radiusDp = Math.min(Number(sf.starSize.maxDp), Number(sf.starSize.baseDp) + Number(sf.starSize.logCoefficient) * Math.log(1 + node.n));
      var r = Math.max(1.5, radiusDp * 1.95);
      var color = node.key === 'RAW' ? colors.uncategorized : colors.minerals[node.key === 'LANDED' ? 1 : 0];
      if (colors.isNight) color = node.key === 'RAW' ? colors.accent.primary : colors.ruler[node.key === 'LANDED' ? 4 : 3];
      drawGlyph(ctx, glyph, node.x, node.y, r, color, Math.max(1, Number(sf.orbit.widthDp) * 1.4));
      if (glyph === 'RING') {
        ctx.save();
        ctx.strokeStyle = rgba(colors.isNight ? colors.accent.primary : colors.text.muted, 0.32);
        ctx.lineWidth = 1;
        ctx.beginPath();
        ctx.arc(node.x, node.y, r * 1.9, 0, Math.PI * 2);
        ctx.stroke();
        ctx.restore();
      }
    });

    ctx.strokeStyle = rgba(colors.isNight ? colors.accent.primary : colors.line.hairlineStrong, colors.isNight ? 0.24 : 0.34);
    ctx.lineWidth = 1;
    ctx.beginPath();
    ctx.moveTo(16, h - 22); ctx.lineTo(w - 16, h - 22);
    ctx.stroke();
    ctx.restore();
  }

  function paintSwatches(container, colors) {
    clear(container);
    var swatches = [colors.bg.canvas, colors.bg.mid, colors.surface.elevated, colors.link, colors.accent.primary, colors.minerals[0] || colors.uncategorized];
    swatches.forEach(function (hex) {
      var sw = h('span', 'dr-swatch');
      sw.style.background = hex;
      container.appendChild(sw);
    });
  }

  function paintRuler(container, colors) {
    clear(container);
    var stops = colors.ruler;
    if (!stops) {
      stops = [];
      for (var i = 0; i < 6; i++) stops.push(Core.mixHex(colors.bg.canvas, colors.text.primary, i / 5));
    }
    stops.forEach(function (hex) {
      var seg = document.createElement('span');
      seg.style.background = hex;
      container.appendChild(seg);
    });
  }

  function applyPreviewText(target, colors) {
    target.primary.style.color = colors.text.primary;
    target.secondary.style.color = colors.text.secondary;
    target.muted.style.color = colors.text.muted;
    target.accent.style.background = colors.accent.primary;
    target.accent.style.color = colors.accent.onPrimary;
  }

  function renderPreview() {
    var aColors = effectivePalette(state.applied.spec);
    var bColors = effectivePalette(state.draft);
    els.aVersion.textContent = state.applied.version >= 0 ? 'v' + state.applied.version : '';
    els.bState.textContent = !state.draft ? '未载入' : isDirty() ? '草稿未保存' : '与 A 一致';
    if (aColors) {
      drawPreview(els.canvasA, state.applied.spec);
      paintSwatches(els.swatchesA, aColors);
      paintRuler(els.rulerA, aColors);
      applyPreviewText(els.text.a, aColors);
    }
    if (bColors) {
      drawPreview(els.canvasB, state.draft);
      paintSwatches(els.swatchesB, bColors);
      paintRuler(els.rulerB, bColors);
      applyPreviewText(els.text.b, bColors);
    }
  }

  function renderPresets() {
    clear(els.presets);
    var presets = (state.server && state.server.presets) || [];
    presets.forEach(function (preset) {
      var btn = h('button', 'dr-preset');
      btn.type = 'button';
      var active = !!(state.draft && preset.spec && Core.deepEqual(state.draft, preset.spec));
      btn.classList.toggle('is-active', active);
      btn.setAttribute('aria-pressed', active ? 'true' : 'false');
      btn.appendChild(h('span', 'dr-preset-name', preset.label));
      btn.appendChild(h('span', 'dr-preset-sub', preset.summary));
      btn.addEventListener('click', function () {
        if (!preset.spec) return;
        state.draft = Core.clone(preset.spec);
        setFeedback(null);
        recordHistory();
        renderAll();
        setNotice('已把预设“' + preset.label + '”载入草稿 B；尚未保存。', false);
      });
      els.presets.appendChild(btn);
    });
    if (state.server && state.server.baseline && state.server.baseline.schemaVersion) {
      els.schemaVersion.textContent = 'Schema v' + state.server.baseline.schemaVersion;
    }
  }

  function renderSlots() {
    clear(els.slots);
    ['A', 'B', 'C'].forEach(function (name, idx) {
      var slot = state.slots[idx];
      var wrap = h('div', 'dr-slot');
      wrap.appendChild(h('div', 'dr-slot-label', '草稿快照 ' + name));
      wrap.appendChild(h('div', 'dr-slot-state', slot ? '已存草稿 · ' + formatTimestamp(slot.savedAt) : '空槽'));
      var row = h('div', 'dr-mini-row');
      var save = h('button', 'dr-mini-btn', '存入');
      save.type = 'button';
      save.addEventListener('click', function () {
        if (!state.draft) return;
        state.slots[idx] = { spec: Core.clone(state.draft), savedAt: Date.now() };
        renderSlots();
        setNotice('已把当前草稿 B 存入内存快照 ' + name + '。', false);
      });
      var load = h('button', 'dr-mini-btn', '载入');
      load.type = 'button';
      load.disabled = !slot;
      load.addEventListener('click', function () {
        if (!state.slots[idx]) return;
        state.draft = Core.clone(state.slots[idx].spec);
        setFeedback(null);
        recordHistory();
        renderAll();
        setNotice('已从内存快照 ' + name + ' 载入草稿 B。', false);
      });
      var del = h('button', 'dr-mini-btn', '清除');
      del.type = 'button';
      del.disabled = !slot;
      del.addEventListener('click', function () {
        state.slots[idx] = null;
        renderSlots();
      });
      row.appendChild(save);
      row.appendChild(load);
      row.appendChild(del);
      wrap.appendChild(row);
      els.slots.appendChild(wrap);
    });
  }

  function fieldTitle(node, fallback) {
    return (node && (node.title || node.description)) || fallback;
  }

  function fieldKey(path) {
    return String(path).replace(/^\$\./, '');
  }

  function makeField(title, path) {
    var field = h('div', 'dr-field');
    var main = h('div', 'dr-field-main');
    main.appendChild(h('span', 'dr-field-name', title));
    main.appendChild(h('span', 'dr-field-key', fieldKey(path)));
    field.appendChild(main);
    return field;
  }

  function enumLabel(path, value) {
    var last = path.split('.').pop();
    var scope = ENUM_LABELS[last];
    return (scope && scope[value]) || value;
  }

  function createLeaf(node, path) {
    var resolved = resolveNode(node);
    var control = h('div', 'dr-field-control');
    var title = fieldTitle(resolved, path.split('.').pop());

    if (resolved.const !== undefined) {
      var locked = h('span', 'dr-field-key', String(resolved.const));
      control.appendChild(locked);
      return { title: title, control: control, locked: true };
    }
    if (resolved.type === 'boolean') {
      var check = document.createElement('input');
      check.type = 'checkbox';
      check.className = 'dr-check';
      check.checked = !!Core.lookup(state.draft, fieldKey(path));
      check.setAttribute('data-path', path);
      check.setAttribute('data-kind', 'bool');
      check.setAttribute('aria-label', title);
      control.appendChild(check);
      return { title: title, control: control };
    }
    if (Array.isArray(resolved.enum)) {
      var select = document.createElement('select');
      select.className = 'dr-select';
      select.setAttribute('data-path', path);
      select.setAttribute('data-kind', 'enum');
      select.setAttribute('aria-label', title);
      resolved.enum.forEach(function (opt) {
        var option = document.createElement('option');
        option.value = opt;
        option.textContent = enumLabel(path, opt);
        select.appendChild(option);
      });
      select.value = String(Core.lookup(state.draft, fieldKey(path)));
      control.appendChild(select);
      return { title: title, control: control };
    }
    if (resolved.type === 'string' && resolved.pattern && /#/.test(resolved.pattern)) {
      var alpha = /RRGGBBAA|\{8\}/.test(resolved.pattern) || (String(Core.lookup(state.draft, fieldKey(path)) || '').length === 9);
      var picker = document.createElement('input');
      picker.type = 'color';
      picker.className = 'dr-color';
      picker.setAttribute('data-path', path);
      picker.setAttribute('data-kind', 'hex-picker');
      picker.setAttribute('aria-label', title + ' 颜色选择器');
      var text = document.createElement('input');
      text.type = 'text';
      text.className = 'dr-hex';
      text.maxLength = alpha ? 9 : 7;
      text.spellcheck = false;
      text.setAttribute('data-path', path);
      text.setAttribute('data-kind', 'hex-text');
      text.setAttribute('data-alpha', alpha ? '1' : '0');
      text.setAttribute('aria-label', title + ' 十六进制颜色');
      var current = String(Core.lookup(state.draft, fieldKey(path)) || '#000000');
      text.value = current.toUpperCase();
      picker.value = (Core.parseHexColor(current) || { normalized: '#000000' }).normalized.toLowerCase();
      control.appendChild(picker);
      control.appendChild(text);
      return { title: title, control: control };
    }
    var isInteger = resolved.type === 'integer';
    if (resolved.type === 'number' || isInteger) {
      var step = Number(resolved['x-step']);
      if (!isFinite(step) || step <= 0) step = isInteger ? 1 : 0.01;
      var currentNumber = Core.lookup(state.draft, fieldKey(path));
      var hasRange = typeof resolved.minimum === 'number' && typeof resolved.maximum === 'number';
      if (hasRange) {
        var range = document.createElement('input');
        range.type = 'range';
        range.className = 'dr-range';
        range.min = String(resolved.minimum);
        range.max = String(resolved.maximum);
        range.step = String(step);
        range.value = String(currentNumber);
        range.setAttribute('data-path', path);
        range.setAttribute('data-kind', 'range');
        range.setAttribute('aria-label', title + ' 滑块');
        control.appendChild(range);
      }
      var number = document.createElement('input');
      number.type = 'number';
      number.className = 'dr-number';
      number.step = String(step);
      if (hasRange) { number.min = String(resolved.minimum); number.max = String(resolved.maximum); }
      number.value = String(currentNumber);
      number.setAttribute('data-path', path);
      number.setAttribute('data-kind', 'number');
      number.setAttribute('aria-label', title + ' 数值');
      control.appendChild(number);
      return { title: title, control: control };
    }
    var input = document.createElement('input');
    input.type = 'text';
    input.className = 'dr-text';
    input.maxLength = resolved.maxLength || 64;
    input.value = String(Core.lookup(state.draft, fieldKey(path)) || '');
    input.setAttribute('data-path', path);
    input.setAttribute('data-kind', 'text');
    input.setAttribute('aria-label', title);
    control.appendChild(input);
    return { title: title, control: control };
  }

  function countLeaves(node, path, arr) {
    var resolved = resolveNode(node);
    if (!resolved || !resolved.type) return;
    if (resolved.type === 'object' && resolved.properties) {
      Object.keys(resolved.properties).forEach(function (key) { countLeaves(resolved.properties[key], path + '.' + key, arr); });
    } else if (resolved.type === 'array' && resolved.items) {
      var len = resolved.minItems || resolved.maxItems || 0;
      for (var i = 0; i < len; i++) countLeaves(resolved.items, path + '[' + i + ']', arr);
    } else {
      arr.push(path);
    }
  }

  function appendLeaves(body, node, path, nameOverride) {
    var resolved = resolveNode(node);
    if (resolved.type === 'object' && resolved.properties) {
      Object.keys(resolved.properties).forEach(function (key) {
        appendLeaves(body, resolved.properties[key], path + '.' + key, null);
      });
      return;
    }
    if (resolved.type === 'array' && resolved.items) {
      var len = resolved.minItems || resolved.maxItems || 0;
      for (var i = 0; i < len; i++) {
        var label = nameOverride ? nameOverride + ' ' + (i + 1) : fieldTitle(resolved, '项目') + ' ' + (i + 1);
        appendLeaves(body, resolved.items, path + '[' + i + ']', label);
      }
      return;
    }
    var leaf = createLeaf(node, path);
    var title = nameOverride || leaf.title;
    var field = makeField(title, path);
    field.appendChild(leaf.control);
    body.appendChild(field);
  }

  function buildGroup(title, path, node, options) {
    var resolved = resolveNode(node);
    var details = document.createElement('details');
    details.className = 'dr-group';
    if (options && options.open) details.open = true;
    var summary = document.createElement('summary');
    summary.appendChild(h('span', '', title));
    var leaves = [];
    countLeaves(resolved, path, leaves);
    summary.appendChild(h('span', 'dr-group-count', options && options.countOverride ? options.countOverride : leaves.length + ' 项'));
    details.appendChild(summary);
    var body = h('div', 'dr-group-body');
    var intro = options && options.intro;
    if (intro) body.appendChild(h('p', 'dr-locked-note', intro));
    appendLeaves(body, resolved, path, null);
    details.appendChild(body);
    return details;
  }

  function buildNightVisionGroup() {
    var details = document.createElement('details');
    details.className = 'dr-group';
    var summary = document.createElement('summary');
    summary.appendChild(h('span', '', '暗红夜视锁定覆写'));
    summary.appendChild(h('span', 'dr-group-count', '只读 · 豁免自动调色'));
    details.appendChild(summary);
    var body = h('div', 'dr-group-body');
    body.appendChild(h('p', 'dr-locked-note', '夜视预设受保护：自动跳过色域锁与亮度校准；以下 token 与亮度映射保持锁定。'));
    (function walk(node, path) {
      var resolved = resolveNode(node);
      if (resolved.type === 'object' && resolved.properties) {
        Object.keys(resolved.properties).forEach(function (key) { walk(resolved.properties[key], path + '.' + key); });
      } else if (resolved.type === 'array' && resolved.items) {
        var arr = Core.lookup(state.draft, fieldKey(path));
        if (Array.isArray(arr)) arr.forEach(function (_v, i) { walk(resolved.items, path + '[' + i + ']'); });
      } else {
        var value = Core.lookup(state.draft, fieldKey(path));
        if (value !== undefined) {
          var row = h('div', 'dr-locked-token');
          row.appendChild(h('span', '', fieldKey(path)));
          row.appendChild(h('span', '', typeof value === 'number' ? value.toFixed(2) : String(value)));
          body.appendChild(row);
        }
      }
    })(state.schema.$defs ? state.schema.$defs.nightVision : null, '$.nightVision');
    details.appendChild(body);
    return details;
  }

  function renderControls() {
    clear(els.controls);
    if (!state.schema || !state.draft) return;
    var props = state.schema.properties;
    var meta = buildGroup('主题元信息', '$.meta', props.meta, { open: true });
    els.controls.appendChild(meta);
    els.controls.appendChild(buildGroup('外观模式', '$.appearance', props.appearance, { open: true }));
    els.controls.appendChild(buildGroup('创作护栏', '$.guards', props.guards, {
      open: true,
      intro: '矿石色域锁默认开启，用来拦截过饱和霓虹与赛博色；允许手动解锁，但服务端仍会校验文字对比度。',
    }));
    var palette = resolveNode(props.palette);
    Object.keys(palette.properties || {}).forEach(function (key) {
      els.controls.appendChild(buildGroup(PALETTE_TITLES[key] || key, '$.palette.' + key, palette.properties[key], {
        open: ['background', 'text', 'accent'].indexOf(key) >= 0,
      }));
    });
    var starfield = resolveNode(props.starfield);
    Object.keys(starfield.properties || {}).forEach(function (key) {
      els.controls.appendChild(buildGroup(STARFIELD_TITLES[key] || key, '$.starfield.' + key, starfield.properties[key], {
        open: ['grain', 'starSize'].indexOf(key) >= 0,
        intro: key === 'dormancy' ? '窗格默认 30 天；非线性暗化只作用于 RAW 叶节点。' : null,
      }));
    });
    els.controls.appendChild(buildGroup('星点成熟度几何变体', '$.starGeometry', props.starGeometry, {
      open: true,
      intro: '仅允许圆点 / 空心测绘环 / 十字准星；严禁四角星。',
    }));
    els.controls.appendChild(buildNightVisionGroup());
  }

  function localErrorsSummary(errors) {
    var lines = [];
    errors.slice(0, 6).forEach(function (item) {
      lines.push((item.path || '$') + ' · ' + (item.message || item.code));
    });
    if (errors.length > 6) lines.push('另有 ' + (errors.length - 6) + ' 项未展开');
    return lines.join('\n');
  }

  function renderLocal() {
    clear(els.local);
    if (!state.local || !state.draft) return;
    var report = state.local;
    var card = h('div', 'dr-feedback-card');
    if (report.nightVision) {
      card.classList.remove('is-danger');
      card.appendChild(h('div', 'dr-feedback-head', '本地校验 · 夜视锁定'));
      card.appendChild(h('p', 'dr-feedback-text', '暗红夜视预设受保护：跳过色域锁与亮度校准，使用锁定的暗红覆写。'));
    } else if (report.ok) {
      card.appendChild(h('div', 'dr-feedback-head', '本地校验 · 通过'));
      card.appendChild(h('p', 'dr-feedback-text', '结构、矿石色域锁与 ' + report.pairs.length + ' 对文字对比度均满足约束。'));
    } else {
      card.classList.add('is-danger');
      card.appendChild(h('div', 'dr-feedback-head', '本地校验 · 待处理 ' + report.errors.length + ' 项'));
      card.appendChild(h('p', 'dr-feedback-text', localErrorsSummary(report.errors)));
    }
    els.local.appendChild(card);
    renderPairs();
  }

  function renderPairs() {
    clear(els.pairs);
    els.pairs.hidden = !state.pairsOpen;
    els.pairsToggle.setAttribute('aria-expanded', state.pairsOpen ? 'true' : 'false');
    if (!state.local) {
      els.pairsToggle.hidden = true;
      return;
    }
    els.pairsToggle.hidden = false;
    els.pairsToggle.textContent = (state.pairsOpen ? '收起对比度明细' : '展开全部对比度') + ' · ' + state.local.pairs.length + ' 对';
    if (!state.pairsOpen) return;
    state.local.pairs.forEach(function (pair) {
      var row = h('div', 'dr-pair-row');
      row.appendChild(h('span', 'dr-pair-name', pair.foreground + ' 对 ' + pair.background));
      var pass = state.local.nightVision ? true : pair.passes;
      var label = state.local.nightVision ? '豁免' : pass ? '合格' : '不足';
      var val = h('span', 'dr-pair-value' + (pass ? '' : ' is-fail'), pair.ratio.toFixed(2) + ':1 · ' + label);
      row.appendChild(val);
      els.pairs.appendChild(row);
    });
  }

  function renderViolation(violation, index) {
    var wrap = h('div', 'dr-violation');
    wrap.appendChild(h('div', 'dr-violation-path', violation.path || '$'));
    wrap.appendChild(h('div', 'dr-violation-code', violation.code || 'THEME_INVALID'));
    wrap.appendChild(h('p', 'dr-violation-msg', violation.message || '主题校验未通过'));
    if (Array.isArray(violation.pairs) && violation.pairs.length > 0) {
      var pairsText = violation.pairs.map(function (p) {
        return (p.foreground || '') + ' 对 ' + (p.background || '') + ' · ' + Number(p.ratio || 0).toFixed(2) + ':1';
      }).join('\n');
      wrap.appendChild(h('p', 'dr-violation-pairs', pairsText));
    }
    var tune = violation.autoTune;
    if (tune && typeof tune.after === 'string') {
      var box = h('div', 'dr-alignment');
      var lines = [
        '保色相校准：' + tune.before + ' → ' + tune.after,
        '最低对比度 ' + Number(tune.beforeMinContrast || 0).toFixed(2) + ':1 → ' + Number(tune.afterMinContrast || 0).toFixed(2) + ':1（要求 ' + Number(tune.requiredRatio || 4.5).toFixed(1) + ':1）',
        '色相差 ' + (tune.hueDeltaDeg === null || tune.hueDeltaDeg === undefined ? '不适用（无彩色）' : Number(tune.hueDeltaDeg).toFixed(2) + '°') + '，饱和度变化 ' + (Number(tune.saturationAfter) - Number(tune.saturationBefore)).toFixed(3) + '，明度变化幅度 ' + Number(tune.deltaLightness || 0).toFixed(4),
      ];
      box.appendChild(h('p', 'dr-alignment-text', lines.join('\n')));
      var button = h('button', 'dr-mini-btn', '光学对齐');
      button.type = 'button';
      button.addEventListener('click', function () {
        var targetPath = tune.path || violation.path;
        if (!targetPath || !Core.setAtPath(state.draft, targetPath, tune.after)) return;
        setFeedback(null);
        recordHistory();
        renderAll();
        setNotice('已按保色相校准把 ' + targetPath + ' 对齐到 ' + tune.after + '。', false);
      });
      box.appendChild(button);
      wrap.appendChild(box);
    } else if (violation.autoTuneReason) {
      wrap.appendChild(h('p', 'dr-violation-pairs', violation.autoTuneReason));
    }
    return wrap;
  }

  function renderFeedback() {
    clear(els.feedback);
    var fb = state.feedback;
    if (!fb) return;
    var card = h('div', 'dr-feedback-card');
    if (fb.type === 'conflict') {
      card.classList.add('is-danger');
      card.appendChild(h('div', 'dr-feedback-head', '版本冲突 · 乐观锁'));
      card.appendChild(h('p', 'dr-feedback-text', fb.message || '主题版本已变化，草稿 B 被保留。'));
      var controls = h('div', 'dr-feedback-controls');
      var loadLatest = h('button', 'dr-mini-btn', '载入最新并放弃草稿');
      loadLatest.type = 'button';
      loadLatest.addEventListener('click', function () {
        state.draft = Core.clone(state.applied.spec);
        setFeedback(null);
        resetHistoryFromDraft();
        renderAll();
        setNotice('已载入最新已保存主题 v' + state.applied.version + '。', false);
      });
      controls.appendChild(loadLatest);
      var overwrite = h('button', 'dr-mini-btn', '基于最新版本重新保存');
      overwrite.type = 'button';
      overwrite.disabled = state.saving;
      overwrite.addEventListener('click', function () { applyDraft(); });
      controls.appendChild(overwrite);
      card.appendChild(controls);
    } else if (fb.type === 'invalid') {
      card.classList.add('is-danger');
      card.appendChild(h('div', 'dr-feedback-head', '服务端校验 · 未通过 ' + fb.violations.length + ' 项'));
      card.appendChild(h('p', 'dr-feedback-text', '未写入本地文件；请查看违规项，或使用保色相校准后再保存。'));
      fb.violations.forEach(function (violation, idx) { card.appendChild(renderViolation(violation, idx)); });
    } else if (fb.type === 'error') {
      card.classList.add('is-danger');
      card.appendChild(h('div', 'dr-feedback-head', fb.title || '请求未完成'));
      card.appendChild(h('p', 'dr-feedback-text', fb.message || '请稍后重试。'));
    } else {
      card.appendChild(h('div', 'dr-feedback-head', fb.title || '暗房提示'));
      card.appendChild(h('p', 'dr-feedback-text', fb.message || ''));
    }
    els.feedback.appendChild(card);
  }

  function recomputeLocal() {
    if (!state.schema || !state.draft) { state.local = null; return; }
    state.local = Core.inspectTheme(state.schema, state.draft);
  }

  function renderAll() {
    if (!state.loaded) return;
    renderPresets();
    renderSlots();
    renderControls();
    recomputeLocal();
    renderPreview();
    renderLocal();
    renderFeedback();
    updateUndoButtons();
  }

  function refreshAfterEdit(rebuild) {
    recomputeLocal();
    renderPresets();
    if (rebuild) renderControls();
    renderPreview();
    renderLocal();
    renderFeedback();
    updateUndoButtons();
  }

  function onControlInput(ev) {
    var target = ev.target;
    if (!target || !target.getAttribute) return;
    var path = target.getAttribute('data-path');
    var kind = target.getAttribute('data-kind');
    if (!path || !state.draft) return;
    if (kind === 'hex-text') {
      var allowAlphaInput = target.getAttribute('data-alpha') === '1';
      var liveHex = normalizeHexInput(target.value, allowAlphaInput);
      if (!liveHex) return;
      if (!Core.setAtPath(state.draft, path, liveHex)) return;
      setFeedback(null);
      refreshAfterEdit(false);
      return;
    }
    if (kind !== 'range' && kind !== 'number' && kind !== 'hex-picker') return;
    if (kind === 'range' || kind === 'number') {
      var num = target.valueAsNumber;
      if (!isFinite(num)) return;
      if (!Core.setAtPath(state.draft, path, num)) return;
      Array.prototype.forEach.call(els.controls.querySelectorAll('input'), function (peer) {
        if (peer === target || peer.getAttribute('data-path') !== path) return;
        var peerKind = peer.getAttribute('data-kind');
        if ((kind === 'range' && peerKind === 'number') || (kind === 'number' && peerKind === 'range')) peer.value = String(num);
      });
    } else if (kind === 'hex-picker') {
      var old = String(Core.lookup(state.draft, fieldKey(path)) || '#000000');
      var next = target.value.toUpperCase();
      if (old.length === 9) next += old.slice(7);
      if (!Core.setAtPath(state.draft, path, next)) return;
      Array.prototype.forEach.call(els.controls.querySelectorAll('input'), function (peer) {
        if (peer !== target && peer.getAttribute('data-path') === path && peer.getAttribute('data-kind') === 'hex-text') peer.value = next;
      });
    }
    setFeedback(null);
    refreshAfterEdit(false);
  }

  function normalizeHexInput(value, allowAlpha) {
    var text = String(value || '').trim().toUpperCase();
    if (!text) return null;
    if (text.charAt(0) !== '#') text = '#' + text;
    if (!/^#[0-9A-F]+$/.test(text)) return null;
    if (allowAlpha && text.length === 9) return text;
    if (text.length === 7) return text;
    return null;
  }

  function onControlBegin(ev) {
    var target = ev.target;
    if (!target || !target.getAttribute) return;
    if (!target.getAttribute('data-path') || !state.draft) return;
    if (state.editOpen) return;
    // Capture the pre-edit draft before a drag or keyboard edit mutates B.
    // recordHistory() is a no-op when the baseline is already the history
    // head; the final value is committed by change. Together they give one
    // undo step per range drag or number edit instead of one per input event.
    // Chromium can fire the first range input before focus, so one edit
    // session must snapshot only once (pointerdown first, focus only for
    // keyboard/programmatic focus).
    state.editOpen = true;
    recordHistory();
    updateUndoButtons();
  }

  function onControlChange(ev) {
    var target = ev.target;
    if (!target || !target.getAttribute) return;
    var path = target.getAttribute('data-path');
    var kind = target.getAttribute('data-kind');
    if (!path || !state.draft) return;
    var rebuild = false;
    if (kind === 'range' || kind === 'number' || kind === 'hex-picker' || kind === 'text') {
      if (kind === 'text') Core.setAtPath(state.draft, path, target.value);
    } else if (kind === 'hex-text') {
      var allowAlpha = target.getAttribute('data-alpha') === '1';
      var normalized = normalizeHexInput(target.value, allowAlpha);
      if (!normalized) {
        target.value = String(Core.lookup(state.draft, fieldKey(path)) || '');
        setNotice('颜色必须是 #RRGGBB' + (allowAlpha ? ' 或 #RRGGBBAA' : '') + ' 十六进制格式。', true);
        return;
      }
      if (!Core.setAtPath(state.draft, path, normalized)) return;
      target.value = normalized;
      rebuild = true;
    } else if (kind === 'bool') {
      if (!Core.setAtPath(state.draft, path, !!target.checked)) return;
      rebuild = true;
    } else if (kind === 'enum') {
      if (!Core.setAtPath(state.draft, path, target.value)) return;
      rebuild = true;
    } else {
      return;
    }
    setFeedback(null);
    recordHistory();
    state.editOpen = false;
    recomputeLocal();
    renderPresets();
    if (rebuild) renderControls();
    renderPreview();
    renderLocal();
    renderFeedback();
    updateUndoButtons();
  }

  async function request(path, options) {
    var opts = Object.assign({ credentials: 'same-origin', headers: {} }, options || {});
    if (opts.body !== undefined && opts.body !== null) {
      if (typeof opts.body !== 'string') {
        opts.body = JSON.stringify(opts.body);
        if (!opts.headers['Content-Type']) opts.headers['Content-Type'] = 'application/json';
      }
    }
    var resp = await fetch(path, opts);
    var text = await resp.text();
    var data = null;
    try { data = text ? JSON.parse(text) : null; } catch (_e) { data = null; }
    return { status: resp.status, ok: resp.ok, data: data };
  }

  function applyRemoteState(remote, replaceDraft) {
    state.applied = { version: remote.version, spec: Core.clone(remote.spec) };
    if (replaceDraft) {
      state.draft = Core.clone(remote.spec);
      resetHistoryFromDraft();
    }
  }

  async function loadSchemaAndTheme() {
    if (state.loading) return;
    state.loading = true;
    updateUndoButtons();
    try {
      if (!state.schema) {
        var schemaResp = await fetch('/theme-spec.schema.json', { credentials: 'same-origin' });
        if (!schemaResp.ok) throw new Error('无法读取 ThemeSpec Schema（HTTP ' + schemaResp.status + '）');
        state.schema = Core.parseStrictJson(await schemaResp.text(), { maxBytes: 262144 });
      }
      var res = await request('/api/theme', { method: 'GET' });
      if (res.status === 401) {
        closeDarkroom();
        document.dispatchEvent(new CustomEvent('stardust:auth-expired'));
        return;
      }
      if (!res.ok || !res.data || !res.data.spec) {
        throw new Error('读取主题失败（HTTP ' + res.status + '）');
      }
      state.server = { baseline: res.data.baseline, presets: res.data.presets || [] };
      var keepDraft = state.loaded && isDirty();
      var oldDraft = state.draft;
      if (keepDraft) {
        state.applied = { version: res.data.version, spec: Core.clone(res.data.spec) };
      } else {
        applyRemoteState(res.data, true);
      }
      if (!keepDraft) setFeedback(null);
      state.loaded = true;
      renderAll();
      if (keepDraft && oldDraft) setNotice('服务端主题已刷新；本地未保存草稿 B 保留。', false);
    } catch (err) {
      state.loaded = false;
      clear(els.controls);
      clear(els.presets);
      state.feedback = { type: 'error', title: '暗房未就绪', message: err && err.message ? err.message : String(err) };
      renderFeedback();
      setNotice(state.feedback.message, true);
    } finally {
      state.loading = false;
      updateUndoButtons();
    }
  }

  async function openDarkroom() {
    state.open = true;
    root.hidden = false;
    removeDrawerClasses();
    if (!state.loaded) {
      await loadSchemaAndTheme();
    } else {
      // Keep an in-progress draft; refresh remote if the page has stayed open.
      var res = await request('/api/theme', { method: 'GET' });
      if (res.status === 401) {
        closeDarkroom();
        return;
      }
      if (res.ok && res.data && res.data.spec) {
        if (!isDirty()) {
          state.server = { baseline: res.data.baseline, presets: res.data.presets || [] };
          applyRemoteState(res.data, true);
          setFeedback(null);
          renderAll();
        } else if (res.data.version > state.applied.version) {
          state.applied = { version: res.data.version, spec: Core.clone(res.data.spec) };
          renderAll();
        }
      }
    }
    els.apply.focus();
  }

  function closeDarkroom() {
    state.open = false;
    root.hidden = true;
    removeDrawerClasses();
  }

  function resetForLogout() {
    state.authenticated = false;
    state.open = false;
    state.loaded = false;
    state.loading = false;
    state.saving = false;
    state.editOpen = false;
    state.server = null;
    state.applied = { version: -1, spec: null };
    state.draft = null;
    state.history = [];
    state.histIndex = -1;
    state.slots = [null, null, null];
    state.feedback = null;
    state.local = null;
    root.hidden = true;
    removeDrawerClasses();
    clear(els.controls);
    clear(els.feedback);
    clear(els.local);
    clear(els.pairs);
    clear(els.presets);
    clear(els.slots);
    setNotice('', false);
    var btn = byId('btn-darkroom');
    if (btn) btn.hidden = true;
  }

  async function applyDraft() {
    if (!state.draft || state.saving || !state.loaded) return;
    state.saving = true;
    updateUndoButtons();
    try {
      var res = await request('/api/theme', {
        method: 'PUT',
        body: { expectedVersion: state.applied.version, spec: state.draft },
      });
      if (res.status === 401) {
        closeDarkroom();
        document.dispatchEvent(new CustomEvent('stardust:auth-expired'));
        return;
      }
      if (res.status === 409) {
        var c = res.data || {};
        if (typeof c.version === 'number' && c.spec) {
          state.applied = { version: c.version, spec: Core.clone(c.spec) };
        }
        setFeedback({ type: 'conflict', message: '服务端主题版本已变化，当前为 v' + state.applied.version + '；草稿 B 保留，请选择载入最新或基于最新重新保存。' });
        renderAll();
        return;
      }
      if (res.status === 422) {
        var list = res.data && Array.isArray(res.data.violations) ? res.data.violations : [];
        setFeedback({ type: 'invalid', violations: list.length ? list : [{ path: '$', code: 'THEME_INVALID', message: (res.data && res.data.message) || '主题校验未通过' }] });
        renderAll();
        return;
      }
      if (!res.ok || !res.data || typeof res.data.version !== 'number' || !res.data.spec) {
        var msg = res.data && res.data.message ? res.data.message : '服务端返回异常（HTTP ' + res.status + '）';
        setFeedback({ type: 'error', title: '保存失败', message: msg });
        renderFeedback();
        return;
      }
      state.applied = { version: res.data.version, spec: Core.clone(res.data.spec) };
      state.draft = Core.clone(res.data.spec);
      resetHistoryFromDraft();
      setFeedback({ type: 'success', title: '已保存', message: '主题 v' + res.data.version + ' 已原子写入并广播到 SSE 订阅端。' });
      renderAll();
      setNotice('已应用主题 v' + res.data.version + '。', false);
    } catch (err) {
      setFeedback({ type: 'error', title: '保存失败', message: err && err.message ? err.message : String(err) });
      renderFeedback();
    } finally {
      state.saving = false;
      updateUndoButtons();
    }
  }

  async function resetToDefault() {
    if (state.saving) return;
    var ok = window.confirm('恢复默认曜石主题？服务端会原子写入并向所有已连接客户端广播，当前未保存草稿 B 将被替换。');
    if (!ok) return;
    state.saving = true;
    updateUndoButtons();
    try {
      var res = await request('/api/theme/reset', {
        method: 'POST',
        body: { expectedVersion: state.applied.version },
      });
      if (res.status === 401) {
        closeDarkroom();
        document.dispatchEvent(new CustomEvent('stardust:auth-expired'));
        return;
      }
      if (res.status === 409) {
        var conflict = res.data || {};
        if (typeof conflict.version === 'number' && conflict.spec) {
          state.applied = { version: conflict.version, spec: Core.clone(conflict.spec) };
        }
        setFeedback({ type: 'conflict', message: '服务端主题版本已变化，当前为 v' + state.applied.version + '；草稿 B 保留，请确认最新版本后再恢复默认。' });
        renderAll();
        return;
      }
      if (res.status === 422) {
        var violations = res.data && Array.isArray(res.data.violations) ? res.data.violations : [];
        setFeedback({ type: 'invalid', violations: violations.length ? violations : [{ path: '$.expectedVersion', code: 'THEME_INVALID', message: (res.data && res.data.message) || '恢复默认请求校验未通过' }] });
        renderAll();
        return;
      }
      if (!res.ok || !res.data || !res.data.spec) {
        setFeedback({ type: 'error', title: '恢复默认失败', message: (res.data && res.data.message) || '服务端返回异常（HTTP ' + res.status + '）' });
        renderFeedback();
        return;
      }
      state.applied = { version: res.data.version, spec: Core.clone(res.data.spec) };
      state.draft = Core.clone(res.data.spec);
      resetHistoryFromDraft();
      setFeedback({ type: 'success', title: '已恢复默认', message: '默认曜石主题 v' + res.data.version + ' 已原子写入并广播。' });
      renderAll();
      setNotice('已恢复默认曜石主题。', false);
    } catch (err) {
      setFeedback({ type: 'error', title: '恢复默认失败', message: err && err.message ? err.message : String(err) });
      renderFeedback();
    } finally {
      state.saving = false;
      updateUndoButtons();
    }
  }

  function undo() {
    if (state.histIndex <= 0) return;
    state.histIndex -= 1;
    state.editOpen = false;
    state.draft = Core.clone(state.history[state.histIndex]);
    setFeedback(null);
    renderAll();
  }

  function redo() {
    if (state.histIndex < 0 || state.histIndex >= state.history.length - 1) return;
    state.histIndex += 1;
    state.editOpen = false;
    state.draft = Core.clone(state.history[state.histIndex]);
    setFeedback(null);
    renderAll();
  }

  function importText(text, sourceLabel) {
    var parsed;
    try {
      parsed = Core.parseStrictJson(text, { maxBytes: 262144 });
    } catch (err) {
      setNotice(sourceLabel + ' 解析失败：' + (err && err.message ? err.message : String(err)), true);
      return false;
    }
    var spec = null;
    if (parsed && typeof parsed === 'object' && !Array.isArray(parsed) && Object.prototype.hasOwnProperty.call(parsed, 'spec')) {
      var keys = Object.keys(parsed);
      var allowed = ['kind', 'schemaVersion', 'exportedAt', 'spec'];
      var badKey = keys.some(function (k) { return allowed.indexOf(k) < 0; });
      if (badKey || parsed.kind !== 'stardust-theme' || parsed.schemaVersion !== 1 || !parsed.spec || typeof parsed.spec !== 'object' || Array.isArray(parsed.spec)) {
        setNotice(sourceLabel + ' 不是有效的 .stardust-theme.json 主题包。', true);
        return false;
      }
      spec = parsed.spec;
    } else {
      spec = parsed;
    }
    var schemaErrors = [];
    Core.validateWithSchema(state.schema, spec, '$', schemaErrors);
    if (schemaErrors.length > 0) {
      setNotice(sourceLabel + ' 不符合 ThemeSpec Schema：' + schemaErrors[0].path + ' · ' + schemaErrors[0].message, true);
      return false;
    }
    var report = Core.inspectTheme(state.schema, spec);
    if (!report.ok) {
      var first = report.errors[0];
      setNotice(sourceLabel + ' 未通过本地校验：' + first.path + ' · ' + first.message, true);
      return false;
    }
    state.draft = Core.clone(spec);
    setFeedback(null);
    recordHistory();
    renderAll();
    setNotice('已从 ' + sourceLabel + ' 载入草稿 B；点击“应用并保存”后才会写入。', false);
    return true;
  }

  async function importFile(file) {
    if (!file) return;
    if (file.size > 262144) {
      setNotice('主题包超过大小上限，未载入。', true);
      return;
    }
    try {
      var text = await file.text();
      importText(text, '文件 ' + file.name);
    } catch (err) {
      setNotice('读取主题包失败：' + (err && err.message ? err.message : String(err)), true);
    }
  }

  function exportDraft() {
    if (!state.draft) return;
    var pack = Core.themePack(state.draft, Date.now());
    var blob = new Blob([JSON.stringify(pack, null, 2) + '\n'], { type: 'application/json' });
    var url = URL.createObjectURL(blob);
    var link = document.createElement('a');
    link.href = url;
    link.download = 'stardust.stardust-theme.json';
    document.body.appendChild(link);
    link.click();
    link.remove();
    setTimeout(function () { URL.revokeObjectURL(url); }, 1000);
    setNotice('已导出当前草稿 B 为 .stardust-theme.json；预设、快照槽与 SSE 热更新。', false);
  }

  function removeDrawerClasses() {
    root.classList.remove('show-left');
    root.classList.remove('show-right');
    els.backdrop.hidden = true;
  }

  function syncBackdrop() {
    var leftOpen = root.classList.contains('show-left');
    var rightOpen = root.classList.contains('show-right');
    els.backdrop.hidden = !(leftOpen || rightOpen);
  }

  function toggleLeftRail() {
    if (window.innerWidth <= 960) {
      root.classList.toggle('show-left');
      root.classList.remove('show-right');
      syncBackdrop();
    } else {
      root.classList.toggle('is-left-collapsed');
    }
  }

  function toggleRightRail() {
    if (window.innerWidth <= 1280) {
      root.classList.toggle('show-right');
      root.classList.remove('show-left');
      syncBackdrop();
    }
  }

  function handleThemeUpdated(detail) {
    if (!state.open || !state.loaded || !detail || typeof detail.version !== 'number' || !detail.spec) return;
    if (detail.version <= state.applied.version) return;
    var wasDirty = isDirty();
    state.applied = { version: detail.version, spec: Core.clone(detail.spec) };
    if (!wasDirty) {
      state.draft = Core.clone(detail.spec);
      resetHistoryFromDraft();
      setFeedback({ type: 'info', title: 'SSE 热更新', message: '已切换到服务端主题 v' + detail.version + '。' });
    } else {
      setFeedback({ type: 'conflict', message: 'SSE 收到服务端新版本 v' + detail.version + '；已保存态 A 已更新，草稿 B 保留。请选择载入最新，或继续编辑后重新保存。' });
    }
    renderAll();
  }

  function bindEvents() {
    byId('btn-darkroom').addEventListener('click', openDarkroom);
    els.close.addEventListener('click', closeDarkroom);
    els.undo.addEventListener('click', undo);
    els.redo.addEventListener('click', redo);
    els.apply.addEventListener('click', applyDraft);
    els.reset.addEventListener('click', resetToDefault);
    els.toggleLeft.addEventListener('click', toggleLeftRail);
    els.toggleRight.addEventListener('click', toggleRightRail);
    els.backdrop.addEventListener('click', removeDrawerClasses);
    els.pairsToggle.addEventListener('click', function () {
      state.pairsOpen = !state.pairsOpen;
      renderPairs();
    });
    els.controls.addEventListener('input', onControlInput);
    els.controls.addEventListener('change', onControlChange);
    els.controls.addEventListener('pointerdown', onControlBegin);
    els.controls.addEventListener('focus', onControlBegin, true);
    els.exportBtn.addEventListener('click', exportDraft);
    els.importBtn.addEventListener('click', function () { els.file.click(); });
    els.file.addEventListener('change', function () {
      var file = els.file.files && els.file.files[0];
      els.file.value = '';
      importFile(file);
    });
    els.importPaste.addEventListener('click', function () {
      var text = els.paste.value;
      if (!text || !text.trim()) {
        setNotice('粘贴框为空，未载入。', true);
        return;
      }
      if (importText(text, '粘贴 JSON')) els.paste.value = '';
    });
    els.paste.addEventListener('input', function () {
      if (window.innerWidth <= 960) return;
    });
    document.addEventListener('keydown', function (ev) {
      if (ev.key === 'Escape' && state.open) closeDarkroom();
    });
    document.addEventListener('stardust:auth-changed', function (ev) {
      var authed = !!(ev.detail && ev.detail.authenticated);
      state.authenticated = authed;
      var btn = byId('btn-darkroom');
      if (btn) btn.hidden = !authed;
      if (!authed) resetForLogout();
    });
    document.addEventListener('stardust:auth-expired', function () {
      resetForLogout();
    });
    document.addEventListener('stardust:sse-status', function (ev) {
      var online = !!(ev.detail && ev.detail.online);
      var label = (ev.detail && ev.detail.label) || (online ? '已连接' : '重连中');
      els.sseDot.classList.toggle('is-offline', !online);
      els.sseText.textContent = label;
    });
    document.addEventListener('stardust:theme-updated', function (ev) {
      handleThemeUpdated(ev.detail);
    });
    window.addEventListener('resize', function () {
      if (window.innerWidth > 960) root.classList.remove('show-left');
      if (window.innerWidth > 1280) root.classList.remove('show-right');
      syncBackdrop();
    });
  }

  bindEvents();
})();
