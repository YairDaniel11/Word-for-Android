package com.otzaria_word_editor.android;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.os.Build;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintManager;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;

import androidx.activity.result.ActivityResult;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.Charset;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * גשר מקורי לאנדרואיד עבור "וורד לאנדרואיד":
 *  - listFonts  : רשימת הגופנים המותקנים במכשיר (עם שם משפחה אמיתי מתוך טבלת ה-name)
 *  - printHtml  : הדפסה אמיתית דרך שירות ההדפסה של אנדרואיד (window.print לא נתמך ב-WebView)
 *  - saveFile   : חלון "שמירה אל" של אנדרואיד (בחירת תיקייה ושם) וכתיבת הקובץ
 *  - writeUri   : שמירה חוזרת לאותו קובץ שנבחר קודם
 *  - getIncomingFile : קובץ שנפתח באפליקציה דרך "פתח באמצעות" / "שתף"
 */
@CapacitorPlugin(name = "WordNative")
public class WordNativePlugin extends Plugin {

    /** תיקיות שבהן אנדרואיד מחזיק גופנים (משתנה בין יצרנים וגרסאות) */
    private static final String[] FONT_DIRS = {
        "/system/fonts",
        "/system/font",
        "/product/fonts",
        "/system_ext/fonts",
        "/data/fonts",
        "/vendor/fonts"
    };

    /** מחזיק הפניה חזקה ל-WebView של ההדפסה עד שהמשימה נשלחת */
    private static WebView printWebView;

    /* ═════════════════ גופנים ═════════════════ */

    @PluginMethod
    public void listFonts(PluginCall call) {
        // family -> (style -> path)
        Map<String, Map<String, String>> fams = new LinkedHashMap<>();

        for (String dir : FONT_DIRS) {
            File d = new File(dir);
            if (!d.isDirectory() || !d.canRead()) continue;
            File[] files = d.listFiles();
            if (files == null) continue;
            Arrays.sort(files);
            for (File f : files) {
                String lower = f.getName().toLowerCase(Locale.US);
                if (!f.isFile() || !f.canRead()) continue;
                if (!(lower.endsWith(".ttf") || lower.endsWith(".otf"))) continue;
                // גופני אימוג'י / סמלים אינם שימושיים בעורך טקסט
                if (lower.contains("emoji") || lower.contains("symbol")) continue;

                String[] names = readFontNames(f);
                String family = names[0];
                String subfamily = names[1];
                if (family == null || family.trim().isEmpty()) family = prettifyFileName(f.getName());
                if (subfamily == null) subfamily = "";

                String style = styleKey(subfamily, f.getName());
                Map<String, String> byStyle = fams.get(family);
                if (byStyle == null) {
                    byStyle = new LinkedHashMap<>();
                    fams.put(family, byStyle);
                }
                if (!byStyle.containsKey(style)) byStyle.put(style, f.getAbsolutePath());
            }
        }

        JSArray out = new JSArray();
        for (Map.Entry<String, Map<String, String>> e : fams.entrySet()) {
            JSObject o = new JSObject();
            o.put("family", e.getKey());
            JSObject files = new JSObject();
            for (Map.Entry<String, String> s : e.getValue().entrySet()) {
                files.put(s.getKey(), s.getValue());
            }
            o.put("files", (JSONObject) files);
            out.put(o);
        }

        JSObject ret = new JSObject();
        ret.put("fonts", out);
        call.resolve(ret);
    }

    /** רגיל / מודגש / נטוי / מודגש-נטוי לפי שם תת-המשפחה או שם הקובץ */
    private String styleKey(String subfamily, String fileName) {
        String s = (subfamily + " " + fileName).toLowerCase(Locale.US);
        boolean bold = s.contains("bold") || s.contains("black") || s.contains("heavy");
        boolean italic = s.contains("italic") || s.contains("oblique");
        if (bold && italic) return "boldItalic";
        if (bold) return "bold";
        if (italic) return "italic";
        return "regular";
    }

