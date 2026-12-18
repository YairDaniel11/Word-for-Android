/* ═══════════════════════════════════════════════════════════════
   גשר מקורי לאנדרואיד (Capacitor) + stub ל-Otzaria
   מאפשר לתוסף "וורד לאוצריא" לרוץ כאפליקציה עצמאית ללא מארח אוצריא.
   ─ מגדיר window.Otzaria ריק כדי שקריאות SDK לא יזרקו שגיאות
     (הקוד המקורי נופל ל-localStorage כשהמארח לא שומר).
   ─ מיירט הורדות קבצים (a.download עם blob:/data:) שלא עובדות ב-WebView:
     פותח את חלון "שמירה אל" של אנדרואיד (בחירת תיקייה ושם),
     ואם הוא לא זמין - שומר בתיקיית Documents ופותח תפריט שיתוף.
   ─ "פתח באמצעות": קובץ שנשלח לאפליקציה מאפליקציה אחרת נפתח בעורך.
   ═══════════════════════════════════════════════════════════════ */
(function () {
  'use strict';

  /* ── stub ל-Otzaria: כל קריאה מחזירה כישלון "רך" → נפילה ל-localStorage ── */
  if (!window.Otzaria) {
    window.Otzaria = {
      call: function () { return Promise.resolve({ success: false }); },
      on: function () {}
    };
  }

  /* ── זוכרים כל blob שהפך לכתובת, כדי שהגשר יקרא אותו בלי fetch ── */
  var blobs = {};
  try {
    var origCreate = URL.createObjectURL;
    URL.createObjectURL = function (obj) {
      var url = origCreate.apply(URL, arguments);
      try { if (obj instanceof Blob) blobs[url] = obj; } catch (e) {}
      return url;
    };
    var origRevoke = URL.revokeObjectURL;
    URL.revokeObjectURL = function (url) {
      delete blobs[url];
      return origRevoke.apply(URL, arguments);
    };
  } catch (e) {}

  /* ── רק בפלטפורמה מקורית (אנדרואיד/iOS). בדפדפן משאירים התנהגות רגילה ── */
  var isNative = !!(window.Capacitor &&
    typeof Capacitor.isNativePlatform === 'function' &&
    Capacitor.isNativePlatform());
  if (!isNative) return;

  // docs/docIdx are top-level "let" in app.js: reachable by name, but not as window.docs
  function getDocs() { return (typeof docs !== 'undefined') ? docs : null; }
  function curIdx() { return (typeof docIdx !== 'undefined') ? docIdx : 0; }

  function plugin(name) {
    return (window.Capacitor && Capacitor.Plugins && Capacitor.Plugins[name]) || null;
  }

  function say(msg) {
    if (typeof window.notify === 'function') { try { window.notify(msg); return; } catch (e) {} }
    var Toast = plugin('Toast');
    if (Toast) { try { Toast.show({ text: msg }); return; } catch (e) {} }
    try { console.log(msg); } catch (e) {}
  }

  function blobToBase64(blob) {
    return new Promise(function (resolve, reject) {
      var r = new FileReader();
      r.onloadend = function () {
        var s = String(r.result);
        var i = s.indexOf(',');
        resolve(i >= 0 ? s.slice(i + 1) : s);
      };
      r.onerror = function () { reject(r.error || new Error('read failed')); };
      r.readAsDataURL(blob);
    });
  }

  function base64ToBlob(b64, mime) {
    var bin = atob(b64);
    var bytes = new Uint8Array(bin.length);
    for (var i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
    return new Blob([bytes], { type: mime || 'application/octet-stream' });
  }

  function hrefToBlob(href) {
    if (blobs[href]) return Promise.resolve(blobs[href]);
    if (href.indexOf('data:') === 0) {
      var comma = href.indexOf(',');
      var meta = href.slice(5, comma);
      var data = href.slice(comma + 1);
      var mime = meta.split(';')[0];
      if (meta.indexOf(';base64') >= 0) return Promise.resolve(base64ToBlob(data, mime));
      return Promise.resolve(new Blob([decodeURIComponent(data)], { type: mime }));
    }
    return fetch(href).then(function (r) { return r.blob(); });
  }

  function extOf(name) {
    var m = /\.([a-z0-9]+)$/i.exec(name || '');
    var e = m ? m[1].toLowerCase() : '';
    return e === 'htm' ? 'html' : e;
  }

  var MIME = {
    docx: 'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
    html: 'text/html',
    txt: 'text/plain'
  };

  /** Remember the saved file on the document, so "Save" writes back to it */
  function linkDocument(pending, res) {
    try {
      var ds = getDocs();
      if (!pending || !res || !res.uri || !ds) return;
      for (var i = 0; i < ds.length; i++) {
        if (ds[i].id === pending.docId) {
          ds[i].file = { uri: res.uri, name: res.name || '', fmt: pending.fmt };
          if (typeof saveDoc === 'function') saveDoc(true);
          break;
        }
      }
    } catch (e) {}
  }

  /** Old way: Documents folder + share menu (when the picker can't be used) */
  function saveToDocuments(b64, filename) {
    var Filesystem = plugin('Filesystem');
    var Share = plugin('Share');
    if (!Filesystem) return Promise.reject(new Error('אין גישה לקבצים'));
    return Filesystem.writeFile({ path: filename, data: b64, directory: 'DOCUMENTS', recursive: true })
      .then(function (res) {
        say('נשמר בתיקיית Documents: ' + filename);
        if (Share) return Share.share({ title: filename, url: res.uri }).catch(function () {});
      });
  }

  function saveFile(href, filename) {
    var W = plugin('WordNative');
    var pending = window._pendingSave || null;
    window._pendingSave = null;
    var b64 = null;
    return hrefToBlob(href)
      .then(blobToBase64)
      .then(function (data) {
        b64 = data;
        if (!W || !W.saveFile) throw { fallback: true };
        return W.saveFile({ name: filename, mime: MIME[extOf(filename)] || 'application/octet-stream', data: b64 });
      })
      .then(function (res) {
        if (res && res.cancelled) { say('השמירה בוטלה'); return; }
        say('✓ נשמר: ' + ((res && res.name) || filename));
        if (!pending) { var ds = getDocs(); pending = { docId: ds && ds[curIdx()] && ds[curIdx()].id, fmt: extOf(filename) }; }
        linkDocument(pending, res);
      }, function (err) {
        // no "save to" picker on this phone: fall back to the Documents folder + share menu
        if (b64 && (err && err.fallback || /picker|ActivityNotFound|not implemented/i.test(String(err && err.message)))) {
          return saveToDocuments(b64, filename);
        }
        throw err;
      })
      .catch(function (err) {
        say('השמירה נכשלה: ' + ((err && err.message) || err));
      });
  }

  /** "Save" on a document that already has a file: writes the file again in the same place */
  window._saveBackToFile = function (doc) {
    var W = plugin('WordNative');
    if (!W || !W.writeUri || !doc || !doc.file || !doc.file.uri) return Promise.resolve(false);
    var fmt = doc.file.fmt || extOf(doc.file.name) || 'docx';
    var blob = typeof _buildFileBlob === 'function' ? _buildFileBlob(fmt, doc.title) : null;
    if (!blob) return Promise.resolve(false);
    return blobToBase64(blob).then(function (b64) {
      return W.writeUri({ uri: doc.file.uri, data: b64 });
    }).then(function () {
      say('✓ נשמר בקובץ: ' + (doc.file.name || doc.title));
      return true;
    }).catch(function () {
      // no permission to write there any more (e.g. the file was moved): ask for a new place
      say('לא ניתן לכתוב לקובץ המקורי, בחר מקום לשמירה');
      doc.file = null;
      if (typeof saveDocAs === 'function') saveDocAs();
      return false;
    });
  };

  /* ── מיירט a.click() על קישורי הורדה (הליבה של הייצוא ל-docx/html/txt) ── */
  var origClick = HTMLAnchorElement.prototype.click;
  HTMLAnchorElement.prototype.click = function () {
    try {
      var dl = this.getAttribute('download');
      var href = this.href || '';
      if (dl && (href.indexOf('blob:') === 0 || href.indexOf('data:') === 0)) {
        saveFile(href, dl);
        return;
      }
    } catch (e) { /* מתעלמים ונופלים להתנהגות רגילה */ }
    return origClick.apply(this, arguments);
  };

  /* ── "פתח באמצעות": קובץ שהגיע מאפליקציה אחרת ── */
  function docIsEmpty() {
    try {
      var ds = getDocs(), d = ds && ds[curIdx()];
      if (!d) return true;
      var html = typeof _getDocHTML === 'function' ? _getDocHTML() : (d.content || '');
      return !String(html).replace(/<[^>]+>|&nbsp;|\s/g, '');
    } catch (e) { return true; }
  }

  function openIncoming(f) {
    if (!f || !f.data) return;
    if (typeof window._openFileObj !== 'function' || !getDocs()) {
      setTimeout(function () { openIncoming(f); }, 300);
      return;
    }
    var blob = base64ToBlob(f.data, f.mime);
    // a new tab, so the document that was open stays as it was
    try { if (!docIsEmpty() && typeof newDocTab === 'function') newDocTab(); } catch (e) {}
    var name = f.name || 'מסמך';
    var fmt = extOf(name);
    var linked = (f.writable && f.uri && MIME[fmt]) ? { uri: f.uri, name: name, fmt: fmt } : null;
    window._openFileObj(blob, name, linked);
  }

  function fetchIncoming() {
    var W = plugin('WordNative');
    if (!W || !W.getIncomingFile) return;
    W.getIncomingFile().then(function (r) {
      if (r && r.file) openIncoming(r.file);
    }).catch(function (e) {
      say('לא ניתן לפתוח את הקובץ: ' + ((e && e.message) || e));
    });
  }

  function start() {
    var W = plugin('WordNative');
    if (!W) return;
    // wait until the saved documents are loaded, then open the file
    setTimeout(fetchIncoming, 800);
    try { W.addListener('incomingFile', fetchIncoming); } catch (e) {}
  }
  if (document.readyState === 'complete') start();
  else window.addEventListener('load', start);
})();
