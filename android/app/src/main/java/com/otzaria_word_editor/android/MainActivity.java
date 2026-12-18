package com.otzaria_word_editor.android;

import android.os.Bundle;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {

    @Override
    public void onCreate(Bundle savedInstanceState) {
        // חייב להירשם לפני super.onCreate — שם Capacitor בונה את הגשר וטוען את הדף
        registerPlugin(WordNativePlugin.class);
        super.onCreate(savedInstanceState);
    }
}
