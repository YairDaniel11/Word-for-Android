package com.otzaria_word_editor.android;

import android.content.Context;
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
import com.getcapacitor.annotation.CapacitorPlugin;

import org.json.JSONObject;

import java.io.File;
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

}
