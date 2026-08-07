package com.example.wordle;

import android.content.Context;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.HashMap;

/**
 * 单词中文翻译（从 assets/translations.txt 加载，查不到返回空串）
 */
public class WordTranslator {
    private static WordTranslator instance;
    private final HashMap<String, String> map = new HashMap<String, String>();

    public static synchronized WordTranslator get(Context context) {
        if (instance == null) {
            instance = new WordTranslator(context.getApplicationContext());
        }
        return instance;
    }

    private WordTranslator(Context context) {
        load(context);
    }

    private void load(Context context) {
        InputStream is = null;
        BufferedReader br = null;
        try {
            is = context.getAssets().open("translations.txt");
            br = new BufferedReader(new InputStreamReader(is));
            String line;
            while ((line = br.readLine()) != null) {
                int idx = line.indexOf(' ');
                if (idx > 0) {
                    String w = line.substring(0, idx).trim().toUpperCase();
                    String t = line.substring(idx + 1).trim();
                    if (w.length() == 5 && t.length() > 0) {
                        map.put(w, t);
                    }
                }
            }
        } catch (Exception e) {
            // 词表加载失败时翻译功能为空，不影响游戏
        } finally {
            if (br != null) {
                try { br.close(); } catch (Exception ignored) {}
            }
            if (is != null) {
                try { is.close(); } catch (Exception ignored) {}
            }
        }
    }

    public String translate(String word) {
        if (word == null) return "";
        String t = map.get(word.trim().toUpperCase());
        return (t != null) ? t : "";
    }
}
