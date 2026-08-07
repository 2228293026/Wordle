package com.example.wordle;

import android.content.Context;
import android.content.res.AssetManager;
import android.util.Log;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

public class Dictionary {
    private static final String TAG = "Dictionary";
    private static Dictionary instance;

    private final HashSet<String> validWords = new HashSet<String>();
    private final List<String> answerWords = new ArrayList<String>();
    private final HashSet<String> answerSet = new HashSet<String>();
    private final Random random = new Random();

    private static final String[] FALLBACK_ANSWERS = new String[] {
            "APPLE", "HOUSE", "WATER", "LIGHT", "WORLD", "MUSIC", "PLANT", "TRAIN",
            "SMILE", "STONE", "BRAIN", "DREAM", "GREEN", "CHAIR", "PHONE", "CLOUD",
            "SOUND", "BEACH", "HEART", "MAGIC", "PAPER", "RIVER", "NIGHT", "HAPPY"
    };

    public static synchronized Dictionary get(Context context) {
        if (instance == null) {
            instance = new Dictionary(context.getApplicationContext());
        }
        return instance;
    }

    private Dictionary(Context context) {
        loadWords(context, "valid_words.txt", validWords);
        loadAnswers(context, "answer_words.txt", answerWords, answerSet);
        ensureFallbackWords();
        Log.d(TAG, "Loaded: " + validWords.size() + " valid, " + answerWords.size() + " answers");
    }

    private void ensureFallbackWords() {
        if (answerWords.size() == 0) {
            for (int i = 0; i < FALLBACK_ANSWERS.length; i++) {
                String w = FALLBACK_ANSWERS[i];
                answerWords.add(w);
                answerSet.add(w);
                validWords.add(w);
            }
        } else {
            for (int i = 0; i < answerWords.size(); i++) {
                validWords.add(answerWords.get(i));
            }
        }
    }

    private void loadWords(Context context, String filename, HashSet<String> set) {
        AssetManager am = context.getAssets();
        InputStream is = null;
        BufferedReader br = null;
        try {
            is = am.open(filename);
            br = new BufferedReader(new InputStreamReader(is));
            String line;
            while ((line = br.readLine()) != null) {
                line = normalize(line);
                if (isFiveLetterWord(line)) set.add(line);
            }
        } catch (IOException e) {
            Log.e(TAG, "Failed to load: " + filename, e);
        } finally {
            closeQuietly(br);
            closeQuietly(is);
        }
    }

    private void loadAnswers(Context context, String filename, List<String> list, HashSet<String> set) {
        AssetManager am = context.getAssets();
        InputStream is = null;
        BufferedReader br = null;
        try {
            is = am.open(filename);
            br = new BufferedReader(new InputStreamReader(is));
            String line;
            while ((line = br.readLine()) != null) {
                line = normalize(line);
                if (isFiveLetterWord(line)) {
                    list.add(line);
                    set.add(line);
                }
            }
        } catch (IOException e) {
            Log.e(TAG, "Failed to load: " + filename, e);
        } finally {
            closeQuietly(br);
            closeQuietly(is);
        }
    }

    private String normalize(String word) {
        if (word == null) return "";
        return word.trim().toUpperCase();
    }

    private boolean isFiveLetterWord(String word) {
        if (word == null || word.length() != 5) return false;
        for (int i = 0; i < 5; i++) {
            char ch = word.charAt(i);
            if (ch < 'A' || ch > 'Z') return false;
        }
        return true;
    }

    private void closeQuietly(java.io.Closeable c) {
        if (c == null) return;
        try {
            c.close();
        } catch (IOException ignored) {
        }
    }

    public synchronized String getDailyAnswer(int dayOffset) {
        ensureFallbackWords();
        int size = answerWords.size();
        int index = Math.abs((dayOffset * 7 + 3) % size);
        return answerWords.get(index);
    }

    public String getRandomAnswer() {
        ensureFallbackWords();
        return answerWords.get(random.nextInt(answerWords.size()));
    }

    public boolean isValid(String word) {
        String normalized = normalize(word);
        return validWords.contains(normalized) || answerSet.contains(normalized);
    }

    public boolean isAnswer(String word) {
        return answerSet.contains(normalize(word));
    }

    public int getAnswerCount() {
        return answerWords.size();
    }

    public int getValidCount() {
        return validWords.size();
    }
}
