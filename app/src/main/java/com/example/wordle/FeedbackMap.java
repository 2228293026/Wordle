package com.example.wordle;

import java.util.HashMap;

public class FeedbackMap {
    private final HashMap<Character, Integer> map = new HashMap<Character, Integer>();

    public void update(char letter, int feedbackType) {
        int prev = map.containsKey(letter) ? map.get(letter) : ThemeManager.FEEDBACK_NONE;
        int newVal;
        if (prev == ThemeManager.FEEDBACK_NONE) {
            newVal = feedbackType;
        } else if (feedbackType == ThemeManager.FEEDBACK_NONE) {
            newVal = prev;
        } else {
            // 优先级：CORRECT(0) > PRESENT(1) > ABSENT(2)，数值越小越优先
            newVal = Math.min(prev, feedbackType);
        }
        map.put(letter, newVal);
    }

    public int getBestFeedback(char letter) {
        Integer v = map.get(letter);
        return (v != null) ? v : ThemeManager.FEEDBACK_NONE;
    }

    public void clear() {
        map.clear();
    }
}
