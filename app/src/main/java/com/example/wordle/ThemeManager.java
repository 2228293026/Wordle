package com.example.wordle;

import android.content.Context;
import android.graphics.Color;

public class ThemeManager {
    public static final String THEME_CLASSIC = "classic";
    public static final String THEME_DARK = "dark";
    public static final String THEME_COLORBLIND = "colorblind";
    public static final String THEME_SOFT = "soft";
    public static final String THEME_HIGH_CONTRAST = "high_contrast";
    public static final String THEME_RETRO = "retro";
    public static final String THEME_TYPEWRITER = "typewriter";
    public static final String THEME_MIDNIGHT = "midnight";

    public static final ColorInfo[] THEMES = {
            // 每个主题：键名、显示名、正确色、存在色、缺失色、背景、暗键盘文字
            make(THEME_CLASSIC, "经典", "#6AAA64", "#C9B458", "#787C7E", "#FFFFFF", "#000000"),
            make(THEME_DARK, "深色", "#6AAA64", "#C9B458", "#787C7E", "#121213", "#FFFFFF"),
            make(THEME_COLORBLIND, "色盲友好", "#F5793A", "#85C0F9", "#A4AEC4", "#FFFFFF", "#000000"),
            make(THEME_SOFT, "柔和", "#B7C9A8", "#D5C089", "#B0B0B0", "#FDF6E3", "#5F4E37"),
            make(THEME_HIGH_CONTRAST, "高对比", "#FFD700", "#0000FF", "#808080", "#FFFFFF", "#000000"),
            make(THEME_RETRO, "复古", "#C0392B", "#E67E22", "#7F8C8D", "#2C3E50", "#ECF0F1"),
            make(THEME_TYPEWRITER, "打字机", "#4A5538", "#7D6B4A", "#4A4A4A", "#F5F0E1", "#3A3530"),
            make(THEME_MIDNIGHT, "午夜", "#1DB954", "#F0C040", "#5A5A7A", "#0D0D1A", "#E0DFF5"),
    };

    private static ColorInfo make(String key, String name,
                                  String correct, String present, String absent,
                                  String bg, String text) {
        return new ColorInfo(key, name, Color.parseColor(correct),
                Color.parseColor(present), Color.parseColor(absent),
                Color.parseColor(bg), Color.parseColor(text));
    }

    public static class ColorInfo {
        public String key, name;
        public int correct, present, absent, background, textColor;
        public ColorInfo(String k, String n, int c, int p, int a, int bg, int t) {
            key = k; name = n; correct = c; present = p; absent = a; background = bg; textColor = t;
        }
    }

    private String currentTheme = THEME_DARK;

    public static final int FEEDBACK_CORRECT = 0;
    public static final int FEEDBACK_PRESENT = 1;
    public static final int FEEDBACK_ABSENT  = 2;
    public static final int FEEDBACK_NONE    = -1;

    public ThemeManager(Context context) {
        // 主题切换功能已移除，固定深色主题
        currentTheme = THEME_DARK;
    }

    public ColorInfo getCurrent() {
        // 主题切换功能已移除，固定使用深色主题
        for (ColorInfo t : THEMES) {
            if (t.key.equals(THEME_DARK)) return t;
        }
        return THEMES[1]; // fallback dark
    }

    // 根据反馈索引返回颜色
    public int getFeedbackColor(int feedbackType) {
        ColorInfo theme = getCurrent();
        switch (feedbackType) {
            case FEEDBACK_CORRECT: return theme.correct;
            case FEEDBACK_PRESENT:  return theme.present;
            case FEEDBACK_ABSENT:   return theme.absent;
            default:                return 0xFF3A3A3C; // 默认键盘灰，不能透明
        }
    }

    // 主题背景是否偏浅色（用于决定文字用深色还是浅色）
    public boolean isLightBackground() {
        int bg = getCurrent().background;
        int r = Color.red(bg);
        int g = Color.green(bg);
        int b = Color.blue(bg);
        return (r + g + b) > 420;
    }

    // 键盘按键着色
    public int getKeyColor(char letter, FeedbackMap feedbackMap) {
        int best = feedbackMap.getBestFeedback(letter);
        return getFeedbackColor(best);
    }
}