    /** "NotoSansHebrew-Regular.ttf" → "Noto Sans Hebrew" */
    private String prettifyFileName(String name) {
        String base = name.replaceAll("(?i)\\.(ttf|otf)$", "");
        int dash = base.indexOf('-');
        if (dash > 0) base = base.substring(0, dash);
        base = base.replaceAll("([a-z0-9])([A-Z])", "$1 $2").replace('_', ' ');
        return base.trim();
    }

    /**
     * קורא את טבלת ה-'name' של קובץ TrueType/OpenType.
     * מחזיר [family(nameID 1 או 16), subfamily(nameID 2)] או [null,null] בכישלון.
     */
    private String[] readFontNames(File file) {
        RandomAccessFile raf = null;
        try {
            raf = new RandomAccessFile(file, "r");
            long base = 0;
            int tag = raf.readInt();
            if (tag == 0x74746366) { // 'ttcf' — אוסף גופנים, ניקח את הראשון
                raf.skipBytes(4);    // גרסה
                raf.readInt();       // מספר גופנים
                base = readU32(raf);
                raf.seek(base);
                raf.readInt();       // sfnt version
            }
            int numTables = raf.readUnsignedShort();
            raf.skipBytes(6);
            long nameOffset = -1;
            for (int i = 0; i < numTables; i++) {
                byte[] t = new byte[4];
                raf.readFully(t);
                raf.skipBytes(4); // checksum
                long off = readU32(raf);
                raf.skipBytes(4); // length
                if (new String(t, Charset.forName("US-ASCII")).equals("name")) {
                    nameOffset = off;
                    break;
                }
            }
            if (nameOffset < 0) return new String[] { null, null };

            raf.seek(nameOffset);
            raf.readUnsignedShort(); // format
            int count = raf.readUnsignedShort();
            int stringOffset = raf.readUnsignedShort();

            String family = null, typoFamily = null, subfamily = null;
            for (int i = 0; i < count; i++) {
                int platformId = raf.readUnsignedShort();
                int encodingId = raf.readUnsignedShort();
                raf.readUnsignedShort(); // languageId
                int nameId = raf.readUnsignedShort();
                int length = raf.readUnsignedShort();
                int offset = raf.readUnsignedShort();
                if (nameId != 1 && nameId != 2 && nameId != 16) continue;

                long back = raf.getFilePointer();
                raf.seek(nameOffset + stringOffset + offset);
                byte[] buf = new byte[length];
                raf.readFully(buf);
                raf.seek(back);

                String value;
                if (platformId == 3 || (platformId == 0)) {
                    value = new String(buf, Charset.forName("UTF-16BE"));
                } else {
                    value = new String(buf, Charset.forName("US-ASCII"));
                }
                value = value.replace((char) 0, ' ').trim();
                if (value.isEmpty()) continue;

                boolean preferred = (platformId == 3 && encodingId == 1);
                if (nameId == 1 && (family == null || preferred)) family = value;
                if (nameId == 16 && (typoFamily == null || preferred)) typoFamily = value;
                if (nameId == 2 && (subfamily == null || preferred)) subfamily = value;
            }
            return new String[] { typoFamily != null ? typoFamily : family, subfamily };
        } catch (Exception e) {
            return new String[] { null, null };
        } finally {
            if (raf != null) try { raf.close(); } catch (Exception ignored) {}
        }
    }

    private long readU32(RandomAccessFile raf) throws java.io.IOException {
        return ((long) raf.readInt()) & 0xFFFFFFFFL;
    }

    /* ═════════════════ הדפסה ═════════════════ */

