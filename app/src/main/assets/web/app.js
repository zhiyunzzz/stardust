(function () {
  'use strict';

  var state = {
    stars: [],
    categories: [],
    selectedId: null,
    filterCategory: 'ALL',
    searchQuery: '',
    expandedIds: new Set(),
    expandedInitialized: false,
    draft: null,
    conflicts: {},
    syncLogs: [],
    sse: null,
    sseReconnectTimer: null,
    lastSyncText: '--:--:--',
    leftHidden: false,
    rightVisible: window.innerWidth > 1280,
    drawerOpen: false,
    diffOpen: false,
  };

  function byId(id) {
    return document.getElementById(id);
  }

  function formatTime(millis) {
    if (!millis) return '--';
    var d = new Date(millis);
    var p = function (n) { return String(n).padStart(2, '0'); };
    return d.getFullYear() + '-' + p(d.getMonth() + 1) + '-' + p(d.getDate()) +
      ' ' + p(d.getHours()) + ':' + p(d.getMinutes()) + ':' + p(d.getSeconds());
  }

  function formatClock(millis) {
    var d = new Date(millis || Date.now());
    var p = function (n) { return String(n).padStart(2, '0'); };
    return p(d.getHours()) + ':' + p(d.getMinutes()) + ':' + p(d.getSeconds());
  }

  function shortTitle(content) {
    var firstLine = String(content || '').split(/\r?\n/)[0].trim();
    if (!firstLine) return '未命名星体';
    return firstLine.length > 18 ? firstLine.slice(0, 18) + '…' : firstLine;
  }

  function pushLog(message) {
    var line = formatClock(Date.now()) + ' ' + message;
    state.syncLogs.unshift(line);
    if (state.syncLogs.length > 16) state.syncLogs.length = 16;
    renderSyncLog();
  }

  function setLastSync(ts) {
    state.lastSyncText = formatClock(ts || Date.now());
    byId('last-sync').textContent = state.lastSyncText;
  }

  function setSseStatus(online, label) {
    var dot = byId('sse-dot');
    dot.classList.toggle('is-offline', !online);
    byId('sync-pill').classList.toggle('is-offline', !online);
    byId('sse-label').textContent = label;
    document.dispatchEvent(new CustomEvent('stardust:sse-status', {
      detail: { online: online, label: label },
    }));
  }

  function updatePinAddressHint() {
    var host = String(window.location.hostname || '').toLowerCase();
    var hint = byId('pin-address-hint');
    var message = '';
    if (host === 'localhost' || host === '127.0.0.1' || host === '::1' || host === '[::1]') {
      message = '当前是本机回环地址，它指向正在打开网页的电脑，不是手机。请改用手机端设置页显示的 http://<局域网IP>:<端口>。';
    } else {
      var parts = /^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/.exec(host);
      if (parts) {
        var octets = [Number(parts[1]), Number(parts[2]), Number(parts[3]), Number(parts[4])];
        var valid = octets.every(function (n) { return n >= 0 && n <= 255; });
        var a = octets[0];
        var b = octets[1];
        var privateLan = valid && (a === 10 || (a === 192 && b === 168) || (a === 172 && b >= 16 && b <= 31));
        if (!privateLan) {
          message = '当前地址不是局域网私网地址，手机与电脑可能不在同一网段。请核对手机端设置页显示的 http://<局域网IP>:<端口>。';
        }
      }
    }
    hint.textContent = message;
    hint.hidden = !message;
  }

  function showPinView(errorText) {
    stopSse();
    byId('workbench-view').hidden = true;
    byId('pin-view').hidden = false;
    byId('pin-host-label').textContent = window.location.host;
    updatePinAddressHint();
    byId('pin-network-hint').hidden = true;
    var input = byId('pin-input');
    var err = byId('pin-error');
    if (errorText) {
      input.classList.add('is-error');
      err.textContent = errorText;
      err.hidden = false;
    } else {
      input.classList.remove('is-error');
      err.textContent = '';
      err.hidden = true;
    }
    input.value = '';
    input.focus();
    document.dispatchEvent(new CustomEvent('stardust:auth-changed', {
      detail: { authenticated: false },
    }));
  }

  function showWorkbench() {
    byId('pin-view').hidden = true;
    byId('workbench-view').hidden = false;
    byId('host-badge').textContent = window.location.host;
    applyGridLayout();
    document.dispatchEvent(new CustomEvent('stardust:auth-changed', {
      detail: { authenticated: true },
    }));
  }

  function applyGridLayout() {
    var grid = byId('workspace-grid');
    grid.classList.toggle('hide-left', state.leftHidden);
    if (window.innerWidth <= 1280) {
      grid.classList.toggle('show-right', state.rightVisible);
      grid.classList.remove('hide-right');
    } else {
      grid.classList.toggle('hide-right', !state.rightVisible);
      grid.classList.remove('show-right');
    }
    byId('rail-left').classList.toggle('is-open', state.drawerOpen);
    byId('drawer-backdrop').hidden = !state.drawerOpen;
  }

  async function apiFetch(path, options) {
    var opts = Object.assign({
      credentials: 'same-origin',
      headers: {},
    }, options || {});
    if (opts.body !== undefined && !opts.headers['Content-Type']) {
      opts.headers['Content-Type'] = 'application/json';
    }
    var resp = await fetch(path, opts);
    var text = await resp.text();
    var data = null;
    try {
      data = text ? JSON.parse(text) : null;
    } catch (_e) {
      data = null;
    }
    return { status: resp.status, ok: resp.ok, data: data };
  }

  function stopSse() {
    if (state.sseReconnectTimer) {
      clearTimeout(state.sseReconnectTimer);
      state.sseReconnectTimer = null;
    }
    if (state.sse) {
      state.sse.close();
      state.sse = null;
    }
  }

  function scheduleSseReconnect() {
    if (state.sseReconnectTimer) return;
    state.sseReconnectTimer = setTimeout(function () {
      state.sseReconnectTimer = null;
      connectSse();
    }, 2500);
  }

  function connectSse() {
    stopSse();
    setSseStatus(false, '重连中');
    var source = new EventSource('/api/events');
    state.sse = source;

    source.addEventListener('connected', function () {
      setSseStatus(true, '已连接');
      setLastSync(Date.now());
      pushLog('SSE 已连接');
    });

    var refreshEvents = ['star.changed', 'star.deleted', 'stars.updated', 'categories.updated'];
    refreshEvents.forEach(function (evtName) {
      source.addEventListener(evtName, function () {
        loadSnapshot(true);
      });
    });

    source.addEventListener('theme.updated', function (ev) {
      try {
        var payload = JSON.parse(ev.data);
        if (payload && typeof payload.version === 'number' && payload.spec) {
          document.dispatchEvent(new CustomEvent('stardust:theme-updated', { detail: payload }));
        }
      } catch (_e) {
        // Ignore malformed theme events; the next GET /api/theme refresh remains authoritative.
      }
    });

    source.onerror = async function () {
      source.close();
      state.sse = null;
      setSseStatus(false, '重连中');
      try {
        var check = await apiFetch('/api/auth/me', { method: 'GET' });
        if (check.status === 401) {
          pushLog('会话已失效');
          showPinView('会话已失效，请输入最新 PIN');
          return;
        }
      } catch (_e) {
        // Keep retrying on transient network error
      }
      scheduleSseReconnect();
    };
  }

  async function loadSnapshot(fromSse) {
    var res = await apiFetch('/api/snapshot', { method: 'GET' });
    if (res.status === 401) {
      showPinView('会话已失效，请输入最新 PIN');
      return;
    }
    if (!res.ok || !res.data) {
      pushLog('同步失败 ' + res.status);
      return;
    }
    state.stars = Array.isArray(res.data.stars) ? res.data.stars : [];
    state.categories = Array.isArray(res.data.categories) ? res.data.categories : [];
    setLastSync(res.data.serverTime);

    if (!state.expandedInitialized) {
      initDefaultExpanded();
      state.expandedInitialized = true;
    }

    if (state.selectedId && !findStar(state.selectedId)) {
      state.selectedId = null;
      state.draft = null;
    } else if (state.selectedId && state.draft && !state.conflicts[state.selectedId]) {
      var latest = findStar(state.selectedId);
      if (latest && !isDraftDirty()) {
        loadDraftFromStar(latest);
      }
    }

    renderAll();
    if (fromSse) {
      pushLog('已同步 ' + state.stars.length + ' 星');
    } else {
      pushLog('加载快照 ' + state.stars.length + ' 星');
    }
  }

  function initDefaultExpanded() {
    var byIdMap = new Map();
    state.stars.forEach(function (s) { byIdMap.set(s.id, s); });
    state.stars.forEach(function (s) {
      // 默认展开前 2 级
      if (!s.parentId || !byIdMap.has(s.parentId)) {
        state.expandedIds.add(s.id);
      } else {
        var parent = byIdMap.get(s.parentId);
        if (parent && (!parent.parentId || !byIdMap.has(parent.parentId))) {
          state.expandedIds.add(s.id);
        }
      }
    });
  }

  function findStar(id) {
    return state.stars.find(function (s) { return s.id === id; }) || null;
  }

  function categoryColor(categoryId) {
    if (!categoryId) return '#D8DCE4';
    var cat = state.categories.find(function (c) { return c.id === categoryId; });
    return (cat && cat.colorHex) ? cat.colorHex : '#D8DCE4';
  }

  function loadDraftFromStar(star) {
    state.draft = {
      id: star.id,
      expectedVersion: star.version,
      content: star.content,
      status: star.status,
      categoryId: star.categoryId || '',
      constellationName: star.constellationName || '',
    };
  }

  function isDraftDirty() {
    if (!state.draft) return false;
    var star = findStar(state.draft.id);
    if (!star) return false;
    return state.draft.content !== star.content ||
      state.draft.status !== star.status ||
      state.draft.categoryId !== (star.categoryId || '') ||
      state.draft.constellationName !== (star.constellationName || '');
  }

  function selectStar(id) {
    var star = findStar(id);
    if (!star) return;
    state.selectedId = id;
    loadDraftFromStar(star);
    state.drawerOpen = false;
    byId('delete-confirm-bar').hidden = true;
    byId('save-status').textContent = '';
    byId('save-status').classList.remove('is-error');
    applyGridLayout();
    renderAll();
  }

  function renderAll() {
    renderCategoryFilters();
    renderCategorySelects();
    renderParentSelect();
    renderTree();
    renderEditor();
    renderConflictBadge();
    renderTelemetry();
    byId('rail-stats').textContent = state.stars.length + ' 颗星 · ' + state.categories.length + ' 分类';
  }

  function renderCategoryFilters() {
    var container = byId('category-filters');
    container.textContent = '';

    var addChip = function (key, label, dotColor) {
      var btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'filter-chip' + (state.filterCategory === key ? ' is-active' : '');
      if (dotColor) {
        var dot = document.createElement('span');
        dot.className = 'chip-dot';
        dot.style.background = dotColor;
        btn.appendChild(dot);
      }
      var txt = document.createElement('span');
      txt.textContent = label;
      btn.appendChild(txt);
      btn.addEventListener('click', function () {
        state.filterCategory = key;
        renderCategoryFilters();
        renderTree();
      });
      container.appendChild(btn);
    };

    addChip('ALL', '全部', null);
    addChip('UNCATEGORIZED', '未分类', '#D8DCE4');
    state.categories.forEach(function (cat) {
      addChip(cat.id, cat.name, cat.colorHex || '#D8DCE4');
    });
  }

  function fillCategorySelect(selectEl, currentValue) {
    selectEl.textContent = '';
    var noneOpt = document.createElement('option');
    noneOpt.value = '';
    noneOpt.textContent = '未分类';
    selectEl.appendChild(noneOpt);
    state.categories.forEach(function (cat) {
      var opt = document.createElement('option');
      opt.value = cat.id;
      opt.textContent = cat.name;
      selectEl.appendChild(opt);
    });
    selectEl.value = currentValue || '';
  }

  function renderCategorySelects() {
    fillCategorySelect(byId('create-category'), byId('create-category').value);
    fillCategorySelect(byId('editor-category'), state.draft ? state.draft.categoryId : '');
  }

  function renderParentSelect() {
    var selectEl = byId('create-parent');
    var prev = selectEl.value;
    selectEl.textContent = '';
    var rootOpt = document.createElement('option');
    rootOpt.value = '';
    rootOpt.textContent = '根层级';
    selectEl.appendChild(rootOpt);
    state.stars.forEach(function (star) {
      var opt = document.createElement('option');
      opt.value = star.id;
      opt.textContent = shortTitle(star.content);
      selectEl.appendChild(opt);
    });
    selectEl.value = prev && findStar(prev) ? prev : '';
  }

  function renderTree() {
    var container = byId('star-tree');
    container.textContent = '';

    var query = state.searchQuery.trim().toLowerCase();
    var filtered = state.stars.filter(function (star) {
      if (state.filterCategory === 'UNCATEGORIZED' && star.categoryId) return false;
      if (state.filterCategory !== 'ALL' && state.filterCategory !== 'UNCATEGORIZED' &&
        star.categoryId !== state.filterCategory) return false;
      if (query && String(star.content || '').toLowerCase().indexOf(query) === -1) return false;
      return true;
    });

    if (filtered.length === 0) {
      var empty = document.createElement('div');
      empty.className = 'tree-empty';
      empty.textContent = state.stars.length === 0 ? '暂无星体，点击「新建」开始记录。' : '当前筛选下无匹配星体。';
      container.appendChild(empty);
      return;
    }

    var filteredIds = new Set(filtered.map(function (s) { return s.id; }));
    var childrenMap = new Map();
    var roots = [];

    filtered.forEach(function (star) {
      if (star.parentId && filteredIds.has(star.parentId)) {
        if (!childrenMap.has(star.parentId)) childrenMap.set(star.parentId, []);
        childrenMap.get(star.parentId).push(star);
      } else {
        roots.push(star);
      }
    });

    var visited = new Set();
    var renderNode = function (star, depth) {
      if (visited.has(star.id)) return;
      visited.add(star.id);

      var children = childrenMap.get(star.id) || [];
      var hasChildren = children.length > 0;
      var isExpanded = state.expandedIds.has(star.id) || query.length > 0;

      var row = document.createElement('div');
      row.className = 'tree-row' + (state.selectedId === star.id ? ' is-selected' : '');
      row.style.paddingLeft = (8 + Math.min(depth, 6) * 14) + 'px';

      var toggle = document.createElement('button');
      toggle.type = 'button';
      toggle.className = 'tree-toggle';
      toggle.textContent = hasChildren ? (isExpanded ? '-' : '+') : '';
      if (hasChildren) {
        toggle.addEventListener('click', function (ev) {
          ev.stopPropagation();
          if (state.expandedIds.has(star.id)) state.expandedIds.delete(star.id);
          else state.expandedIds.add(star.id);
          renderTree();
        });
      }
      row.appendChild(toggle);

      var dot = document.createElement('span');
      dot.className = 'tree-dot';
      dot.style.background = categoryColor(star.categoryId);
      row.appendChild(dot);

      var label = document.createElement('span');
      label.className = 'tree-label';
      label.textContent = shortTitle(star.content);
      row.appendChild(label);

      var ver = document.createElement('span');
      ver.className = 'tree-ver tnum';
      ver.textContent = 'v' + star.version;
      row.appendChild(ver);

      row.addEventListener('click', function () {
        selectStar(star.id);
      });
      container.appendChild(row);

      if (hasChildren && isExpanded) {
        children.forEach(function (child) {
          renderNode(child, depth + 1);
        });
      }
    };

    roots.forEach(function (root) {
      renderNode(root, 0);
    });
  }

  function renderEditor() {
    var empty = byId('editor-empty');
    var container = byId('editor-content');
    var conflictBar = byId('conflict-bar');

    if (!state.draft || !findStar(state.draft.id)) {
      empty.hidden = false;
      container.hidden = true;
      conflictBar.hidden = true;
      return;
    }

    empty.hidden = true;
    container.hidden = false;
    byId('editor-version').textContent = 'base v' + state.draft.expectedVersion;
    byId('editor-textarea').value = state.draft.content;
    byId('editor-category').value = state.draft.categoryId || '';
    byId('editor-constellation').value = state.draft.constellationName || '';

    var tags = byId('status-group').querySelectorAll('.status-tag');
    tags.forEach(function (btn) {
      btn.classList.toggle('is-active', btn.dataset.status === state.draft.status);
    });

    var conflict = state.conflicts[state.draft.id];
    if (conflict) {
      conflictBar.hidden = false;
      var remoteVer = conflict.actualVersion !== null ? 'v' + conflict.actualVersion : '已删除';
      byId('conflict-summary').textContent =
        '409 版本冲突：本地基于 v' + conflict.expectedVersion + '，服务端当前 ' + remoteVer;
      byId('conflict-diff').hidden = !state.diffOpen;
      byId('diff-local-label').textContent = '本地草稿（基于 v' + conflict.expectedVersion + '）';
      byId('diff-local-text').textContent = state.draft.content;
      byId('diff-remote-label').textContent = '服务端最新（' + remoteVer + '）';
      byId('diff-remote-text').textContent = conflict.serverSnapshot
        ? conflict.serverSnapshot.content
        : '该星体已被删除';
    } else {
      conflictBar.hidden = true;
      byId('conflict-diff').hidden = true;
    }
  }

  function renderConflictBadge() {
    var count = Object.keys(state.conflicts).length;
    var badge = byId('conflict-badge');
    if (count > 0) {
      badge.hidden = false;
      badge.textContent = '冲突 ' + count;
    } else {
      badge.hidden = true;
    }
  }

  function renderTelemetry() {
    var star = state.selectedId ? findStar(state.selectedId) : null;
    byId('meta-id').textContent = star ? star.id : '--';
    byId('meta-posx').textContent = star ? Number(star.posX).toFixed(2) : '--';
    byId('meta-posy').textContent = star ? Number(star.posY).toFixed(2) : '--';
    byId('meta-version').textContent = star ? 'v' + star.version : '--';
    byId('meta-parent').textContent = star ? (star.parentId || 'ROOT') : '--';
    byId('meta-updated').textContent = star ? formatTime(star.updatedAt) : '--';
    byId('meta-interacted').textContent = star ? formatTime(star.lastInteractedAt) : '--';
    byId('meta-landed').textContent = star && star.landedAt ? formatTime(star.landedAt) : '--';
  }

  function renderSyncLog() {
    var ul = byId('sync-log');
    ul.textContent = '';
    state.syncLogs.forEach(function (entry) {
      var li = document.createElement('li');
      li.textContent = entry;
      ul.appendChild(li);
    });
  }

  async function saveDraft(overrideVersion) {
    if (!state.draft) return;
    var expectedVersion = overrideVersion !== undefined ? overrideVersion : state.draft.expectedVersion;
    var statusEl = byId('save-status');
    statusEl.textContent = '保存中…';
    statusEl.classList.remove('is-error');

    var payload = {
      expectedVersion: expectedVersion,
      content: state.draft.content,
      status: state.draft.status,
      categoryId: state.draft.categoryId ? state.draft.categoryId : null,
      constellationName: state.draft.constellationName.trim() ? state.draft.constellationName.trim() : null,
    };

    var res = await apiFetch('/api/stars/' + encodeURIComponent(state.draft.id), {
      method: 'PATCH',
      body: JSON.stringify(payload),
    });

    if (res.status === 401) {
      showPinView('会话已失效，请输入最新 PIN');
      return;
    }

    if (res.status === 409 && res.data) {
      state.conflicts[state.draft.id] = res.data;
      state.diffOpen = true;
      statusEl.textContent = '版本冲突（409）';
      statusEl.classList.add('is-error');
      pushLog('409 冲突 ' + state.draft.id.slice(0, 6));
      renderEditor();
      renderConflictBadge();
      return;
    }

    if (!res.ok || !res.data) {
      statusEl.textContent = (res.data && res.data.message) ? res.data.message : ('保存失败 ' + res.status);
      statusEl.classList.add('is-error');
      return;
    }

    delete state.conflicts[state.draft.id];
    state.diffOpen = false;
    var updated = res.data;
    var idx = state.stars.findIndex(function (s) { return s.id === updated.id; });
    if (idx >= 0) state.stars[idx] = updated;
    else state.stars.push(updated);
    loadDraftFromStar(updated);
    statusEl.textContent = '已保存 v' + updated.version;
    setLastSync(updated.updatedAt);
    pushLog('保存 v' + updated.version);
    renderAll();
  }

  async function reigniteCurrent() {
    if (!state.draft) return;
    var statusEl = byId('save-status');
    var res = await apiFetch('/api/stars/' + encodeURIComponent(state.draft.id) + '/reignite', {
      method: 'POST',
      body: JSON.stringify({ expectedVersion: state.draft.expectedVersion }),
    });
    if (res.status === 401) {
      showPinView('会话已失效，请输入最新 PIN');
      return;
    }
    if (res.status === 409 && res.data) {
      state.conflicts[state.draft.id] = res.data;
      state.diffOpen = true;
      renderEditor();
      renderConflictBadge();
      return;
    }
    if (res.ok && res.data) {
      var idx = state.stars.findIndex(function (s) { return s.id === res.data.id; });
      if (idx >= 0) state.stars[idx] = res.data;
      statusEl.textContent = '已重燃';
      pushLog('重燃 ' + res.data.id.slice(0, 6));
      renderTelemetry();
    }
  }

  async function deleteCurrent(mode) {
    if (!state.draft) return;
    var id = state.draft.id;
    var res = await apiFetch('/api/stars/' + encodeURIComponent(id), {
      method: 'DELETE',
      body: JSON.stringify({ expectedVersion: state.draft.expectedVersion, mode: mode }),
    });
    if (res.status === 401) {
      showPinView('会话已失效，请输入最新 PIN');
      return;
    }
    if (res.status === 409 && res.data) {
      byId('delete-confirm-bar').hidden = true;
      state.conflicts[id] = res.data;
      state.diffOpen = true;
      renderEditor();
      renderConflictBadge();
      return;
    }
    if (res.ok) {
      delete state.conflicts[id];
      byId('delete-confirm-bar').hidden = true;
      state.selectedId = null;
      state.draft = null;
      pushLog('已删除 ' + id.slice(0, 6));
      await loadSnapshot(false);
    } else {
      byId('save-status').textContent = (res.data && res.data.message) ? res.data.message : '删除失败';
      byId('save-status').classList.add('is-error');
    }
  }

  async function submitCreate() {
    var content = byId('create-content').value.trim();
    var err = byId('create-error');
    if (!content) {
      err.textContent = '星体内容不能为空';
      err.hidden = false;
      return;
    }
    err.hidden = true;
    var res = await apiFetch('/api/stars', {
      method: 'POST',
      body: JSON.stringify({
        content: content,
        categoryId: byId('create-category').value || null,
        parentId: byId('create-parent').value || null,
      }),
    });
    if (res.status === 401) {
      showPinView('会话已失效，请输入最新 PIN');
      return;
    }
    if (!res.ok || !res.data) {
      err.textContent = (res.data && res.data.message) ? res.data.message : '新建失败';
      err.hidden = false;
      return;
    }
    byId('create-content').value = '';
    byId('create-panel').hidden = true;
    state.stars.push(res.data);
    selectStar(res.data.id);
    pushLog('新建 ' + res.data.id.slice(0, 6));
  }

  function bindEvents() {
    byId('pin-form').addEventListener('submit', async function (ev) {
      ev.preventDefault();
      var pin = byId('pin-input').value.trim();
      var submitBtn = byId('pin-submit');
      submitBtn.disabled = true;
      try {
        var res = await apiFetch('/api/auth/login', {
          method: 'POST',
          body: JSON.stringify({ pin: pin }),
        });
        if (!res.ok) {
          var msg = (res.data && res.data.message) ? res.data.message : 'PIN 校验失败';
          showPinView(msg);
          return;
        }
        showWorkbench();
        await loadSnapshot(false);
        connectSse();
      } catch (err) {
        showPinView('无法连接局域网工作台，请确认手机端服务仍在运行');
        byId('pin-network-hint').hidden = false;
      } finally {
        submitBtn.disabled = false;
      }
    });

    byId('btn-logout').addEventListener('click', async function () {
      try {
        await apiFetch('/api/auth/logout', { method: 'POST', body: '{}' });
      } finally {
        showPinView('');
      }
    });

    byId('btn-toggle-left').addEventListener('click', function () {
      state.leftHidden = !state.leftHidden;
      applyGridLayout();
    });

    byId('btn-toggle-right').addEventListener('click', function () {
      state.rightVisible = !state.rightVisible;
      applyGridLayout();
    });

    byId('btn-drawer').addEventListener('click', function () {
      state.drawerOpen = !state.drawerOpen;
      applyGridLayout();
    });

    byId('drawer-backdrop').addEventListener('click', function () {
      state.drawerOpen = false;
      applyGridLayout();
    });

    window.addEventListener('resize', applyGridLayout);

    byId('search-input').addEventListener('input', function (ev) {
      state.searchQuery = ev.target.value;
      renderTree();
    });

    byId('btn-new-star').addEventListener('click', function () {
      byId('create-panel').hidden = false;
      byId('create-error').hidden = true;
      byId('create-content').focus();
    });

    byId('btn-cancel-create').addEventListener('click', function () {
      byId('create-panel').hidden = true;
    });

    byId('btn-submit-create').addEventListener('click', submitCreate);

    byId('editor-textarea').addEventListener('input', function (ev) {
      if (state.draft) state.draft.content = ev.target.value;
    });

    byId('editor-category').addEventListener('change', function (ev) {
      if (state.draft) state.draft.categoryId = ev.target.value;
    });

    byId('editor-constellation').addEventListener('input', function (ev) {
      if (state.draft) state.draft.constellationName = ev.target.value;
    });

    byId('status-group').addEventListener('click', function (ev) {
      var btn = ev.target.closest('.status-tag');
      if (!btn || !state.draft) return;
      state.draft.status = btn.dataset.status;
      renderEditor();
    });

    byId('btn-save').addEventListener('click', function () {
      saveDraft();
    });

    byId('btn-reignite').addEventListener('click', reigniteCurrent);

    byId('btn-delete-open').addEventListener('click', function () {
      byId('delete-confirm-bar').hidden = false;
    });

    byId('btn-delete-cancel').addEventListener('click', function () {
      byId('delete-confirm-bar').hidden = true;
    });

    byId('btn-delete-reparent').addEventListener('click', function () {
      deleteCurrent('REPARENT_CHILDREN');
    });

    byId('btn-delete-cascade').addEventListener('click', function () {
      deleteCurrent('CASCADE_SUBTREE');
    });

    byId('btn-keep-remote').addEventListener('click', function () {
      if (!state.draft) return;
      var conflict = state.conflicts[state.draft.id];
      delete state.conflicts[state.draft.id];
      state.diffOpen = false;
      if (conflict && conflict.serverSnapshot) {
        var idx = state.stars.findIndex(function (s) { return s.id === conflict.serverSnapshot.id; });
        if (idx >= 0) state.stars[idx] = conflict.serverSnapshot;
        loadDraftFromStar(conflict.serverSnapshot);
        byId('save-status').textContent = '已保留远端 v' + conflict.serverSnapshot.version;
      } else {
        state.selectedId = null;
        state.draft = null;
      }
      renderAll();
    });

    byId('btn-overwrite-local').addEventListener('click', function () {
      if (!state.draft) return;
      var conflict = state.conflicts[state.draft.id];
      if (!conflict || conflict.actualVersion === null) {
        byId('save-status').textContent = '星体已在远端删除，无法覆盖';
        byId('save-status').classList.add('is-error');
        return;
      }
      saveDraft(conflict.actualVersion);
    });

    byId('btn-toggle-diff').addEventListener('click', function () {
      state.diffOpen = !state.diffOpen;
      renderEditor();
    });

    byId('conflict-badge').addEventListener('click', function () {
      var ids = Object.keys(state.conflicts);
      if (ids.length > 0) selectStar(ids[0]);
    });
  }

  async function bootstrap() {
    document.addEventListener('stardust:auth-expired', function () {
      showPinView('会话已失效，请输入最新 PIN');
    });
    bindEvents();
    var res = await apiFetch('/api/auth/me', { method: 'GET' });
    if (res.ok) {
      showWorkbench();
      await loadSnapshot(false);
      connectSse();
    } else {
      showPinView('');
    }
  }

  bootstrap();
})();
