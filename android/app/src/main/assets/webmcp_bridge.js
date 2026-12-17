/*
 * AI Navigator for Android - WebMCP page bridge.
 *
 * Runs inside the page's own JavaScript world (Android WebView has no
 * isolated worlds). Written in ES5 on purpose: it must parse on the old
 * Chromium builds found in un-updated Android 5 system WebViews.
 *
 * Responsibilities
 *   1. navigator.modelContext compatibility layer (polyfill, or a thin
 *      recording wrapper when a native implementation is present).
 *   2. Discovery of every action source the Actions pane understands.
 *   3. Execution helpers whose results are *polled* by native code via
 *      evaluateJavascript. No addJavascriptInterface object is exposed.
 */
(function () {
  'use strict';

  var KEY = '__aiNavWebMCP';
  // Legacy WebViews inject this script repeatedly, and can keep one window
  // object across the first navigation. An existing bridge re-checks which
  // document it is serving instead of being installed twice.
  if (window[KEY]) {
    try { window[KEY].ensure(); } catch (eEnsure) { /* older bridge build */ }
    return;
  }

  var isTop = true;
  try { isTop = (window.top === window); } catch (e0) { isTop = false; }
  if (!isTop) { return; }

  var MAX_RESULT_CHARS = 200000;
  var MAX_ACTIONS_PER_SOURCE = 200;

  var tools = {};      // name -> {def: {...}, execute: fn, origin: 'polyfill' | 'native'}
  var toolOrder = [];
  var calls = {};      // callId -> {done, ok, result | error}
  var rev = 0;
  var nav = window.navigator;
  var testingCache = null;

  function isSecure() {
    if (typeof window.isSecureContext === 'boolean') { return window.isSecureContext; }
    var p = window.location.protocol;
    var h = window.location.hostname;
    return p === 'https:' || h === 'localhost' || h === '127.0.0.1';
  }

  function makeError(name, message) {
    var err;
    try {
      err = new DOMException(message, name);
    } catch (e) {
      err = new Error(message);
      try { err.name = name; } catch (e2) { /* read-only */ }
    }
    return err;
  }

  function str(v) { return (v === null || v === undefined) ? '' : String(v); }

  function trim(s) { return str(s).replace(/^\s+|\s+$/g, ''); }

  function cloneJson(v) {
    try { return JSON.parse(JSON.stringify(v)); } catch (e) { return null; }
  }

  // ---------------------------------------------------------------------
  // Imperative tools: navigator.modelContext
  // ---------------------------------------------------------------------

  function addTool(tool, origin) {
    if (!tool || typeof tool !== 'object') {
      throw new TypeError('registerTool: tool must be an object');
    }
    var name = tool.name;
    if (typeof name !== 'string' || !name) {
      throw new TypeError('registerTool: tool.name must be a non-empty string');
    }
    if (typeof tool.description !== 'string' || !tool.description) {
      throw new TypeError('registerTool: tool.description must be a non-empty string');
    }
    if (typeof tool.execute !== 'function') {
      throw new TypeError('registerTool: tool.execute must be a function');
    }
    if (Object.prototype.hasOwnProperty.call(tools, name)) {
      throw makeError('InvalidStateError', 'A tool named "' + name + '" is already registered');
    }
    var readOnly = false;
    try { readOnly = !!(tool.annotations && tool.annotations.readOnlyHint); } catch (e) { /* ignore */ }
    tools[name] = {
      def: {
        name: name,
        description: tool.description,
        inputSchema: cloneJson(tool.inputSchema) || { type: 'object', properties: {} },
        readOnly: readOnly
      },
      execute: tool.execute,
      owner: tool,
      origin: origin
    };
    toolOrder.push(name);
    rev++;
  }

  function removeTool(name) {
    if (!Object.prototype.hasOwnProperty.call(tools, name)) { return false; }
    delete tools[name];
    var next = [];
    for (var i = 0; i < toolOrder.length; i++) {
      if (toolOrder[i] !== name) { next.push(toolOrder[i]); }
    }
    toolOrder = next;
    rev++;
    return true;
  }

  function clearTools() {
    tools = {};
    toolOrder = [];
    rev++;
  }

  function watchSignal(name, options) {
    var signal = options && options.signal;
    if (signal && typeof signal.addEventListener === 'function') {
      if (signal.aborted) { removeTool(name); return; }
      signal.addEventListener('abort', function () { removeTool(name); });
    }
  }

  var mode = 'unavailable';
  var nativeCtx = null;
  try { if (nav && nav.modelContext) { nativeCtx = nav.modelContext; } } catch (e1) { nativeCtx = null; }

  function wrapNative(ctx) {
    // A native implementation exists. Keep it authoritative and only record
    // what the page registers so the pane can list and call the same tools.
    function wrap(method, before) {
      var orig = ctx[method];
      if (typeof orig !== 'function') { return; }
      try {
        ctx[method] = function () {
          var result = orig.apply(ctx, arguments);
          try { before.apply(null, arguments); } catch (e) { /* recording only */ }
          return result;
        };
      } catch (e2) { /* non-writable: discovery falls back to the testing API */ }
    }
    wrap('registerTool', function (tool, options) { addTool(tool, 'native'); watchSignal(tool.name, options); });
    wrap('unregisterTool', function (name) { removeTool(name); });
    wrap('clearContext', function () { clearTools(); });
    wrap('provideContext', function (options) {
      clearTools();
      var list = (options && options.tools) || [];
      for (var i = 0; i < list.length; i++) { addTool(list[i], 'native'); }
    });
  }

  function installPolyfill() {
    var ctx = {
      registerTool: function (tool, options) {
        addTool(tool, 'polyfill');
        watchSignal(tool.name, options);
      },
      unregisterTool: function (name) {
        if (!removeTool(str(name))) {
          throw makeError('InvalidStateError', 'No tool named "' + name + '" is registered');
        }
      },
      provideContext: function (options) {
        var list = (options && options.tools) || [];
        var saved = tools, savedOrder = toolOrder;
        tools = {}; toolOrder = [];
        try {
          for (var i = 0; i < list.length; i++) { addTool(list[i], 'polyfill'); }
        } catch (e) {
          tools = saved; toolOrder = savedOrder;
          throw e;
        }
        rev++;
      },
      clearContext: function () { clearTools(); }
    };
    // Let pages tell this compatibility layer apart from a real browser agent.
    ctx.isAINavigatorPolyfill = true;
    try {
      Object.defineProperty(nav, 'modelContext', { value: ctx, configurable: true, enumerable: true, writable: false });
      return nav.modelContext === ctx ? ctx : null;
    } catch (e) {
      return null;
    }
  }

  // ---------------------------------------------------------------------
  // Highlight memory (for Ask)
  // ---------------------------------------------------------------------
  // The WebView clears a text selection as soon as focus leaves the page,
  // which is what happens when the user taps into the Ask box. So the last
  // highlight is remembered here. It is forgotten when the user clears it
  // themself (a touch on the page), when it has been handed to Ask once, and
  // when the document goes away. Selections inside form fields are not read.
  var MAX_HIGHLIGHT = 4200;
  var TOUCH_WINDOW_MS = 700;
  // Android serves archives from its reserved asset host, iOS from the app's own scheme.
  var ARCHIVE_URL = /^(https:\/\/appassets\.androidplatform\.net|ainav:\/\/app)\/archive\/[1-9][0-9]*$/;
  var LINK_STYLE = 'color:#00c853 !important;font-weight:bold !important;text-decoration:underline !important;';
  var highlight = '';       // last non-empty selection
  var highlightRange = null; // where it is in the document
  var askedRange = null;     // the highlight handed to Ask, waiting to be linked to the answer
  var highlightLive = false;
  var lastTouch = 0;

  function now() { return new Date().getTime(); }

  function currentSelection() {
    try {
      var active = document.activeElement;
      var tag = active && active.tagName;
      if (tag === 'INPUT' || tag === 'TEXTAREA' || typeof window.getSelection !== 'function') { return ''; }
      var text = str(window.getSelection());
      return trim(text) ? text.slice(0, MAX_HIGHLIGHT) : '';
    } catch (e) {
      return '';
    }
  }

  function onSelectionChange() {
    var text = currentSelection();
    if (text) { highlight = text; highlightRange = currentRange(); highlightLive = true; return; }
    if (!highlightLive) { return; }
    highlightLive = false;
    // Cleared right after a touch on the page: the user deselected it.
    // Otherwise focus left the page and the highlight is still what they mean.
    if (now() - lastTouch < TOUCH_WINDOW_MS) { highlight = ''; highlightRange = null; }
  }

  function currentRange() {
    try {
      var selection = window.getSelection();
      return selection.rangeCount > 0 ? selection.getRangeAt(0).cloneRange() : null;
    } catch (e) {
      return null;
    }
  }

  function onPageTouch() {
    lastTouch = now();
    // Touching the page after the highlight was cleared moves on from it.
    if (!highlightLive) { highlight = ''; highlightRange = null; }
  }

  function watchHighlight(doc) {
    highlight = ''; highlightRange = null; askedRange = null; highlightLive = false; lastTouch = 0;
    if (!doc || typeof doc.addEventListener !== 'function') { return; }
    try {
      doc.addEventListener('selectionchange', onSelectionChange, true);
      doc.addEventListener('touchstart', onPageTouch, true);
      doc.addEventListener('mousedown', onPageTouch, true);
    } catch (e) { /* highlight memory is optional */ }
  }

  /** The text highlighted now, or the remembered highlight. `consume` forgets the remembered one. */
  function readHighlight(consume) {
    var live = currentSelection();
    var text = live || highlight;
    if (consume) {
      askedRange = text ? (live ? currentRange() : highlightRange) : null;
      highlight = ''; highlightRange = null;
    }
    return JSON.stringify({ url: str(window.location && window.location.href), text: text });
  }

  /**
   * Turns the highlight last handed to Ask into a bright green link to the
   * archived answer. Only archive URLs of this app are accepted. Each run of
   * highlighted text becomes its own link, so a highlight that crosses
   * element boundaries does not disturb the page's structure.
   */
  function linkHighlight(href) {
    var range = askedRange;
    askedRange = null;
    var linked = 0;
    try {
      if (!range || !ARCHIVE_URL.test(str(href))) { return JSON.stringify({ ok: false, linked: 0 }); }
      var startNode = range.startContainer, startOffset = range.startOffset;
      var endNode = range.endContainer, endOffset = range.endOffset;
      var root = range.commonAncestorContainer;
      var nodes = [];
      if (root.nodeType === 3) {
        nodes.push(root);
      } else {
        var walker = document.createTreeWalker(root, 4, null, false);   // text nodes
        var node;
        while ((node = walker.nextNode())) {
          if (range.intersectsNode(node)) { nodes.push(node); }
        }
      }
      for (var i = 0; i < nodes.length; i++) {
        var text = nodes[i];
        var parentTag = text.parentNode && text.parentNode.tagName;
        if (!text.parentNode || /^(SCRIPT|STYLE|TEXTAREA|OPTION|TITLE|NOSCRIPT)$/.test(str(parentTag))) { continue; }
        var from = (text === startNode) ? startOffset : 0;
        var to = (text === endNode) ? endOffset : text.nodeValue.length;
        if (to <= from || !trim(text.nodeValue.substring(from, to))) { continue; }
        if (to < text.nodeValue.length) { text.splitText(to); }
        if (from > 0) { text = text.splitText(from); }
        var link = document.createElement('a');
        link.setAttribute('href', href);
        link.setAttribute('data-ainav-answer', '1');
        link.style.cssText = LINK_STYLE;
        text.parentNode.insertBefore(link, text);
        link.appendChild(text);
        linked++;
      }
    } catch (e) { /* report what was linked so far */ }
    return JSON.stringify({ ok: linked > 0, linked: linked });
  }

  var boundDocument = null;
  var polyfillCtx = null;

  function ensure() {
    if (boundDocument === document) { return; }
    var firstRun = (boundDocument === null);
    boundDocument = document;
    watchHighlight(document);
    if (!firstRun) {
      // Same window, new document: nothing registered by the old one survives.
      tools = {}; toolOrder = []; calls = {}; testingCache = null; rev++;
    }
    if (nativeCtx) {
      mode = 'native';
      if (firstRun) { wrapNative(nativeCtx); }
      return;
    }
    if (!isSecure()) {
      // The WebMCP draft exposes modelContext to secure contexts only. Do not
      // widen the platform: http:// pages get no imperative API.
      if (polyfillCtx) {
        try { if (nav.modelContext === polyfillCtx) { delete nav.modelContext; } } catch (e) { /* ignore */ }
        polyfillCtx = null;
      }
      mode = 'insecure-context';
      return;
    }
    if (!polyfillCtx) { polyfillCtx = installPolyfill(); }
    mode = polyfillCtx ? 'polyfill' : 'polyfill-failed';
  }

  // ---------------------------------------------------------------------
  // Discovery
  // ---------------------------------------------------------------------

  function slug(value) {
    var s = trim(value).toLowerCase().replace(/[^a-z0-9]+/g, '_').replace(/^_+|_+$/g, '');
    return s || 'action';
  }

  function absUrl(url) {
    if (!url) { return ''; }
    try {
      var a = document.createElement('a');
      a.href = url;
      return a.href;
    } catch (e) { return str(url); }
  }

  function cssString(value) {
    return '"' + str(value).replace(/\\/g, '\\\\').replace(/"/g, '\\"').replace(/\n/g, '\\a ') + '"';
  }

  function listImperative(out) {
    for (var i = 0; i < toolOrder.length; i++) {
      var t = tools[toolOrder[i]];
      if (!t) { continue; }
      out.actions.push({
        name: t.def.name,
        description: t.def.description,
        source: t.origin === 'native' ? 'imperative_native' : 'imperative_polyfill',
        method: 'tool',
        inputSchema: t.def.inputSchema,
        readOnly: t.def.readOnly
      });
    }
  }

  function listTestingApi(out) {
    var testing = null;
    try { testing = nav.modelContextTesting || null; } catch (e) { testing = null; }
    out.testingApi = !!testing;
    if (!testing || typeof testing.listTools !== 'function') { return; }
    var list = null;
    try { list = testing.listTools(); } catch (e2) { out.warnings.push('modelContextTesting.listTools failed: ' + e2); return; }
    if (list && typeof list.then === 'function') {
      list.then(function (resolved) { testingCache = resolved; rev++; }, function () { /* ignore */ });
      list = testingCache;
    }
    if (!list || !list.length) { return; }
    for (var i = 0; i < list.length && i < MAX_ACTIONS_PER_SOURCE; i++) {
      var item = list[i];
      if (!item || !item.name || Object.prototype.hasOwnProperty.call(tools, item.name)) { continue; }
      var schema = item.inputSchema;
      if (typeof schema === 'string') {
        try { schema = JSON.parse(schema); } catch (e3) { schema = null; }
      }
      out.actions.push({
        name: str(item.name),
        description: str(item.description),
        source: 'native_testing',
        method: 'tool',
        inputSchema: schema || { type: 'object', properties: {} },
        readOnly: false
      });
    }
  }

  function toolForms() {
    var found = [];
    var forms = document.querySelectorAll('form[toolname]');
    for (var i = 0; i < forms.length; i++) { found.push(forms[i]); }
    return found;
  }

  function controlDescription(el) {
    var d = el.getAttribute('toolparamdescription') || el.getAttribute('toolparamtitle') ||
        el.getAttribute('aria-label') || el.getAttribute('title') || el.getAttribute('placeholder') || '';
    if (!d && el.id) {
      try {
        var label = document.querySelector('label[for=' + cssString(el.id) + ']');
        if (label) { d = trim(label.textContent); }
      } catch (e) { /* invalid id for a selector */ }
    }
    return str(d).slice(0, 300);
  }

  function formSchema(form) {
    var props = {};
    var required = [];
    var skipped = [];
    var els = form.elements;
    for (var i = 0; i < els.length; i++) {
      var el = els[i];
      var name = el.name;
      if (!name || el.disabled) { continue; }
      var tag = (el.tagName || '').toLowerCase();
      var type = (el.getAttribute('type') || '').toLowerCase();
      if (tag === 'button' || tag === 'fieldset' || tag === 'object' || tag === 'output') { continue; }
      if (type === 'submit' || type === 'button' || type === 'reset' || type === 'image' || type === 'hidden') { continue; }
      if (type === 'password' || type === 'file') { skipped.push(name); continue; }

      var spec = props[name];
      if (tag === 'select') {
        spec = { type: 'string', 'enum': [], enumLabels: [] };
        for (var o = 0; o < el.options.length; o++) {
          spec['enum'].push(el.options[o].value);
          spec.enumLabels.push(trim(el.options[o].text));
        }
        if (el.value) { spec['default'] = el.value; }
      } else if (type === 'radio') {
        if (!spec) { spec = { type: 'string', 'enum': [] }; }
        spec['enum'].push(el.value);
        if (el.checked) { spec['default'] = el.value; }
      } else if (type === 'checkbox') {
        spec = { type: 'boolean', 'default': !!el.checked };
      } else if (type === 'number' || type === 'range') {
        spec = { type: 'number' };
        if (el.value !== '') { spec['default'] = el.value; }
      } else {
        spec = { type: 'string' };
        if (type) { spec.format = type; }
        if (el.value) { spec['default'] = el.value; }
      }
      var desc = controlDescription(el);
      if (desc && !spec.description) { spec.description = desc; }
      props[name] = spec;
      if (el.required) {
        var seen = false;
        for (var r = 0; r < required.length; r++) { if (required[r] === name) { seen = true; } }
        if (!seen) { required.push(name); }
      }
    }
    return { schema: { type: 'object', properties: props, required: required }, skipped: skipped };
  }

  function listDeclarative(out) {
    var forms = toolForms();
    for (var i = 0; i < forms.length && i < MAX_ACTIONS_PER_SOURCE; i++) {
      var form = forms[i];
      var name = trim(form.getAttribute('toolname'));
      if (!name) { continue; }
      var built = formSchema(form);
      var action = {
        name: name,
        description: str(form.getAttribute('tooldescription')),
        source: 'declarative_form',
        method: 'form',
        formIndex: i,
        autosubmit: form.hasAttribute('toolautosubmit'),
        url: absUrl(form.getAttribute('action') || window.location.href),
        inputSchema: built.schema
      };
      if (built.skipped.length) { action.skippedFields = built.skipped; }
      out.actions.push(action);
    }
  }

  function listPageManifest(out) {
    var scripts = document.querySelectorAll('script[type="application/webmcp+json"]');
    for (var i = 0; i < scripts.length; i++) {
      var raw = trim(scripts[i].textContent || scripts[i].text);
      if (!raw) { continue; }
      var payload;
      try { payload = JSON.parse(raw); } catch (e) {
        out.warnings.push('application/webmcp+json block ' + (i + 1) + ' is not valid JSON');
        continue;
      }
      var list = (payload && payload.actions) || (payload instanceof Array ? payload : []);
      if (!(list instanceof Array)) { continue; }
      for (var j = 0; j < list.length && j < MAX_ACTIONS_PER_SOURCE; j++) {
        var a = list[j];
        if (!a || typeof a !== 'object') { continue; }
        var name = trim(a.name || a.action);
        var selector = trim(a.selector);
        if (!name || !selector) { continue; }
        var copy = cloneJson(a) || {};
        copy.name = name;
        if (copy.url) { copy.url = absUrl(copy.url); }
        out.actions.push({ name: name, source: 'page_manifest', raw: copy });
      }
    }
  }

  function listDom(out) {
    var seen = {};
    for (var k = 0; k < out.actions.length; k++) {
      if (out.actions[k].source === 'page_manifest') { seen[out.actions[k].name] = true; }
    }
    var els = document.querySelectorAll('a[data-mcp], button[data-mcp], input[data-mcp]');
    var count = 0;
    for (var i = 0; i < els.length && count < MAX_ACTIONS_PER_SOURCE; i++) {
      var el = els[i];
      var id = trim(el.getAttribute('data-mcp'));
      if (!id) { continue; }
      // Naming mirrors the desktop page miner so action names stay portable.
      var label = trim(el.getAttribute('value') || el.getAttribute('aria-label') || el.getAttribute('title') || id);
      var name = trim(el.getAttribute('data-mcp-action') || ('open_' + slug(label || id)));
      if (!name || seen[name]) { continue; }
      seen[name] = true;
      var url = trim(el.getAttribute('data-mcp-url') || el.getAttribute('href'));
      var visibleText = trim(el.innerText || el.textContent || el.value).slice(0, 120);
      var action = {
        name: name,
        description: trim(el.getAttribute('data-mcp-description')) || ('Open ' + label + '.'),
        source: 'page_dom',
        method: 'click',
        selector: '[data-mcp=' + cssString(id) + ']',
        risk: trim(el.getAttribute('data-mcp-risk')) || 'navigation',
        label: visibleText
      };
      if (url) { action.url = absUrl(url); }
      out.actions.push(action);
      count++;
    }
  }

  function scan() {
    ensure();
    var out = {
      bridge: 1,
      url: window.location.href,
      title: document.title,
      secureContext: isSecure(),
      modelContext: mode,
      testingApi: false,
      rev: rev,
      actions: [],
      warnings: []
    };
    var steps = [listImperative, listTestingApi, listDeclarative, listPageManifest, listDom];
    for (var i = 0; i < steps.length; i++) {
      try { steps[i](out); } catch (e) { out.warnings.push('discovery step ' + i + ' failed: ' + e); }
    }
    return JSON.stringify(out);
  }

  // ---------------------------------------------------------------------
  // Execution
  // ---------------------------------------------------------------------

  function tryNotifyNative(callId, entry) {
    try {
      var bridge = window.__aiNavBridge;
      if (bridge && typeof bridge.postResult === 'function') {
        var json = JSON.stringify(entry);
        try { bridge.postResult(callId, json); } catch (e) { /* fallback to poll */ }
      }
    } catch (e2) { /* ignore */ }
  }

  function settle(callId, ok, value) {
    var entry = { done: true, ok: !!ok };
    if (ok) {
      var text;
      try { text = JSON.stringify(value === undefined ? null : value); } catch (e) { text = JSON.stringify(String(value)); }
      if (text && text.length > MAX_RESULT_CHARS) {
        entry.truncated = true;
        entry.result = text.slice(0, MAX_RESULT_CHARS);
        entry.resultIsText = true;
      } else {
        entry.result = text === undefined ? null : JSON.parse(text);
      }
    } else {
      entry.error = str(value && value.message ? value.message : value) || 'unknown_error';
    }
    calls[callId] = entry;
    tryNotifyNative(callId, entry);
  }

  function follow(callId, value) {
    if (value && typeof value.then === 'function') {
      value.then(function (v) { settle(callId, true, v); }, function (e) { settle(callId, false, e); });
    } else {
      settle(callId, true, value);
    }
  }

  function invokeTool(callId, name, argsJson) {
    calls[callId] = { done: false };
    try {
      var args = argsJson ? JSON.parse(argsJson) : {};
      var t = tools[name];
      if (t) {
        var client = {
          requestUserInteraction: function (callback) {
            // The person operating the pane is present and tapped Run.
            return new Promise(function (resolve) { resolve(callback()); });
          }
        };
        follow(callId, t.execute.call(t.owner, args, client));
        return 'started';
      }
      var testing = null;
      try { testing = nav.modelContextTesting || null; } catch (e0) { testing = null; }
      if (testing && typeof testing.executeTool === 'function') {
        follow(callId, testing.executeTool(name, JSON.stringify(args)));
        return 'started';
      }
      settle(callId, false, 'tool_not_registered');
    } catch (e) {
      settle(callId, false, e);
    }
    return 'started';
  }

  function fire(el, type) {
    var ev;
    try {
      ev = new Event(type, { bubbles: true, cancelable: type === 'submit' });
    } catch (e) {
      ev = document.createEvent('Event');
      ev.initEvent(type, true, type === 'submit');
    }
    return ev;
  }

  function setControls(form, name, value) {
    var matched = 0;
    var els = form.elements;
    for (var i = 0; i < els.length; i++) {
      var el = els[i];
      if (el.name !== name || el.disabled) { continue; }
      var type = (el.getAttribute('type') || '').toLowerCase();
      if (type === 'password' || type === 'file' || type === 'hidden' || type === 'submit') { continue; }
      if (type === 'checkbox') {
        el.checked = (value === true || value === 'true' || value === 'on' || value === 1);
      } else if (type === 'radio') {
        el.checked = (str(el.value) === str(value));
        if (!el.checked) { continue; }
      } else {
        el.value = str(value);
        if ((el.tagName || '').toLowerCase() === 'select' && str(el.value) !== str(value)) {
          throw new Error('value_not_an_option:' + name);
        }
      }
      el.dispatchEvent(fire(el, 'input'));
      el.dispatchEvent(fire(el, 'change'));
      matched++;
    }
    return matched;
  }

  function invokeForm(callId, formIndex, toolName, argsJson, submit) {
    calls[callId] = { done: false };
    try {
      var form = toolForms()[formIndex];
      if (!form || trim(form.getAttribute('toolname')) !== toolName) {
        settle(callId, false, 'form_not_found');
        return 'started';
      }
      var args = argsJson ? JSON.parse(argsJson) : {};
      var filled = [];
      for (var key in args) {
        if (!Object.prototype.hasOwnProperty.call(args, key)) { continue; }
        if (setControls(form, key, args[key]) > 0) { filled.push(key); }
      }
      try { form.scrollIntoView(); } catch (e0) { /* optional */ }
      if (!submit) {
        settle(callId, true, { ok: true, method: 'form', filled: filled, submitted: false });
        return 'started';
      }
      if (typeof form.checkValidity === 'function' && !form.checkValidity()) {
        var invalid = [];
        for (var i = 0; i < form.elements.length; i++) {
          var el = form.elements[i];
          if (el.name && el.validity && !el.validity.valid) { invalid.push(el.name); }
        }
        settle(callId, true, { ok: false, error: 'form_invalid', invalid: invalid, filled: filled, submitted: false });
        return 'started';
      }
      var ev = fire(form, 'submit');
      var responded = null;
      try {
        ev.agentInvoked = true;
        ev.respondWith = function (promise) { responded = { value: promise }; };
      } catch (e1) { /* frozen event object */ }
      var proceed = form.dispatchEvent(ev);
      if (responded) {
        var wrapped = (responded.value && typeof responded.value.then === 'function') ? responded.value : null;
        if (wrapped) {
          wrapped.then(function (v) {
            settle(callId, true, { ok: true, method: 'form', filled: filled, submitted: true, response: v });
          }, function (e) { settle(callId, false, e); });
        } else {
          settle(callId, true, { ok: true, method: 'form', filled: filled, submitted: true, response: responded.value });
        }
        return 'started';
      }
      if (proceed) {
        settle(callId, true, { ok: true, method: 'form', filled: filled, submitted: true, navigating: true });
        form.submit();
      } else {
        settle(callId, true, { ok: true, method: 'form', filled: filled, submitted: true, handledByPage: true });
      }
    } catch (e) {
      settle(callId, false, e);
    }
    return 'started';
  }

  function runDom(payloadJson) {
    var result;
    try {
      var payload = JSON.parse(payloadJson);
      var selector = str(payload.selector);
      var el = document.querySelector(selector);
      if (!el) { return JSON.stringify({ ok: false, error: 'selector_not_found', selector: selector }); }
      try { el.scrollIntoView({ behavior: 'auto', block: 'center', inline: 'center' }); } catch (e0) { el.scrollIntoView(); }
      var rect = el.getBoundingClientRect();
      if (!(rect.width > 0 && rect.height > 0)) {
        return JSON.stringify({ ok: false, error: 'element_not_visible', selector: selector });
      }
      if (payload.method === 'click') {
        result = {
          ok: true, method: 'click', selector: selector,
          text: trim(el.innerText || el.textContent || el.value).slice(0, 200)
        };
        el.click();
      } else if (payload.method === 'setValueAndChange') {
        var value = str(payload.value);
        el.focus();
        el.value = value;
        if (str(el.value) !== value) {
          return JSON.stringify({ ok: false, error: 'value_rejected_by_element', selector: selector, value: str(el.value) });
        }
        result = { ok: true, method: 'setValueAndChange', selector: selector, value: str(el.value) };
        el.dispatchEvent(fire(el, 'input'));
        el.dispatchEvent(fire(el, 'change'));
      } else {
        result = { ok: false, error: 'unsupported_method' };
      }
    } catch (e) {
      result = { ok: false, error: str(e && e.message ? e.message : e) };
    }
    return JSON.stringify(result);
  }

  function poll(callId) {
    var entry = calls[callId];
    if (!entry) { return JSON.stringify({ done: true, ok: false, error: 'unknown_call' }); }
    // Finished entries are kept until the document goes away: the native side
    // may have to ask again if an answer was lost in transit.
    return JSON.stringify(entry);
  }

  var api = {
    version: 1,
    ensure: ensure,
    scan: scan,
    rev: function () { return rev; },
    invokeTool: invokeTool,
    invokeForm: invokeForm,
    runDom: runDom,
    poll: poll,
    highlight: readHighlight,
    linkHighlight: linkHighlight
  };
  try {
    Object.defineProperty(window, KEY, { value: api, enumerable: false, configurable: false, writable: false });
  } catch (e9) {
    window[KEY] = api;
  }
  ensure();
})();
