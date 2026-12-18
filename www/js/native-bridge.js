/* ═══════════════════════════════════════════════════════════════
   גשר מקורי לאנדרואיד (Capacitor) + stub ל-Otzaria
   מאפשר לתוסף "וורד לאוצריא" לרוץ כאפליקציה עצמאית ללא מארח אוצריא.
   ─ מגדיר window.Otzaria ריק כדי שקריאות SDK לא יזרקו שגיאות
     (הקוד המקורי כבר נופל אוטומטית ל-localStorage).
   ─ מיירט הורדות קבצים (a.download עם blob:/data:) שלא עובדות
     ב-WebView, ומעביר אותן ל-Filesystem + Share של אנדרואיד.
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

  /* ── רק בפלטפורמה מקורית (אנדרואיד/iOS). בדפדפן משאירים התנהגות רגילה ── */
  var isNative = !!(window.Capacitor &&
    typeof Capacitor.isNativePlatform === 'function' &&
    Capacitor.isNativePlatform());
  if (!isNative) return;

  function plugin(name) {
    return (window.Capacitor && Capacitor.Plugins && Capacitor.Plugins[name]) || null;
  }

  function blobToBase64(blob) {
    return new Promise(function (resolve, reject) {
      var r = new FileReader();
      r.onloadend = function () {
        var s = String(r.result);
        var i = s.indexOf(',');
        resolve(i >= 0 ? s.slice(i + 1) : s);
      };
      r.onerror = reject;
      r.readAsDataURL(blob);
    });
  }

  async function saveAndShare(href, filename) {
    var Filesystem = plugin('Filesystem');
    var Share = plugin('Share');
    var Toast = plugin('Toast');
    try {
      var resp = await fetch(href);
      var blob = await resp.blob();
      var b64 = await blobToBase64(blob);
      if (!Filesystem) throw new Error('Filesystem plugin missing');
      var res = await Filesystem.writeFile({
        path: filename,
        data: b64,
        directory: 'DOCUMENTS',
        recursive: true
      });
      if (Toast) { try { await Toast.show({ text: 'נשמר: ' + filename }); } catch (e) {} }
      if (Share) {
        try { await Share.share({ title: filename, url: res.uri }); } catch (e) {}
      }
    } catch (err) {
      if (Toast) { try { await Toast.show({ text: 'שמירה נכשלה: ' + (err && err.message || err) }); } catch (e) {} }
      else { alert('שמירה נכשלה: ' + (err && err.message || err)); }
    }
  }

  /* ── מיירט a.click() על קישורי הורדה (הליבה של הייצוא ל-docx/html/txt) ── */
  var origClick = HTMLAnchorElement.prototype.click;
  HTMLAnchorElement.prototype.click = function () {
    try {
      var dl = this.getAttribute('download');
      var href = this.href || '';
      if (dl && (href.indexOf('blob:') === 0 || href.indexOf('data:') === 0)) {
        saveAndShare(href, dl);
        return;
      }
    } catch (e) { /* מתעלמים ונופלים להתנהגות רגילה */ }
    return origClick.apply(this, arguments);
  };
})();
