package com.example.wordle;

import java.util.HashMap;

public class KeyboardManager {
    private final HashMap<Character, Integer> keyColors = new HashMap<Character, Integer>();
    private ThemeManager themeManager;
    private FeedbackMap feedbackMap;

    public interface OnKeyListener {
        void onInput(char c);
        void onDelete();
        void onSubmit();
    }

    private OnKeyListener listener;

    public KeyboardManager(ThemeManager theme) {
        this.themeManager = theme;
        this.feedbackMap = new FeedbackMap();
    }

    public void setOnKeyListener(OnKeyListener l) {
        this.listener = l;
    }

    public char[][] getLayout() {
        return new char[][]{
                {'Q','W','E','R','T','Y','U','I','O','P'},
                {'A','S','D','F','G','H','J','K','L'},
                {'Z','X','C','V','B','N','M'}
        };
    }

    public int getKeyColor(char key) {
        return themeManager.getKeyColor(key, feedbackMap);
    }

    public void updateKeyColor(char key, int feedbackType) {
        feedbackMap.update(key, feedbackType);
    }

    public void clearColors() {
        feedbackMap.clear();
    }

    public void handleTap(char c) {
        if (listener != null && c != 0) {
            listener.onInput(c);
        }
    }

    public void handleDelete() {
        if (listener != null) listener.onDelete();
    }

    public void handleSubmit() {
        if (listener != null) listener.onSubmit();
    }
}
