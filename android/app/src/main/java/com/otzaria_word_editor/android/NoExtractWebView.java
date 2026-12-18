package com.otzaria_word_editor.android;

import android.content.Context;
import android.text.InputType;
import android.util.AttributeSet;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

import com.getcapacitor.CapacitorWebView;

/**
 * WebView שמונע מהמקלדת להיכנס למצב "עריכה מלאה" (Extract UI) בסיבוב לרוחב.
 * במצב הזה אנדרואיד מחליף את תוכן המסך בשדה טקסט מלא של המקלדת, מה שגורם
 * לאזור העריכה (contenteditable) לאבד את המיקוד — והמקלדת נסגרת מיד עם ההקלדה.
 */
public class NoExtractWebView extends CapacitorWebView {

    public NoExtractWebView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        InputConnection ic = super.onCreateInputConnection(outAttrs);
        if (outAttrs != null) {
            outAttrs.imeOptions |= EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN;
            // עורך טקסט רב-שורתי — בלי כפתור "בוצע" שסוגר את המקלדת
            outAttrs.inputType |= InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        }
        return ic;
    }
}
