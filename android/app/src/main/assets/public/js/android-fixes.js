/* ═══════════════════════════════════════════════════════════════
   תיקוני אנדרואיד ל"וורד לאנדרואיד"
   נטען אחרי app.js ודורס פונקציות שאינן עובדות בתוך WebView:
     1. גופני המכשיר  — נטענים דרך הפלאגין WordNative (במקום ניחוש)
     2. הדפסה         — דרך שירות ההדפסה של אנדרואיד (window.print לא נתמך)
     3. מקלדת בלרוחב  — התאמת גובה התצוגה + שמירת הסמן בשדה הראייה
     4. חלונית ניווט  — נסגרת כברירת מחדל במסך צר (מגירה)
   ═══════════════════════════════════════════════════════════════ */
(function () {
  'use strict';

  function nativePlugin() {
    return (window.Capacitor && window.Capacitor.Plugins && window.Capacitor.Plugins.WordNative) || null;
  }
  var isNative = !!(window.Capacitor &&
    typeof window.Capacitor.isNativePlatform === 'function' &&
    window.Capacitor.isNativePlatform());

  function toast(msg) {
    if (typeof window.notify === 'function') { try { window.notify(msg); return; } catch (e) {} }
    console.log(msg);
  }

  /* ════════ 1. גופני המכשיר ════════ */

  var _deviceFonts = [];      // [{family, files:{regular,bold,italic,boldItalic}}]
  var _registered = {};       // family -> true (כבר הוזרק @font-face)
  var _styleEl = null;

  function fontUrl(path) {
    try {
      if (window.Capacitor && typeof window.Capacitor.convertFileSrc === 'function') {
        return window.Capacitor.convertFileSrc(path);
      }
    } catch (e) {}
    return 'file://' + path;
  }

  /** מזריק @font-face עבור משפחת גופנים אחת (פעם אחת בלבד) */
  function registerFamily(family) {
    if (!family || _registered[family]) return;
    var entry = null;
    for (var i = 0; i < _deviceFonts.length; i++) {
      if (_deviceFonts[i].family === family) { entry = _deviceFonts[i]; break; }
    }
    if (!entry || !entry.files) return;
    _registered[family] = true;

    if (!_styleEl) {
      _styleEl = document.createElement('style');
      _styleEl.id = 'device-fonts';
      document.head.appendChild(_styleEl);
    }
    var css = '';
    var variants = [
      ['regular', '400', 'normal'],
      ['bold', '700', 'normal'],
      ['italic', '400', 'italic'],
      ['boldItalic', '700', 'italic']
    ];
    for (var v = 0; v < variants.length; v++) {
      var key = variants[v][0];
      var path = entry.files[key];
      if (!path) continue;
      var fmt = /\.otf$/i.test(path) ? 'opentype' : 'truetype';
      css += "@font-face{font-family:'" + family.replace(/'/g, '') + "';" +
             "src:url('" + fontUrl(path) + "') format('" + fmt + "');" +
             "font-weight:" + variants[v][1] + ";font-style:" + variants[v][2] + ";font-display:swap;}\n";
    }
    _styleEl.appendChild(document.createTextNode(css));
  }
  window.registerDeviceFont = registerFamily;

  /** טוען את רשימת הגופנים מהמכשיר ובונה את בורר הגופנים */
  async function loadDeviceFonts() {
    var plug = nativePlugin();
    if (!plug || typeof plug.listFonts !== 'function') return false;

    var res;
    try { res = await plug.listFonts(); } catch (e) { return false; }
    var fonts = (res && res.fonts) || [];
    if (!fonts.length) return false;

    _deviceFonts = fonts;

    // גופנים שמגיעים עם האפליקציה עצמה — תמיד זמינים
    var bundled = ['Times New Roman', 'Segoe UI', 'Arial', 'David', 'Courier New', 'Georgia'];

    var names = [];
    for (var i = 0; i < fonts.length; i++) {
      if (fonts[i].family && names.indexOf(fonts[i].family) < 0) names.push(fonts[i].family);
    }
    for (var b = 0; b < bundled.length; b++) {
      if (names.indexOf(bundled[b]) < 0) names.push(bundled[b]);
    }
    names.sort(function (a, c) { return a.localeCompare(c, 'he'); });

    // מזריקים את כל ה-@font-face מראש (הקבצים נטענים עצלנית ע"י הדפדפן בעת שימוש)
    for (var n = 0; n < _deviceFonts.length; n++) registerFamily(_deviceFonts[n].family);

    var catalog = names.map(function (f) {
      return { label: f, value: "'" + f + "',sans-serif" };
    });
    try {
      if (typeof window.setFontCatalog === 'function') window.setFontCatalog(catalog);
      else if (typeof window._renderFontDD === 'function') window._renderFontDD(catalog);
    } catch (e) {}

    var fdFn = document.getElementById('fd-fn');
    if (fdFn) {
      fdFn.innerHTML = catalog.map(function (f) {
        return '<option value="' + f.value + '">' + f.label + '</option>';
      }).join('');
    }
    return true;
  }

  /* ════════ 2. הדפסה ════════ */

  /** בונה מסמך HTML עצמאי להדפסה מתוך עמודי העורך */
  function buildPrintHtml() {
    var pages = document.querySelectorAll('#dp .page');
    var body = '';
    for (var i = 0; i < pages.length; i++) {
      var clone = pages[i].cloneNode(true);
      // מסירים אלמנטים שאינם חלק מהתוכן
      var junk = clone.querySelectorAll('.pg-num,#watermark,.sticky');
      for (var j = 0; j < junk.length; j++) junk[j].remove();
      var marks = clone.querySelectorAll('mark.spell-err,mark.fhl');
      for (var m = 0; m < marks.length; m++) {
        var mk = marks[m];
        while (mk.firstChild) mk.parentNode.insertBefore(mk.firstChild, mk);
        mk.remove();
      }
      body += '<div class="prt-page">' + clone.innerHTML + '</div>';
    }

    var docFont = getComputedStyle(document.documentElement).getPropertyValue('--font-doc') || 'serif';
    var fontFaces = _styleEl ? _styleEl.textContent : '';
    var title = (document.getElementById('doc-title') || {}).value || 'מסמך';

    return '<!DOCTYPE html><html lang="he" dir="rtl"><head><meta charset="UTF-8">' +
      '<title>' + title.replace(/[<>&]/g, '') + '</title><style>' +
      fontFaces +
      '@page{size:A4;margin:15mm;}' +
      'body{margin:0;font-family:' + docFont + ';font-size:12pt;line-height:1.5;direction:rtl;text-align:right;color:#000;}' +
      '.prt-page{page-break-after:always;}' +
      '.prt-page:last-child{page-break-after:auto;}' +
      'p{margin:0;min-height:1.4em;}' +
      'h1{font-size:26pt;font-weight:700;margin:.4em 0 .3em;border-bottom:2px solid #000;padding-bottom:.15em;}' +
      'h2{font-size:20pt;font-weight:700;margin:.35em 0 .25em;}' +
      'h3{font-size:16pt;font-weight:700;margin:.3em 0 .2em;}' +
      'h4,h5,h6{font-weight:700;margin:.3em 0 .2em;}' +
      'table{border-collapse:collapse;width:100%;margin:8px 0;}' +
      'td,th{border:1px solid #888;padding:5px 8px;vertical-align:top;}' +
      'blockquote{border-right:3px solid #999;margin:8px 0;padding:4px 14px;font-style:italic;}' +
      'img{max-width:100%;height:auto;}' +
      '</style></head><body>' + body + '</body></html>';
  }

  async function androidPrint() {
    var plug = nativePlugin();
    var title = (document.getElementById('doc-title') || {}).value || 'מסמך';
    if (!plug || typeof plug.printHtml !== 'function') {
      try { window.print(); } catch (e) { toast('הדפסה אינה נתמכת במכשיר זה'); }
      return;
    }
    try {
      toast('פותח את חלון ההדפסה...');
      await plug.printHtml({ title: title, html: buildPrintHtml() });
    } catch (e) {
      toast('שגיאה בהדפסה: ' + (e && e.message ? e.message : e));
    }
  }

  /* ════════ 3. מקלדת + תצוגה ════════ */

  var _fullHeight = 0;   // גובה החלון כשהמקלדת סגורה

  function setupViewport() {
    var vv = window.visualViewport;
    if (!vv) return;
    var apply = function () {
      var h = vv.height;
      // מתאימים את גובה ה-body לגובה החלון הנראה, כך שהמקלדת לא מכסה את העורך
      document.body.style.height = h + 'px';
      document.documentElement.style.height = h + 'px';

      if (h > _fullHeight) _fullHeight = h;
      var kbdOpen = (_fullHeight - h) > 120;
      // בלרוחב נשאר גובה זעום — מכווצים את הסרגלים כדי לפנות מקום לכתיבה
      var tight = kbdOpen && h < 470;
      document.body.classList.toggle('kbd-open', tight);
      if (!tight) document.body.classList.remove('kbd-bars');
    };
    vv.addEventListener('resize', apply);
    vv.addEventListener('scroll', apply);
    window.addEventListener('orientationchange', function () {
      _fullHeight = 0;               // מדידה מחדש אחרי הסיבוב
      setTimeout(apply, 350);
    });
    apply();
  }

  /** מגלגל את הסמן לאזור הנראה אחרי פתיחת המקלדת */
  function keepCaretVisible() {
    var scroll = function () {
      try {
        var sel = window.getSelection();
        if (!sel || !sel.rangeCount) return;
        var r = sel.getRangeAt(0).getBoundingClientRect();
        if (!r || (!r.top && !r.bottom)) return;
        var vh = (window.visualViewport && window.visualViewport.height) || window.innerHeight;
        var dw = document.getElementById('dw');
        if (!dw) return;
        var box = dw.getBoundingClientRect();
        var top = Math.max(box.top, 0) + 8;      // הגבול העליון של אזור העריכה
        var bottom = Math.min(box.bottom, vh) - 12;
        if (r.bottom > bottom) dw.scrollTop += (r.bottom - bottom);
        else if (r.top < top) dw.scrollTop -= (top - r.top);
      } catch (e) {}
    };
    document.addEventListener('input', function () { setTimeout(scroll, 0); }, true);
    document.addEventListener('keyup', function () { setTimeout(scroll, 0); }, true);
    if (window.visualViewport) {
      window.visualViewport.addEventListener('resize', function () { setTimeout(scroll, 250); });
    }
  }

  /* ════════ 4. אתחול ════════ */

  function initNavDrawer() {
    if (window.innerWidth <= 700) {
      var p = document.getElementById('nav-pane');
      if (p) p.classList.add('hide');
      var btn = document.getElementById('nav-btn');
      if (btn) btn.textContent = 'חלונית ניווט';
    }
  }

  /** במסך טלפון ברירת המחדל היא שוליים מותאמים למסך — אחרת הטקסט
      מצטמצם לרצועה צרה במרכז העמוד */
  async function initMargins() {
    if (typeof window.setMargins !== 'function') return;
    var saved = null;
    try { if (typeof window.stGet === 'function') saved = await window.stGet('wmargins'); } catch (e) {}
    if (saved) { window.setMargins(saved); return; }
    if (window.innerWidth <= 900) window.setMargins('screen');
    else window.setMargins('normal');
  }

  function boot() {
    initNavDrawer();
    setupViewport();
    keepCaretVisible();
    setTimeout(initMargins, 300);   // אחרי ש-loadAll יצר את העמודים

    if (!isNative) return;

    // דריסת ההדפסה
    window.printDoc = androidPrint;

    // דריסת טעינת הגופנים — הרשימה האמיתית מהמכשיר
    var origLoad = window.loadSystemFonts;
    window.loadSystemFonts = async function () {
      var ok = false;
      try { ok = await loadDeviceFonts(); } catch (e) { ok = false; }
      if (!ok && typeof origLoad === 'function') { try { await origLoad(); } catch (e) {} }
    };
    // app.js כבר קרא ל-loadSystemFonts באתחול — מריצים שוב את הגרסה המקורית
    window.loadSystemFonts();
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', boot);
  } else {
    boot();
  }
})();