    @PluginMethod
    public void printHtml(final PluginCall call) {
        final String html = call.getString("html", "");
        final String rawTitle = call.getString("title", "מסמך");
        final String title = (rawTitle == null || rawTitle.trim().isEmpty()) ? "מסמך" : rawTitle.trim();

        getActivity().runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    final WebView wv = new WebView(getActivity());
                    wv.getSettings().setJavaScriptEnabled(false);
                    wv.getSettings().setLoadsImagesAutomatically(true);
                    wv.setWebViewClient(new WebViewClient() {
                        @Override
                        public void onPageFinished(WebView view, String url) {
                            try {
                                PrintManager pm = (PrintManager) getActivity()
                                        .getSystemService(Context.PRINT_SERVICE);
                                if (pm == null) {
                                    call.reject("שירות ההדפסה אינו זמין במכשיר");
                                    printWebView = null;
                                    return;
                                }
                                PrintDocumentAdapter adapter;
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                                    adapter = view.createPrintDocumentAdapter(title);
                                } else {
                                    adapter = view.createPrintDocumentAdapter();
                                }
                                PrintAttributes attrs = new PrintAttributes.Builder()
                                        .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                                        .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                                        .build();
                                pm.print(title, adapter, attrs);
                                call.resolve();
                            } catch (Exception ex) {
                                call.reject("שגיאה בהדפסה: " + ex.getMessage());
                            } finally {
                                // משחררים אחרי שההדפסה נשלחה לשירות
                                view.postDelayed(new Runnable() {
                                    @Override public void run() { printWebView = null; }
                                }, 60000);
                            }
                        }
                    });
                    printWebView = wv;
                    String baseUrl = getBridge() != null ? getBridge().getServerUrl() : null;
                    if (baseUrl == null || baseUrl.isEmpty()) baseUrl = "https://localhost/";
                    wv.loadDataWithBaseURL(baseUrl, html, "text/html", "UTF-8", null);
                } catch (Exception ex) {
                    call.reject("שגיאה בהדפסה: " + ex.getMessage());
                }
            }
        });
    }

    /** האם שירות ההדפסה זמין */
    @PluginMethod
    public void canPrint(PluginCall call) {
        JSObject ret = new JSObject();
        boolean ok = false;
        try {
            ok = getActivity().getSystemService(Context.PRINT_SERVICE) != null;
        } catch (Exception ignored) {}
        ret.put("value", ok);
        call.resolve(ret);
    }

    /** מידע כללי — שימושי לניפוי שגיאות במכשירים ישנים */
    @PluginMethod
    public void deviceInfo(PluginCall call) {
        JSObject ret = new JSObject();
        ret.put("sdk", Build.VERSION.SDK_INT);
        ret.put("release", Build.VERSION.RELEASE);
        ret.put("model", Build.MODEL);
        String wv = "";
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                android.content.pm.PackageInfo pi = WebView.getCurrentWebViewPackage();
                if (pi != null) wv = pi.versionName;
            }
        } catch (Exception ignored) {}
        ret.put("webview", wv);
        call.resolve(ret);
    }


    /* ═════════════════ שמירה לקובץ (Storage Access Framework) ═════════════════ */

    /** Largest document we read into memory (incoming files) */
    private static final int MAX_FILE_BYTES = 30 * 1024 * 1024;

    @PluginMethod
    public void saveFile(PluginCall call) {
        String name = call.getString("name", "document.docx");
        String mime = call.getString("mime", "application/octet-stream");
        if (call.getString("data") == null) {
            call.reject("no data");
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(mime);
        intent.putExtra(Intent.EXTRA_TITLE, name);
        try {
            startActivityForResult(call, intent, "saveFileResult");
        } catch (ActivityNotFoundException e) {
            call.reject("picker unavailable", "NO_PICKER");
        }
    }

    @ActivityCallback
    private void saveFileResult(PluginCall call, ActivityResult result) {
        if (call == null) return;
        if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null
                || result.getData().getData() == null) {
            JSObject ret = new JSObject();
            ret.put("cancelled", true);
            call.resolve(ret);
            return;
        }
        Uri uri = result.getData().getData();
        try {
            writeBytes(uri, Base64.decode(call.getString("data", ""), Base64.DEFAULT));
        } catch (Exception e) {
            call.reject("לא ניתן לכתוב את הקובץ: " + e.getMessage());
            return;
        }
        // keep access, so the next "Save" can write to the same file
        try {
            getContext().getContentResolver().takePersistableUriPermission(uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Exception ignored) {}
        JSObject ret = new JSObject();
        ret.put("uri", uri.toString());
        String shown = displayName(uri);
        ret.put("name", shown != null ? shown : call.getString("name", ""));
        call.resolve(ret);
    }

    @PluginMethod
    public void writeUri(PluginCall call) {
        String u = call.getString("uri");
        String data = call.getString("data");
        if (u == null || data == null) {
            call.reject("missing uri or data");
            return;
        }
        try {
            writeBytes(Uri.parse(u), Base64.decode(data, Base64.DEFAULT));
            call.resolve();
        } catch (Exception e) {
            call.reject("לא ניתן לכתוב לקובץ: " + e.getMessage());
        }
    }

    private void writeBytes(Uri uri, byte[] bytes) throws Exception {
        ContentResolver cr = getContext().getContentResolver();
        OutputStream os = null;
        try {
            os = cr.openOutputStream(uri, "wt");   // "wt" empties the file first
        } catch (Exception e) {
            os = null;
        }
        if (os == null) os = cr.openOutputStream(uri, "w");
        if (os == null) throw new Exception("no output stream");
        try {
            os.write(bytes);
            os.flush();
        } finally {
            os.close();
        }
    }

    private String displayName(Uri uri) {
        if ("file".equals(uri.getScheme())) return uri.getLastPathSegment();
        Cursor c = null;
        try {
            c = getContext().getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0) return c.getString(i);
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        return null;
    }

    /* ═════════════════ "פתח באמצעות" / "שתף" ═════════════════ */

    /** A document intent that came in and the page hasn't taken yet */
    private Intent pendingIncoming;

    @Override
    public void load() {
        Activity a = getActivity();
        if (a != null) takeIncoming(a.getIntent(), false);
    }

    @Override
    protected void handleOnNewIntent(Intent intent) {
        super.handleOnNewIntent(intent);
        takeIncoming(intent, true);
    }

    private void takeIncoming(Intent intent, boolean notify) {
        if (incomingUri(intent) == null) return;
        pendingIncoming = intent;
        // so turning the screen or coming back to the app doesn't open the file twice
        try {
            Activity a = getActivity();
            if (a != null) a.setIntent(new Intent(Intent.ACTION_MAIN));
        } catch (Exception ignored) {}
        if (notify) notifyListeners("incomingFile", new JSObject());
    }

    private static Uri incomingUri(Intent intent) {
        if (intent == null) return null;
        String action = intent.getAction();
        if (Intent.ACTION_VIEW.equals(action) || Intent.ACTION_EDIT.equals(action)) {
            return intent.getData();
        }
        if (Intent.ACTION_SEND.equals(action)) {
            Object o = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (o instanceof Uri) return (Uri) o;
        }
        return null;
    }

    @PluginMethod
    public void getIncomingFile(PluginCall call) {
        Intent intent = pendingIncoming;
        pendingIncoming = null;
        Uri uri = incomingUri(intent);
        JSObject ret = new JSObject();
        if (uri == null) {
            call.resolve(ret);
            return;
        }
        InputStream in = null;
        try {
            if ("file".equals(uri.getScheme())) in = new FileInputStream(new File(uri.getPath()));
            else in = getContext().getContentResolver().openInputStream(uri);
            if (in == null) throw new Exception("no input stream");
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n, total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_FILE_BYTES) throw new Exception("הקובץ גדול מדי");
                bos.write(buf, 0, n);
            }
            String name = displayName(uri);
            if (name == null || name.trim().isEmpty()) name = "מסמך";
            String mime = intent.getType();
            if (mime == null) {
                try { mime = getContext().getContentResolver().getType(uri); } catch (Exception ignored) {}
            }
            boolean writable = "content".equals(uri.getScheme())
                && (intent.getFlags() & Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != 0
                && !Intent.ACTION_SEND.equals(intent.getAction());
            if (writable) {
                try {
                    getContext().getContentResolver().takePersistableUriPermission(uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                } catch (Exception ignored) {}
            }
            JSObject f = new JSObject();
            f.put("name", name);
            f.put("mime", mime != null ? mime : "");
            f.put("uri", uri.toString());
            f.put("writable", writable);
            f.put("data", Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP));
            ret.put("file", f);
            call.resolve(ret);
        } catch (Exception e) {
            call.reject("לא ניתן לקרוא את הקובץ: " + e.getMessage());
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignored) {}
        }
    }

}
