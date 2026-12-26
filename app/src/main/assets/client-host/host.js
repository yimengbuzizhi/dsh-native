(function () {
  'use strict';

  var params = new URLSearchParams(location.search);
  var pluginId = params.get('plugin') || '';
  var entryPath = params.get('entry') || 'lib/client.js';
  var pluginName = params.get('name') || pluginId;
  var containerKind = params.get('container') || 'floating';
  var slotsParam = params.get('slots') || (containerKind === 'floating' ? 'shell.overlay' : '*');
  var allowedSlots = slotsParam === '*'
    ? null
    : slotsParam.split(',').map(function (s) { return s.trim(); }).filter(Boolean);
  var ORIGIN = 'https://' + location.host;
  var PLUGIN_BASE = ORIGIN + '/plugin';

  if (document.body) {
    document.body.classList.add('dsh-' + containerKind);
  }

  var native = window.DSHNative || {
    state: function () { return '{}'; },
    info: function () { return '{}'; },
    log: function () {},
    ready: function () {},
    moveWindowBy: function () {},
    endDrag: function () {},
    collapse: function () {},
    openApp: function () {},
    kvGet: function () { return ''; },
    kvSet: function () {},
    setContentSize: function () {},
    setPassThrough: function () {},
    container: function () { return '{}'; },
    setTitle: function () {},
    closeSelf: function () {},
    postMessage: function () {},
    theme: function () { return '{}'; },
    device: function () { return '{}'; },
    openExternalUrl: function () {},
    httpRequest: null
  };

  function log(message) {
    try { native.log(String(message)); } catch (e) {}
  }

  function showStatus(message) {
    var box = document.getElementById('ds-status');
    if (!box) return;
    box.style.display = 'block';
    box.textContent = String(message);
    log('status: ' + message);
  }

  // ---- 主题同步：应用 data-theme="dark"|"light" 驱动全部 --dsw-alias-* Token ----
  var currentTheme = { dark: false, liquid: true };
  var themeListeners = [];
  function applyTheme(info) {
    if (!info || typeof info !== 'object') return;
    currentTheme = Object.assign({}, currentTheme, info);
    var dark = !!currentTheme.dark;
    document.documentElement.setAttribute('data-theme', dark ? 'dark' : 'light');
    document.documentElement.classList.toggle('dark', dark);
    themeListeners.slice().forEach(function (fn) { try { fn(currentTheme); } catch (e) {} });
  }
  try {
    applyTheme(JSON.parse(native.theme ? native.theme() : '{}'));
  } catch (e) {}
  window.__clientTheme = function (json) {
    try { applyTheme(JSON.parse(json)); } catch (e) {}
  };

  // ---- 外链桥接：拦截 window.open(url) 打开手机系统浏览器 ----
  var origOpen = window.open;
  window.open = function (url) {
    if (typeof url === 'string' && /^https?:\/\//i.test(url) && native.openExternalUrl) {
      try { native.openExternalUrl(url); return null; } catch (e) {}
    }
    return origOpen ? origOpen.apply(window, arguments) : null;
  };

  // ---- 容器能力 ----
  var containerInfo = { kind: containerKind, pluginId: pluginId, name: pluginName, title: pluginName, capabilities: [] };
  try {
    var bootContainer = JSON.parse(native.container ? native.container() : '{}');
    if (bootContainer && bootContainer.kind) containerInfo = bootContainer;
  } catch (e) {}
  var containerMessageHandlers = [];

  window.__DSH_CONTAINER__ = {
    info: function () { return containerInfo; },
    kind: containerInfo.kind || containerKind,
    close: function () { try { native.closeSelf(); } catch (e) {} },
    setTitle: function (title) {
      containerInfo.title = String(title == null ? '' : title).slice(0, 80);
      try { native.setTitle(containerInfo.title); } catch (e) {}
    },
    postMessage: function (message) {
      var text = typeof message === 'string' ? message : JSON.stringify(message);
      try { native.postMessage(String(text).slice(0, 4000)); } catch (e) {}
    },
    theme: function () { return currentTheme; },
    device: function () {
      try { return JSON.parse(native.device ? native.device() : '{}'); } catch (e) { return {}; }
    },
    onMessage: function (handler) {
      if (typeof handler !== 'function') return function () {};
      containerMessageHandlers.push(handler);
      return function () {
        var index = containerMessageHandlers.indexOf(handler);
        if (index >= 0) containerMessageHandlers.splice(index, 1);
      };
    }
  };

  window.__containerMessage = function (json) {
    var value = json;
    try { value = JSON.parse(json); } catch (e) {}
    containerMessageHandlers.slice().forEach(function (fn) {
      try { fn(value); } catch (e) { log('container message error: ' + (e && e.message || e)); }
    });
  };

  window.__DSH_PROXY_BRIDGE__ = PLUGIN_BASE;

  // ---- 宿主适配层 API ----
  var sessionHandlers = [];
  window.__DSH_HOST__ = {
    pluginId: pluginId,
    native: native,
    log: log,
    kvGet: function (key) { try { return String(native.kvGet(String(key)) || ''); } catch (e) { return ''; } },
    kvSet: function (key, value) { try { native.kvSet(String(key), String(value)); } catch (e) {} },
    setContentSize: function (widthDp, heightDp) {
      try { native.setContentSize(Number(widthDp) || 0, Number(heightDp) || 0); } catch (e) {}
    },
    currentSession: function () { return snapshot; },
    onSession: function (handler) {
      if (typeof handler !== 'function') return function () {};
      sessionHandlers.push(handler);
      try { handler(snapshot); } catch (e) {}
      return function () {
        var index = sessionHandlers.indexOf(handler);
        if (index >= 0) sessionHandlers.splice(index, 1);
      };
    }
  };

  // ---- HTTP 路由桥：fetch('/...') 自动直连常驻插件 ctx.webServer ----
  var pendingHttp = {};
  var httpSeq = 0;

  function bytesToBase64(bytes) {
    var bin = '';
    for (var i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
    return btoa(bin);
  }
  function base64ToUint8Array(b64) {
    if (!b64) return new Uint8Array(0);
    var bin = atob(b64);
    var arr = new Uint8Array(bin.length);
    for (var i = 0; i < bin.length; i++) arr[i] = bin.charCodeAt(i);
    return arr;
  }
  function utf8EncodeToBase64(str) {
    if (typeof TextEncoder === 'function') {
      return bytesToBase64(new TextEncoder().encode(String(str)));
    }
    return btoa(unescape(encodeURIComponent(String(str))));
  }
  function bodyToBase64(body) {
    if (body == null) return Promise.resolve('');
    if (typeof body === 'string') return Promise.resolve(utf8EncodeToBase64(body));
    if (body instanceof Uint8Array) return Promise.resolve(bytesToBase64(body));
    if (body instanceof ArrayBuffer) return Promise.resolve(bytesToBase64(new Uint8Array(body)));
    if (typeof URLSearchParams === 'function' && body instanceof URLSearchParams) {
      return Promise.resolve(utf8EncodeToBase64(body.toString()));
    }
    if (typeof Blob === 'function' && body instanceof Blob && typeof body.arrayBuffer === 'function') {
      return body.arrayBuffer().then(function (ab) { return bytesToBase64(new Uint8Array(ab)); });
    }
    return Promise.resolve(utf8EncodeToBase64(String(body)));
  }

  window.__dshHttpResult = function (reqId, payloadJson) {
    var entry = pendingHttp[reqId];
    if (!entry) return;
    delete pendingHttp[reqId];
    try {
      var data = JSON.parse(payloadJson || '{}');
      var bytes = base64ToUint8Array(data.bodyBase64 || '');
      var status = Number(data.status || 200);
      var hdrs = new Headers(data.headers || {});
      entry.resolve(new Response(bytes, { status: status, headers: hdrs }));
    } catch (e) {
      entry.reject(e);
    }
  };

  function bridgeHttpRequest(pathWithQuery, init) {
    var opts = init || {};
    var method = String(opts.method || 'GET').toUpperCase();
    var headersObj = {};
    if (opts.headers) {
      if (typeof Headers === 'function' && opts.headers instanceof Headers) {
        opts.headers.forEach(function (v, k) { headersObj[k] = v; });
      } else if (Array.isArray(opts.headers)) {
        opts.headers.forEach(function (pair) { if (pair && pair.length >= 2) headersObj[pair[0]] = String(pair[1]); });
      } else if (typeof opts.headers === 'object') {
        Object.keys(opts.headers).forEach(function (k) { headersObj[k] = String(opts.headers[k]); });
      }
    }
    return bodyToBase64(opts.body).then(function (b64) {
      return new Promise(function (resolve, reject) {
        var reqId = 'h' + (++httpSeq);
        pendingHttp[reqId] = { resolve: resolve, reject: reject };
        try {
          native.httpRequest(reqId, method, pathWithQuery, JSON.stringify(headersObj), b64);
        } catch (e) {
          delete pendingHttp[reqId];
          reject(e);
        }
      });
    });
  }

  var realFetch = typeof window.fetch === 'function' ? window.fetch.bind(window) : null;
  function hostFetch(input, init) {
    var url = typeof input === 'string' ? input : (input && input.url) || '';
    var handler = window.__DSH_HOST_FETCH__;
    if (typeof handler === 'function' && url) {
      var handled = null;
      try { handled = handler(url, init || {}); } catch (e) { log('host fetch error: ' + (e && e.message || e)); }
      if (handled && typeof handled.then === 'function') return handled;
      if (handled) return Promise.resolve(handled);
    }
    // 站内相对路径（非 /host/、/plugin/）：经 DSHNative.httpRequest 路由至常驻插件 ctx.webServer
    if (url && typeof native.httpRequest === 'function') {
      var relPath = null;
      if (url.charAt(0) === '/') {
        relPath = url;
      } else if (url.indexOf(ORIGIN + '/') === 0) {
        relPath = url.slice(ORIGIN.length);
      }
      if (relPath && relPath.indexOf('/host/') !== 0 && relPath.indexOf('/plugin/') !== 0) {
        return bridgeHttpRequest(relPath, init || {});
      }
    }
    if (realFetch) return realFetch(input, init);
    return Promise.reject(new Error('fetch unavailable'));
  }
  window.__DSH_TRANSPORT__ = { fetch: hostFetch };
  window.fetch = hostFetch;

  // ---- 悬浮窗触摸区域上报（仅 floating 模式使用） ----
  var lastRegionJson = '';
  function reportTouchRegion() {
    if (containerKind !== 'floating' || !native.setTouchRegion) return;
    var vw = window.innerWidth, vh = window.innerHeight;
    var rects = [];
    var nodes = document.querySelectorAll('body *');
    for (var i = 0; i < nodes.length; i += 1) {
      var el = nodes[i];
      if (el === document.body || el === document.documentElement) continue;
      if (el.id === 'ds-root' || el.id === 'ds-slots') continue;
      if (el.getAttribute && el.getAttribute('data-slot') !== null) continue;
      var cs = getComputedStyle(el);
      if (cs.display === 'none' || cs.visibility === 'hidden' || Number(cs.opacity) === 0 || cs.pointerEvents === 'none') continue;
      var r = el.getBoundingClientRect();
      if (r.width < 3 || r.height < 3) continue;
      var left = Math.max(0, r.left), top = Math.max(0, r.top);
      var right = Math.min(vw, r.right), bottom = Math.min(vh, r.bottom);
      if (right - left < 3 || bottom - top < 3) continue;
      rects.push([Math.round(left), Math.round(top), Math.round(right - left), Math.round(bottom - top)]);
    }
    var json = JSON.stringify(rects);
    if (json === lastRegionJson) return;
    lastRegionJson = json;
    try { native.setTouchRegion(json); } catch (e) {}
  }

  var lastReportedHeight = -1;
  function reportInAppHeight() {
    if (containerKind !== 'inapp' || !native.setContentSize) return;
    var slotsEl = document.getElementById('ds-slots');
    var rootEl = document.getElementById('ds-root');
    var h = Math.max(slotsEl ? slotsEl.scrollHeight : 0, rootEl ? rootEl.scrollHeight : 0);
    if (h !== lastReportedHeight) {
      lastReportedHeight = h;
      try { native.setContentSize(window.innerWidth || 0, h); } catch (e) {}
    }
  }

  var regionTimer = 0;
  function scheduleLayoutReport() {
    if (regionTimer) return;
    regionTimer = setTimeout(function () {
      regionTimer = 0;
      reportTouchRegion();
      reportInAppHeight();
    }, 100);
  }

  // ---- 会话快照 ----
  var snapshot = { running: false, nodes: [], pending: [], sessionId: 'dsh-native' };
  try {
    var bootState = JSON.parse(native.state() || '{}');
    if (bootState && bootState.session) snapshot = bootState.session;
  } catch (e) {}
  var listeners = [];
  var sessionFace = {
    sessionId: 'dsh-native',
    getSnapshot: function () { return snapshot; },
    subscribe: function (fn) {
      listeners.push(fn);
      return function () { var i = listeners.indexOf(fn); if (i >= 0) listeners.splice(i, 1); };
    }
  };
  var EMPTY_CONVERSATION_VIEWS = { get: function () { return undefined; } };
  var cachedConversationSource = null;
  var cachedConversationSnapshot = null;
  function conversationSnapshotOf() {
    if (cachedConversationSource !== snapshot) {
      cachedConversationSource = snapshot;
      cachedConversationSnapshot = {
        sessionId: snapshot.sessionId,
        running: snapshot.running,
        nodes: snapshot.nodes,
        pending: snapshot.pending,
        views: EMPTY_CONVERSATION_VIEWS
      };
    }
    return cachedConversationSnapshot;
  }
  var sessionSnapshotListeners = [];
  var sessionSnapshotObservable = {
    getSnapshot: conversationSnapshotOf,
    subscribe: function (fn) {
      sessionSnapshotListeners.push(fn);
      return function () { var i = sessionSnapshotListeners.indexOf(fn); if (i >= 0) sessionSnapshotListeners.splice(i, 1); };
    }
  };
  var provideListeners = [];
  var provideInfo = null;
  var provideInfoSessionId;
  function currentProvideInfoOf() {
    var sessionId = snapshot ? snapshot.sessionId : undefined;
    if (provideInfo === null || provideInfoSessionId !== sessionId) {
      provideInfoSessionId = sessionId;
      provideInfo = {
        sessionId: sessionId,
        hooks: { session: sessionId === undefined ? undefined : sessionSnapshotObservable },
        props: {}
      };
    }
    return provideInfo;
  }
  var currentProvideInfo = {
    getSnapshot: currentProvideInfoOf,
    subscribe: function (fn) {
      provideListeners.push(fn);
      return function () { var i = provideListeners.indexOf(fn); if (i >= 0) provideListeners.splice(i, 1); };
    }
  };
  var sessionListListeners = [];
  var sessionListSnapshot = {
    ids: snapshot && snapshot.sessionId ? [snapshot.sessionId] : [],
    byId: {},
    current: snapshot && snapshot.sessionId,
    phase: 'ready',
    subagentsByParent: {},
    jobsBySession: {},
    currentAddress: undefined
  };
  var sessions = {
    list: {
      getSnapshot: function () { return sessionListSnapshot; },
      subscribe: function (fn) {
        if (typeof fn !== 'function') return function () {};
        sessionListListeners.push(fn);
        return function () { var i = sessionListListeners.indexOf(fn); if (i >= 0) sessionListListeners.splice(i, 1); };
      }
    },
    binding: function () { return { session: sessionFace }; },
    scope: function () { return sessionFace; },
    active: function () { return snapshot && snapshot.sessionId; },
    currentProvideInfo: currentProvideInfo
  };

  window.__clientSession = function (json) {
    var previousSessionId = snapshot && snapshot.sessionId;
    try { snapshot = JSON.parse(json); } catch (e) { return; }
    listeners.slice().forEach(function (fn) { try { fn(); } catch (e) {} });
    sessionHandlers.slice().forEach(function (fn) { try { fn(snapshot); } catch (e) {} });
    sessionSnapshotListeners.slice().forEach(function (fn) { try { fn(); } catch (e) {} });
    if (previousSessionId !== snapshot.sessionId) {
      sessionListSnapshot = {
        ids: snapshot.sessionId ? [snapshot.sessionId] : [],
        byId: {},
        current: snapshot.sessionId,
        phase: 'ready',
        subagentsByParent: {},
        jobsBySession: {},
        currentAddress: undefined
      };
      sessionListListeners.slice().forEach(function (fn) { try { fn(); } catch (e) {} });
      provideListeners.slice().forEach(function (fn) { try { fn(); } catch (e) {} });
    }
  };

  // ---- @deepseek-ai/dsh-client-runtime & @deepseek-ai/dsh-client-store ----
  function noop() { return undefined; }
  function sameValue(a, b) { return a === b || (a !== a && b !== b); }
  function shallowEqual(a, b) {
    if (sameValue(a, b)) return true;
    if (typeof a !== 'object' || a === null || typeof b !== 'object' || b === null) return false;
    var keysA = Object.keys(a);
    var keysB = Object.keys(b);
    if (keysA.length !== keysB.length) return false;
    for (var i = 0; i < keysA.length; i += 1) {
      if (!Object.prototype.hasOwnProperty.call(b, keysA[i]) || !sameValue(a[keysA[i]], b[keysA[i]])) return false;
    }
    return true;
  }
  function jsonEqual(a, b) { try { return JSON.stringify(a) === JSON.stringify(b); } catch (e) { return false; } }
  function cloneState(value) {
    if (value === null || typeof value !== 'object') return value;
    try { return JSON.parse(JSON.stringify(value)); } catch (e) { return value; }
  }
  function createSnapshotStore(init, persistName) {
    var state = init;
    var storeListeners = [];
    function persist() {
      if (!persistName) return;
      try { window.localStorage.setItem(persistName, JSON.stringify(state)); } catch (e) {}
    }
    function notify() {
      storeListeners.slice().forEach(function (fn) { try { fn(); } catch (e) {} });
    }
    if (persistName) {
      try {
        var raw = window.localStorage.getItem(persistName);
        if (raw !== null) state = JSON.parse(raw);
      } catch (e) {}
    }
    return {
      getSnapshot: function () { return state; },
      subscribe: function (fn) {
        if (typeof fn !== 'function') return noop;
        storeListeners.push(fn);
        return function () { var i = storeListeners.indexOf(fn); if (i >= 0) storeListeners.splice(i, 1); };
      },
      update: function (mutator) {
        if (typeof mutator !== 'function') return;
        var draft = cloneState(state);
        mutator(draft);
        if (jsonEqual(state, draft)) return;
        state = draft;
        persist();
        notify();
      },
      set: function (next) {
        if (jsonEqual(state, next)) return;
        state = next;
        persist();
        notify();
      }
    };
  }
  function defineStore(decl) {
    if (!decl || typeof decl.init !== 'function') {
      throw new Error('defineStore 需要 { init, actions }');
    }
    var declActions = decl.actions || {};
    return {
      spec: decl,
      create: function (scopeKey) {
        var persistKey = decl.persist === undefined ? undefined
          : (scopeKey === undefined ? decl.persist : String(decl.persist) + '.' + String(scopeKey));
        var store = createSnapshotStore(decl.init(), persistKey);
        var actions = {};
        Object.keys(declActions).forEach(function (key) {
          var mutate = declActions[key];
          if (typeof mutate !== 'function') return;
          actions[key] = function () {
            var params = Array.prototype.slice.call(arguments);
            store.update(function (draft) { mutate.apply(null, [draft].concat(params)); });
          };
        });
        return {
          actions: actions,
          getSnapshot: store.getSnapshot,
          subscribe: store.subscribe,
          store: store,
          clearPersisted: function () {
            if (persistKey != null) { try { window.localStorage.removeItem(persistKey); } catch (e) {} }
          }
        };
      }
    };
  }
  var clientRuntime = {
    defineStore: defineStore,
    createSnapshotStore: createSnapshotStore,
    shallowEqual: shallowEqual
  };

  // ---- @deepseek-ai/dsh-client-ui-primitives（全套真实 DSH 液态玻璃 React 原语 + 图标代理） ----
  var R = window.React;
  function h(type, props) {
    var args = [type, props].concat(Array.prototype.slice.call(arguments, 2));
    return R.createElement.apply(R, args);
  }
  function makeSvgIcon(pathD, extra) {
    return function DshIcon(props) {
      var p = props || {};
      var size = p.size || p.width || 16;
      return h('svg', Object.assign({
        width: size, height: size, viewBox: '0 0 24 24', fill: 'none',
        stroke: 'currentColor', strokeWidth: 1.8, strokeLinecap: 'round', strokeLinejoin: 'round',
        style: Object.assign({ display: 'inline-block', verticalAlign: 'middle', flexShrink: 0 }, p.style)
      }, extra || {}, { className: p.className }), h('path', { d: pathD }));
    };
  }
  var ICON_PATHS = {
    Check: 'M5 13l4 4L19 7',
    Close: 'M18 6L6 18M6 6l12 12',
    Plus: 'M12 5v14M5 12h14',
    Refresh: 'M21 12a9 9 0 1 1-2.64-6.36M21 3v6h-6',
    Search: 'M11 19a8 8 0 1 0 0-16 8 8 0 0 0 0 16zm10 2-4.35-4.35',
    Settings: 'M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6zm7.4-2.5 1.6-1.2-1.6-2.8-1.9.4a6 6 0 0 0-1.4-.8L15.6 6h-3.2l-.5 2.1a6 6 0 0 0-1.4.8l-1.9-.4L7 11.3l1.6 1.2v1.6L7 15.3l1.6 2.8 1.9-.4c.4.3.9.6 1.4.8l.5 2.1h3.2l.5-2.1c.5-.2 1-.5 1.4-.8l1.9.4 1.6-2.8-1.6-1.2z',
    ChevronDown: 'M6 9l6 6 6-6',
    ChevronUp: 'M18 15l-6-6-6 6',
    ChevronRight: 'M9 18l6-6-6-6',
    Copy: 'M9 9h10v10H9zM5 15H4a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1h10a1 1 0 0 1 1 1v1',
    Trash: 'M3 6h18M8 6V4h8v2m-9 0 1 14h8l1-14',
    Edit: 'M12 20h9M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4z',
    Download: 'M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4M7 10l5 5 5-5M12 15V3',
    Play: 'M6 4l14 8-14 8z',
    Stop: 'M6 6h12v12H6z',
    Send: 'M22 2L11 13M22 2l-7 20-4-9-9-4z',
    Globe: 'M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zM2 12h20M12 2a15 15 0 0 1 0 20M12 2a15 15 0 0 0 0 20',
    Sparkle: 'M12 3l2 7 7 2-7 2-2 7-2-7-7-2 7-2z',
    Folder: 'M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z',
    Code: 'M16 18l6-6-6-6M8 6l-6 6 6 6',
    Link: 'M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71',
    Ellipsis: 'M5 12h.01M12 12h.01M19 12h.01',
    User: 'M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2M12 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8z',
    Default: 'M12 5a7 7 0 1 0 0 14 7 7 0 0 0 0-14z'
  };
  function iconForName(name) {
    var keys = Object.keys(ICON_PATHS);
    for (var i = 0; i < keys.length; i++) {
      if (keys[i] !== 'Default' && name.indexOf(keys[i]) >= 0) return makeSvgIcon(ICON_PATHS[keys[i]]);
    }
    return makeSvgIcon(ICON_PATHS.Default);
  }
  var uiPrimitivesBase = {
    Button: function Button(props) {
      var p = props || {};
      var variant = p.variant || 'secondary';
      var bg = variant === 'primary' ? 'var(--dsw-alias-button-primary-fill)'
        : variant === 'danger' ? 'var(--dsw-alias-danger)'
        : variant === 'ghost' ? 'transparent' : 'var(--dsw-alias-button-elevated-fill)';
      var fg = (variant === 'primary' || variant === 'danger') ? '#fff' : 'var(--dsw-alias-label-primary)';
      return h('button', Object.assign({
        type: p.type || 'button',
        disabled: !!p.disabled,
        onClick: p.onClick,
        title: p.title,
        className: p.className,
        style: Object.assign({
          display: 'inline-flex', alignItems: 'center', justifyContent: 'center', gap: '6px',
          padding: p.size === 'sm' ? '5px 10px' : '8px 14px', borderRadius: '12px',
          border: variant === 'ghost' ? 'none' : '1px solid var(--dsw-alias-border-l2)',
          background: bg, color: fg, fontSize: '13px', fontWeight: 500, cursor: p.disabled ? 'not-allowed' : 'pointer',
          opacity: p.disabled ? 0.55 : 1
        }, p.style)
      }), p.children);
    },
    Input: function Input(props) {
      var p = props || {};
      return h('input', Object.assign({}, p, {
        style: Object.assign({
          padding: '8px 12px', borderRadius: '12px', border: '1px solid var(--dsw-alias-border-l2)',
          background: 'var(--dsw-specific-input-major)', color: 'var(--dsw-alias-label-primary)',
          fontSize: '13px', outline: 'none', width: '100%', boxSizing: 'border-box'
        }, p.style)
      }));
    },
    Switch: function Switch(props) {
      var p = props || {};
      var checked = !!(p.checked !== undefined ? p.checked : p.value);
      var toggle = function () {
        if (p.disabled) return;
        if (typeof p.onChange === 'function') p.onChange(!checked);
        if (typeof p.onCheckedChange === 'function') p.onCheckedChange(!checked);
      };
      return h('button', {
        type: 'button', role: 'switch', 'aria-checked': checked, onClick: toggle,
        style: Object.assign({
          width: '40px', height: '24px', borderRadius: '999px', border: 'none', padding: '2px',
          background: checked ? 'var(--dsw-alias-accent)' : 'var(--dsw-alias-border-l3)',
          display: 'inline-flex', alignItems: 'center', justifyContent: checked ? 'flex-end' : 'flex-start',
          cursor: 'pointer', transition: 'background .18s ease'
        }, p.style)
      }, h('span', {
        style: { width: '20px', height: '20px', borderRadius: '50%', background: 'var(--dsw-alias-switch-thumb)', boxShadow: '0 1px 4px rgba(0,0,0,.22)' }
      }));
    },
    Modal: function Modal(props) {
      var p = props || {};
      var open = p.open !== undefined ? p.open : (p.isOpen !== undefined ? p.isOpen : true);
      if (!open) return null;
      return h('div', {
        onClick: function (e) { if (e.target === e.currentTarget && p.onClose) p.onClose(); },
        style: {
          position: 'fixed', inset: 0, zIndex: 9999, background: 'var(--dsw-alias-bg-mask-1)',
          backdropFilter: 'blur(12px)', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: '16px'
        }
      }, h('div', {
        className: p.className,
        style: Object.assign({
          background: 'var(--dsw-alias-bg-overlay)', color: 'var(--dsw-alias-label-primary)',
          border: '1px solid var(--dsw-alias-border-l2)', borderRadius: '20px',
          padding: '18px', maxWidth: '520px', width: '100%', maxHeight: '85vh', overflow: 'auto',
          boxShadow: 'var(--dsw-shadow-lv3)'
        }, p.style)
      }, p.title ? h('div', { style: { fontWeight: 600, fontSize: '15px', marginBottom: '12px' } }, p.title) : null, p.children));
    },
    Pill: function Pill(props) {
      var p = props || {};
      return h('span', {
        className: p.className, onClick: p.onClick,
        style: Object.assign({
          display: 'inline-flex', alignItems: 'center', gap: '4px', padding: '3px 9px', borderRadius: '999px',
          background: 'var(--dsw-alias-accent-soft)', color: 'var(--dsw-alias-accent)', fontSize: '12px', fontWeight: 500
        }, p.style)
      }, p.children);
    },
    Tag: function Tag(props) {
      var p = props || {};
      return h('span', {
        className: p.className,
        style: Object.assign({
          display: 'inline-flex', alignItems: 'center', gap: '4px', padding: '2px 8px', borderRadius: '8px',
          background: 'var(--dsw-alias-bg-subtle)', color: 'var(--dsw-alias-label-secondary)',
          border: '1px solid var(--dsw-alias-border-l1)', fontSize: '11px'
        }, p.style)
      }, p.children);
    },
    SegmentedControl: function SegmentedControl(props) {
      var p = props || {};
      var items = p.options || p.items || [];
      var val = p.value;
      return h('div', {
        style: Object.assign({
          display: 'inline-flex', gap: '4px', padding: '3px', borderRadius: '12px',
          background: 'var(--dsw-alias-bg-subtle)', border: '1px solid var(--dsw-alias-border-l1)'
        }, p.style)
      }, items.map(function (item, idx) {
        var iv = typeof item === 'object' ? (item.value !== undefined ? item.value : item.id) : item;
        var label = typeof item === 'object' ? (item.label || item.title || iv) : item;
        var active = iv === val;
        return h('button', {
          key: String(iv || idx), type: 'button',
          onClick: function () { if (p.onChange) p.onChange(iv); },
          style: {
            padding: '5px 10px', borderRadius: '9px', border: 'none', fontSize: '12px', fontWeight: active ? 600 : 400,
            background: active ? 'var(--dsw-alias-button-elevated-fill)' : 'transparent',
            color: active ? 'var(--dsw-alias-label-primary)' : 'var(--dsw-alias-label-secondary)', cursor: 'pointer'
          }
        }, label);
      }));
    },
    DisclosureRow: function DisclosureRow(props) {
      var p = props || {};
      var st = R.useState(!!p.defaultOpen);
      var open = p.open !== undefined ? p.open : st[0];
      return h('div', { style: Object.assign({ borderBottom: '1px solid var(--dsw-alias-hairline)', padding: '8px 0' }, p.style) },
        h('div', {
          onClick: function () { if (p.onToggle) p.onToggle(!open); else st[1](!open); },
          style: { display: 'flex', alignItems: 'center', justifyContent: 'space-between', cursor: 'pointer', fontWeight: 500, fontSize: '13px' }
        }, p.title || p.header, h('span', null, open ? '▾' : '▸')),
        open ? h('div', { style: { paddingTop: '8px' } }, p.children) : null
      );
    },
    StateDot: function StateDot(props) {
      var p = props || {};
      var col = p.color || (p.state === 'error' ? 'var(--dsw-alias-state-error-primary)'
        : p.state === 'warn' ? 'var(--dsw-alias-state-warn-primary)'
        : 'var(--dsw-alias-state-success-primary)');
      return h('span', { style: Object.assign({ display: 'inline-block', width: '8px', height: '8px', borderRadius: '50%', background: col }, p.style) });
    },
    ConnectionIndicator: function ConnectionIndicator(props) {
      return uiPrimitivesBase.StateDot(Object.assign({ state: 'ok' }, props));
    },
    Tooltip: function Tooltip(props) {
      var p = props || {};
      return h('span', { title: typeof p.content === 'string' ? p.content : (p.title || '') }, p.children);
    },
    Toast: function Toast(props) {
      var p = props || {};
      return h('div', {
        style: Object.assign({
          padding: '8px 14px', borderRadius: '12px', background: 'var(--dsw-alias-toast-bg)',
          color: '#fff', fontSize: '13px'
        }, p.style)
      }, p.children || p.message);
    },
    Menu: function Menu(props) {
      var p = props || {};
      return h('div', {
        style: Object.assign({
          background: 'var(--dsw-specific-menu)', border: '1px solid var(--dsw-alias-border-l2)',
          borderRadius: '14px', padding: '6px', boxShadow: 'var(--dsw-shadow-lv2)'
        }, p.style)
      }, p.children);
    },
    MarkdownText: function MarkdownText(props) {
      var p = props || {};
      return h('div', { style: Object.assign({ whiteSpace: 'pre-wrap', lineHeight: 1.55, fontSize: '13px' }, p.style) }, p.text || p.content || p.children);
    },
    DiffBlock: function DiffBlock(props) {
      var p = props || {};
      return h('pre', { style: { fontFamily: 'var(--dsw-font-mono)', fontSize: '12px', overflow: 'auto', padding: '10px', borderRadius: '10px', background: 'var(--dsw-alias-markdown-code-block)' } }, p.diff || p.content || p.children);
    },
    ReadBlock: function ReadBlock(props) {
      var p = props || {};
      return h('pre', { style: { fontFamily: 'var(--dsw-font-mono)', fontSize: '12px', overflow: 'auto', padding: '10px', borderRadius: '10px', background: 'var(--dsw-alias-markdown-code-block)' } }, p.content || p.text || p.children);
    },
    TerminalBlock: function TerminalBlock(props) {
      var p = props || {};
      return h('pre', { style: { fontFamily: 'var(--dsw-font-mono)', fontSize: '12px', overflow: 'auto', padding: '10px', borderRadius: '10px', background: 'rgba(12,16,24,.88)', color: '#e2e8f0' } }, p.output || p.content || p.children);
    },
    FileTypeIcon: function FileTypeIcon(props) { return makeSvgIcon(ICON_PATHS.Folder)(props); },
    writeClipboard: function (text) {
      try {
        if (navigator.clipboard && navigator.clipboard.writeText) return navigator.clipboard.writeText(String(text || ''));
      } catch (e) {}
      return Promise.resolve();
    }
  };
  uiPrimitivesBase.SegmentedTabs = uiPrimitivesBase.SegmentedControl;
  var uiPrimitives = typeof Proxy === 'function' ? new Proxy(uiPrimitivesBase, {
    get: function (target, prop) {
      if (prop in target) return target[prop];
      if (typeof prop === 'string' && prop.indexOf('Icon') === 0) {
        var comp = iconForName(prop);
        target[prop] = comp;
        return comp;
      }
      return undefined;
    }
  }) : uiPrimitivesBase;

  // ---- locale 服务（支持 register / t / bind） ----
  var localeDictionaries = {};
  function activeLanguage() {
    var nav = window.navigator || {};
    var language = String(nav.language || nav.userLanguage || 'zh').toLowerCase();
    return language.indexOf('zh') === 0 ? 'zh' : 'en';
  }
  var locale = {
    language: activeLanguage,
    register: function (namespace, dictionaries) {
      var ns = String(namespace == null ? '' : namespace);
      var entry = { zh: {}, en: {} };
      if (dictionaries && typeof dictionaries === 'object' && (dictionaries.zh || dictionaries['zh-CN'] || dictionaries.en)) {
        entry.zh = dictionaries.zh || dictionaries['zh-CN'] || {};
        entry.en = dictionaries.en || dictionaries['en-US'] || {};
      } else if (dictionaries && typeof dictionaries === 'object') {
        entry.zh = dictionaries;
        entry.en = dictionaries;
      }
      localeDictionaries[ns] = entry;
      return function () { if (localeDictionaries[ns] === entry) delete localeDictionaries[ns]; };
    },
    t: function (namespace, key, fallback) {
      var ns = String(namespace == null ? '' : namespace);
      var name = String(key == null ? '' : key);
      var entry = localeDictionaries[ns];
      if (entry) {
        var dict = entry[activeLanguage()] || entry.zh || entry.en || {};
        if (Object.prototype.hasOwnProperty.call(dict, name)) return String(dict[name]);
        var qualified = ns ? ns + '.' + name : name;
        if (Object.prototype.hasOwnProperty.call(dict, qualified)) return String(dict[qualified]);
        var other = entry.zh === dict ? entry.en : entry.zh;
        if (other && Object.prototype.hasOwnProperty.call(other, name)) return String(other[name]);
      }
      return fallback !== undefined ? String(fallback) : name;
    },
    bind: function (namespace) {
      var ns = String(namespace == null ? '' : namespace);
      var bound = function (key, fallback) { return locale.t(ns, key, fallback); };
      bound.t = bound;
      bound.register = function (dicts) { return locale.register(ns, dicts); };
      return bound;
    }
  };

  // ---- conversationEvents / conversationViews 服务 ----
  var conversationEventDefinitions = [];
  var conversationViewDefinitions = {};
  var conversationEvents = {
    register: function (definition) {
      conversationEventDefinitions.push(definition);
      return function () { var i = conversationEventDefinitions.indexOf(definition); if (i >= 0) conversationEventDefinitions.splice(i, 1); };
    },
    definitions: function () { return conversationEventDefinitions.slice(); },
    snapshot: function () { return { events: conversationEventDefinitions.length, views: Object.keys(conversationViewDefinitions) }; }
  };
  var conversationViews = {
    register: function (definition) {
      var target = definition && definition.target != null ? String(definition.target) : 'view-' + String(Object.keys(conversationViewDefinitions).length);
      conversationViewDefinitions[target] = definition;
      return function () { if (conversationViewDefinitions[target] === definition) delete conversationViewDefinitions[target]; };
    },
    get: function (target) { return conversationViewDefinitions[String(target)]; },
    snapshot: function () { return Object.keys(conversationViewDefinitions); }
  };

  // ---- require 白名单 ----
  function jsxElement(type, props, key) {
    var p = Object.assign({}, props || {});
    if (key !== undefined) p.key = key;
    var children = p.children;
    delete p.children;
    if (children === undefined) return window.React.createElement(type, p);
    if (Array.isArray(children)) return window.React.createElement.apply(null, [type, p].concat(children));
    return window.React.createElement(type, p, children);
  }
  var jsxRuntime = { Fragment: window.React.Fragment, jsx: jsxElement, jsxs: jsxElement, jsxDEV: jsxElement };

  function requireModule(name) {
    switch (name) {
      case 'react': return window.React;
      case 'react-dom': return window.ReactDOM;
      case 'react-dom/client':
        return {
          createRoot: function (el, opts) { return window.ReactDOM.createRoot(el, opts); },
          hydrateRoot: function (el, node, opts) { return window.ReactDOM.hydrateRoot(el, node, opts); }
        };
      case 'react/jsx-runtime':
      case 'react/jsx-dev-runtime':
        return jsxRuntime;
      case '@deepseek-ai/dsh-client-runtime':
      case '@deepseek-ai/dsh-client-runtime/client':
      case '@deepseek-ai/dsh-client-store':
        return clientRuntime;
      case '@deepseek-ai/dsh-client-ui-primitives':
        return uiPrimitives;
      case '@deepseek-ai/dsh-client-locale':
        return { locale: locale, default: locale };
      case '@deepseek-ai/dsh-client-ui-slots':
        return { slots: slots, default: slots };
      case '@deepseek-ai/dsh-client-ui-theme':
        return { theme: themeService, default: themeService };
      default:
        if (name.indexOf('@deepseek-ai/dsh-client-runtime/') === 0) return clientRuntime;
        if (name.indexOf('@deepseek-ai/dsh-client-store/') === 0) return clientRuntime;
        if (name.indexOf('@deepseek-ai/dsh-client-ui-primitives/') === 0) return uiPrimitives;
        if (name.indexOf('@deepseek-ai/dsh-') === 0) return {};
        throw new Error('宿主未提供模块：' + name);
    }
  }

  // ---- 全槽位 slots 系统（不再硬编码只渲染 shell.overlay！） ----
  var KNOWN_SLOTS = [
    'shell.overlay',
    'main',
    'sidebar.footer.action',
    'sidebar.panellist',
    'sidebar.right.pane.tab',
    'sidebar.right.pane.tab.title',
    'conversation.composer.dock',
    'conversation.input.right',
    'conversation.session.header.utilities',
    'conversation.view',
    'settings.section',
    'settings.plugin.item',
    'settings.plugins.tab',
    'plugins.bundle.config'
  ];
  var slotRegistrations = [];
  var slotRegistrationSeq = 0;
  var slotInjects = {};
  var slotRoots = {};
  var slotMounts = {};
  var declaredSlots = {};

  function slotAllowed(name) {
    if (!allowedSlots) return true;
    return allowedSlots.indexOf(name) >= 0;
  }
  function removeItem(list, item) {
    if (!list) return;
    var index = list.indexOf(item);
    if (index >= 0) list.splice(index, 1);
  }
  function flushSlotInjects(name) {
    var pending = slotInjects[name];
    if (!pending || !pending.length) return;
    delete slotInjects[name];
    pending.slice().forEach(function (item) {
      if (!item || item.disposed) return;
      try {
        var disposer = item.fn();
        if (typeof disposer === 'function') item.dispose = disposer;
      } catch (e) { log('slot inject failed: ' + (e && e.message || e)); }
    });
  }
  function announceSlot(name) {
    declaredSlots[String(name)] = true;
    flushSlotInjects(String(name));
  }
  function announceAllAllowedSlots() {
    var list = allowedSlots || KNOWN_SLOTS;
    for (var i = 0; i < list.length; i++) announceSlot(list[i]);
  }

  function useObservableFallback(observable, selector) {
    var version = R.useState(0);
    var forceUpdate = version[1];
    R.useEffect(function () {
      return observable.subscribe(function () { forceUpdate(function (n) { return n + 1; }); });
    }, [observable]);
    var value = observable.getSnapshot();
    return typeof selector === 'function' ? selector(value) : value;
  }
  function useObservable(observable, selector, eq) {
    if (!observable || typeof observable.getSnapshot !== 'function') {
      return typeof selector === 'function' ? selector(undefined) : undefined;
    }
    if (typeof R.useSyncExternalStore !== 'function') return useObservableFallback(observable, selector);
    var subscribe = R.useCallback(function (cb) { return observable.subscribe(cb); }, [observable]);
    var cache = R.useRef({ has: false, snapshot: null, value: undefined });
    var selectorRef = R.useRef(selector);
    selectorRef.current = selector;
    var eqRef = R.useRef(eq);
    eqRef.current = eq;
    var getSnapshot = R.useCallback(function () {
      var next = observable.getSnapshot();
      var current = cache.current;
      if (current.has && current.snapshot === next) return current.value;
      var value = typeof selectorRef.current === 'function' ? selectorRef.current(next) : next;
      if (current.has && typeof eqRef.current === 'function' && eqRef.current(current.value, value)) {
        current.snapshot = next;
        return current.value;
      }
      cache.current = { has: true, snapshot: next, value: value };
      return value;
    }, [observable]);
    return R.useSyncExternalStore(subscribe, getSnapshot, getSnapshot);
  }
  function asObservable(value) {
    if (value && typeof value.getSnapshot === 'function' && typeof value.subscribe === 'function') return value;
    return { getSnapshot: function () { return value; }, subscribe: function () { return noop; } };
  }
  var EMPTY_WORKSPACES_SNAPSHOT = { current: undefined, list: [], byId: {} };
  var emptyWorkspacesObservable = {
    getSnapshot: function () { return EMPTY_WORKSPACES_SNAPSHOT; },
    subscribe: function () { return noop; }
  };

  function buildSlotProps(reg) {
    var props = { runtime: { slot: reg.name, id: reg.id } };
    var instance = reg.storeInstance;
    if (instance && typeof instance.getSnapshot === 'function') {
      props.useStore = function (selector, eq) { return useObservable(instance, selector, eq); };
      props.actions = instance.actions || {};
    }
    var face = reg.injectFace || {};
    Object.keys(face).forEach(function (key) { if (key !== 'hooks') props[key] = face[key]; });
    var hooks = face.hooks;
    if (hooks && typeof hooks === 'object') {
      Object.keys(hooks).forEach(function (name) {
        var source = asObservable(hooks[name]);
        var propName = 'use' + name.charAt(0).toUpperCase() + name.slice(1);
        props[propName] = function (selector, eq) { return useObservable(source, selector, eq); };
      });
    }
    if (reg.locale !== undefined && reg.locale !== null && reg.locale !== '') {
      var namespace = String(reg.locale);
      props.t = function (key, fb) { return locale.t(namespace, key, fb); };
    }
    props.useSessions = function (selector, eq) { return useObservable(sessions.list, selector, eq); };
    props.useWorkspaces = function (selector, eq) { return useObservable(emptyWorkspacesObservable, selector, eq); };
    return props;
  }

  function renderSlots() {
    var host = document.getElementById('ds-slots');
    if (!host) return;
    var seen = {};
    slotRegistrations.slice().sort(function (a, b) { return (a.order || 0) - (b.order || 0); })
      .forEach(function (reg) {
        if (!slotAllowed(reg.name)) return;
        seen[reg.key] = true;
        if (!slotRoots[reg.key]) {
          var mount = document.createElement('div');
          mount.dataset.slot = reg.name;
          mount.dataset.slotId = reg.id;
          host.appendChild(mount);
          slotMounts[reg.key] = mount;
          slotRoots[reg.key] = window.ReactDOM.createRoot(mount);
        }
        try {
          slotRoots[reg.key].render(window.React.createElement(reg.component, buildSlotProps(reg)));
        } catch (e) {
          log('slot render failed (' + reg.name + '): ' + (e && e.message || e));
        }
      });
    Object.keys(slotRoots).forEach(function (key) {
      if (seen[key]) return;
      try { slotRoots[key].unmount(); } catch (e) {}
      var mount = slotMounts[key];
      if (mount && mount.parentNode) mount.parentNode.removeChild(mount);
      delete slotRoots[key];
      delete slotMounts[key];
    });
    scheduleLayoutReport();
  }

  function resolveStoreInstance(handleOrFactory) {
    var handle = typeof handleOrFactory === 'function' ? handleOrFactory() : handleOrFactory;
    if (!handle) return null;
    if (typeof handle.create === 'function') return handle.create();
    if (typeof handle.getSnapshot === 'function') return handle;
    return null;
  }

  var slots = {
    snapshot: function () {
      return slotRegistrations.map(function (reg) {
        return {
          name: reg.name, id: reg.id, order: reg.order || 0,
          locale: reg.locale || undefined, hasStore: !!reg.storeInstance,
          hooks: Object.keys((reg.injectFace && reg.injectFace.hooks) || {})
        };
      });
    },
    register: function (spec, component) {
      if (!spec || !spec.name || typeof component !== 'function') {
        throw new Error('slots.register 需要 {name} 与组件');
      }
      var reg = {
        key: String(spec.name) + '#' + (++slotRegistrationSeq),
        name: String(spec.name),
        id: String(spec.id || ''),
        order: Number(spec.order || 0),
        locale: spec.locale,
        storeInstance: null,
        injectFace: null,
        component: component
      };
      if (spec.store) {
        try { reg.storeInstance = resolveStoreInstance(spec.store); } catch (e) { reg.storeInstance = null; }
      }
      if (typeof spec.inject === 'function') {
        try {
          var injected = reg.storeInstance ? spec.inject(reg.storeInstance.actions) : spec.inject();
          reg.injectFace = injected && typeof injected === 'object' ? injected : {};
        } catch (e) { reg.injectFace = {}; }
      } else {
        reg.injectFace = {};
      }
      slotRegistrations.push(reg);
      renderSlots();
      flushSlotInjects(reg.name);
      return function () { removeItem(slotRegistrations, reg); renderSlots(); };
    },
    inject: function (name, fn) {
      if (typeof fn !== 'function') throw new Error('slots.inject 需要回调');
      var slotName = String(name);
      var exists = !!declaredSlots[slotName] || slotRegistrations.some(function (reg) { return reg.name === slotName; });
      if (exists) {
        try { return fn() || noop; } catch (e) { log('slot inject failed: ' + (e && e.message || e)); return noop; }
      }
      var item = { fn: fn, disposed: false, dispose: null };
      (slotInjects[slotName] = slotInjects[slotName] || []).push(item);
      return function () {
        if (item.disposed) return;
        item.disposed = true;
        removeItem(slotInjects[slotName], item);
        if (typeof item.dispose === 'function') { try { item.dispose(); } catch (e) {} item.dispose = null; }
      };
    },
    announce: function (name) { announceSlot(name); }
  };

  // ---- 扩展客户端 ctx 服务（支持全部 13 个真实 DSH 插件的 ctx.get / ctx.theme / ctx.provide） ----
  var themeService = {
    getSnapshot: function () { return currentTheme; },
    subscribe: function (fn) {
      if (typeof fn !== 'function') return noop;
      themeListeners.push(fn);
      return function () { var i = themeListeners.indexOf(fn); if (i >= 0) themeListeners.splice(i, 1); };
    },
    register: function (spec) {
      if (spec && typeof spec.css === 'string') {
        var styleEl = document.createElement('style');
        styleEl.textContent = spec.css;
        document.head.appendChild(styleEl);
        return function () { if (styleEl.parentNode) styleEl.parentNode.removeChild(styleEl); };
      }
      return noop;
    },
    isDark: function () { return !!currentTheme.dark; }
  };
  var disposers = [];
  var services = {
    slots: slots,
    sessions: sessions,
    locale: locale,
    theme: themeService,
    conversationEvents: conversationEvents,
    conversationViews: conversationViews,
    workspaces: { list: emptyWorkspacesObservable, current: function () { return undefined; } },
    jobs: { list: asObservable([]) },
    connection: { status: asObservable({ state: 'connected' }), isConnected: function () { return true; } },
    conversation: { current: sessionSnapshotObservable },
    remote: { isRemote: function () { return false; } },
    sidebarRight: { registerTab: function () { return noop; }, open: noop, close: noop },
    uiWorkspace: { current: emptyWorkspacesObservable },
    webUiSettings: { get: function (k, d) { return d; }, set: noop },
    configForms: { register: function () { return noop; } },
    modules: { list: function () { return []; } },
    layout: { isMobile: true }
  };
  var ctx = {
    get: function (name) { return services[String(name)]; },
    provide: function (name, value) {
      services[String(name)] = value;
      ctx[String(name)] = value;
      return noop;
    },
    inject: function (deps, cb) {
      if (typeof cb === 'function') { try { return cb(ctx) || noop; } catch (e) { log('client inject error: ' + (e && e.message || e)); } }
      return noop;
    },
    effect: function (fn) {
      try {
        var dispose = fn();
        if (typeof dispose === 'function') disposers.push(dispose);
        return dispose || noop;
      } catch (e) {
        log('effect error: ' + (e && e.message || e));
        return noop;
      }
    },
    on: function () { return noop; },
    slots: slots,
    sessions: sessions,
    locale: locale,
    theme: themeService,
    conversationEvents: conversationEvents,
    conversationViews: conversationViews,
    workspaces: services.workspaces,
    jobs: services.jobs,
    connection: services.connection,
    remote: services.remote,
    sidebarRight: services.sidebarRight,
    uiWorkspace: services.uiWorkspace,
    configForms: services.configForms,
    modules: services.modules,
    logger: console,
    console: console
  };

  // ---- `__ModuleLoader__` ----
  var entries = [];
  window.__ModuleLoader__ = {
    load: function (entry) {
      if (entry && typeof entry.factory === 'function') entries.push(entry);
      else log('__ModuleLoader__.load 收到非法 entry');
    },
    require: requireModule
  };

  function boot() {
    if (entries.length === 0) {
      showStatus('插件没有注册 __ModuleLoader__ entry（client bundle 不兼容）');
      return;
    }
    var entry = entries.filter(function (item) { return item.id === pluginId; })[0] || entries[0];
    var exported;
    try {
      exported = entry.factory(requireModule);
    } catch (e) {
      showStatus('插件模块执行失败：' + (e && e.message || e));
      return;
    }
    var apply = exported && (exported.apply || (exported.default && exported.default.apply) || (typeof exported.default === 'function' ? exported.default : null));
    if (typeof apply !== 'function') {
      showStatus('插件没有导出 apply(ctx)');
      return;
    }
    try {
      var result = apply.call(exported, ctx);
      if (result && typeof result.then === 'function') result.catch(function (e) {
        showStatus('apply 异步失败：' + (e && e.message || e));
      });
    } catch (e) {
      showStatus('apply 失败：' + (e && e.message || e));
      return;
    }
    log('plugin applied: ' + pluginId + ' name=' + pluginName + ' slots=' + slotRegistrations.length);
    announceAllAllowedSlots();
    try { native.ready(); } catch (e) {}
    scheduleLayoutReport();
    setTimeout(scheduleLayoutReport, 300);
    setTimeout(scheduleLayoutReport, 1200);
  }

  // ---- 仅在 floating 悬浮宠模式下合成鼠标事件；inapp/page/sheet 保留原生触控滚动与长按选词 ----
  if (containerKind === 'floating') {
    var touch = null;
    var POINTER_OF = { mousedown: 'pointerdown', mousemove: 'pointermove', mouseup: 'pointerup' };
    function dispatchPointer(type, source) {
      var pointerType = POINTER_OF[type];
      if (!pointerType || typeof window.PointerEvent !== 'function') return;
      var target = document.elementFromPoint(source.clientX, source.clientY) || document.body;
      target.dispatchEvent(new PointerEvent(pointerType, {
        bubbles: true, cancelable: true, composed: true, view: window,
        clientX: source.clientX, clientY: source.clientY,
        screenX: source.screenX, screenY: source.screenY,
        pointerId: 1, pointerType: 'touch', isPrimary: true,
        button: 0, buttons: type === 'mouseup' ? 0 : 1
      }));
    }
    function dispatchMouse(type, source) {
      dispatchPointer(type, source);
      var target = document.elementFromPoint(source.clientX, source.clientY) || document.body;
      target.dispatchEvent(new MouseEvent(type, {
        bubbles: true, cancelable: true, view: window,
        clientX: source.clientX, clientY: source.clientY,
        screenX: source.screenX, screenY: source.screenY,
        button: 0, buttons: type === 'mouseup' || type === 'click' ? 0 : 1
      }));
      return target;
    }
    function nearestScrollable(node) {
      while (node && node !== document.body && node !== document.documentElement) {
        if (node.scrollHeight - node.clientHeight > 4) {
          var style = getComputedStyle(node);
          if (style.overflowY === 'auto' || style.overflowY === 'scroll') return node;
        }
        node = node.parentElement;
      }
      return null;
    }
    document.addEventListener('touchstart', function (e) {
      if (e.touches.length !== 1) { touch = null; return; }
      var t = e.touches[0];
      var target = document.elementFromPoint(t.clientX, t.clientY) || document.body;
      if (target && (target.tagName === 'INPUT' || target.tagName === 'TEXTAREA' || target.tagName === 'SELECT')) return;
      touch = { x: t.clientX, y: t.clientY, lastY: t.clientY, target: target, scroll: nearestScrollable(target), startedAt: Date.now(), moved: false };
      dispatchMouse('mousedown', t);
      e.preventDefault();
    }, { passive: false });
    document.addEventListener('touchmove', function (e) {
      if (!touch || e.touches.length !== 1) return;
      var t = e.touches[0];
      if (Math.hypot(t.clientX - touch.x, t.clientY - touch.y) > 6) touch.moved = true;
      if (touch.scroll) {
        var dy = t.clientY - touch.lastY;
        if (dy) { touch.scroll.scrollTop -= dy; touch.lastY = t.clientY; }
        e.preventDefault();
        return;
      }
      dispatchMouse('mousemove', t);
      e.preventDefault();
    }, { passive: false });
    document.addEventListener('touchend', function (e) {
      if (!touch) return;
      var t = e.changedTouches[0];
      var scrolling = !!touch.scroll && touch.moved;
      if (!scrolling) dispatchMouse('mouseup', t);
      var quick = Date.now() - touch.startedAt < 300;
      if (quick && !touch.moved) {
        dispatchMouse('click', t);
        var now = Date.now();
        if (window.__lastTapAt && now - window.__lastTapAt < 320 &&
            Math.hypot(t.clientX - window.__lastTapX, t.clientY - window.__lastTapY) < 32) {
          dispatchMouse('dblclick', t);
          window.__lastTapAt = 0;
        } else {
          window.__lastTapAt = now;
          window.__lastTapX = t.clientX;
          window.__lastTapY = t.clientY;
        }
      }
      touch = null;
      e.preventDefault();
    }, { passive: false });
    document.addEventListener('contextmenu', function (e) { e.preventDefault(); });
  }

  // ---- 载入适配层 + 兼容样式 + 插件 client bundle ----
  var safePluginId = pluginId.replace(/[^A-Za-z0-9_-]/g, '_');
  (function () {
    var link = document.createElement('link');
    link.rel = 'stylesheet';
    link.href = ORIGIN + '/host/compat/' + safePluginId + '.css';
    document.head.appendChild(link);
  })();

  function loadScript(src) {
    return new Promise(function (resolve) {
      var el = document.createElement('script');
      el.src = src;
      el.async = true;
      el.onload = function () { resolve(true); };
      el.onerror = function () { resolve(false); };
      document.body.appendChild(el);
    });
  }

  loadScript(ORIGIN + '/host/adapters/' + safePluginId + '.js')
    .then(function (loaded) {
      if (loaded) log('host adapter loaded: ' + safePluginId);
      return loadScript(PLUGIN_BASE + '/' + entryPath.split('/').map(encodeURIComponent).join('/'));
    })
    .then(function (loaded) {
      if (!loaded) { showStatus('载入插件入口失败：' + entryPath); return; }
      try { boot(); } catch (e) { showStatus('启动失败：' + (e && e.message || e)); }
    });

  if (document.readyState === 'complete') announceAllAllowedSlots();
  else window.addEventListener('load', announceAllAllowedSlots);

  try {
    new MutationObserver(scheduleLayoutReport).observe(document.body, {
      childList: true, subtree: true, attributes: true, attributeFilter: ['style', 'class']
    });
  } catch (e) {}
  document.addEventListener('transitionend', scheduleLayoutReport, true);
  window.addEventListener('resize', scheduleLayoutReport);
  if (containerKind === 'floating') setInterval(reportTouchRegion, 500);

  log('client host ready plugin=' + pluginId + ' entry=' + entryPath + ' container=' + containerKind + ' slots=' + slotsParam);
})();
