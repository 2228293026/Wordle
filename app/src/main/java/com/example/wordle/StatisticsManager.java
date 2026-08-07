package com.example.wordle;

import android.content.Context;
import android.content.SharedPreferences;

public class StatisticsManager {
    private static final String PREFS_NAME = "wordle_stats";
    private static final String KEY_PLAYED = "games_played";
    private static final String KEY_WIN = "games_won";
    private static final String KEY_STREAK = "win_streak";
    private static final String KEY_MAX_STREAK = "max_streak";
    private static final String KEY_DISTRIBUTION = "distribution"; // JSON-ish: "1,0,2,0,0,0"
    private static final String KEY_LAST_DATE = "last_played_date";
    private static final String KEY_TOTAL_GUESSES = "total_guesses";
    private static final String KEY_HARD_WON = "hard_won";
    private static final String KEY_HARD_PLAYED = "hard_played";

    private final SharedPreferences prefs;

    public StatisticsManager(Context context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    // 每局结束后调用
    public synchronized void recordGame(boolean won, int guessCount, boolean hardMode) {
        int played = getPlayed();
        int wonCount = getWon();
        int streak = getStreak();
        int maxStreak = getMaxStreak();
        int[] dist = getDistribution();

        played++;
        if (won) {
            streak++;
            if (streak > maxStreak) maxStreak = streak;
            wonCount++;
            if (guessCount >= 1 && guessCount <= 6) {
                dist[guessCount - 1]++;
            }
        } else {
            streak = 0;
        }

        prefs.edit()
                .putInt(KEY_PLAYED, played)
                .putInt(KEY_WIN, wonCount)
                .putInt(KEY_STREAK, streak)
                .putInt(KEY_MAX_STREAK, maxStreak)
                .putString(KEY_DISTRIBUTION, joinIntArray(dist))
                .putInt(KEY_TOTAL_GUESSES, getTotalGuesses())
                        .apply();
    }

    public int getPlayed() { return prefs.getInt(KEY_PLAYED, 0); }
    public int getWon() { return prefs.getInt(KEY_WIN, 0); }
    public int getStreak() { return prefs.getInt(KEY_STREAK, 0); }
    public int getMaxStreak() { return prefs.getInt(KEY_MAX_STREAK, 0); }
    public int getTotalGuesses() { return prefs.getInt(KEY_TOTAL_GUESSES, 0); }

    public int[] getDistribution() {
        String s = prefs.getString(KEY_DISTRIBUTION, "0,0,0,0,0,0");
        String[] parts = s.split(",");
        int[] arr = new int[6];
        for (int i = 0; i < 6 && i < parts.length; i++) {
            try { arr[i] = Integer.parseInt(parts[i].trim()); } catch (Exception e) { arr[i] = 0; }
        }
        return arr;
    }

    public float getWinPercent() {
        int played = getPlayed();
        return played == 0 ? 0f : (getWon() * 100f / played);
    }

    public void reset() {
        prefs.edit().clear().apply();
    }

    private String joinIntArray(int[] arr) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.length; i++) {
            if (i > 0) sb.append(",");
            sb.append(arr[i]);
        }
        return sb.toString();
    }

    public String getLastPlayedDate() {
        return prefs.getString(KEY_LAST_DATE, "");
    }

    public void setLastPlayedDate(String date) {
        prefs.edit().putString(KEY_LAST_DATE, date).apply();
    }
}
