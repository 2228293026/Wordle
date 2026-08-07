package com.example.wordle;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;

public class GameEngine {
    private Tile[][] board; // [row][col]
    private int currentRow;
    private int maxRows;
    private int wordLength;
    private String answer;
    private GameObserver observer;
    private boolean gameOver;
    private boolean hardMode = false;
    private com.example.wordle.Dictionary dict;

    public interface GameObserver {
        void onTileUpdated(int row, int col, Tile tile);
        void onRowComplete(int row, Tile.Feedback[] feedbacks);
        void onGameOver(boolean won, int guessCount);
        void onInvalidWord();
        void onNotEnoughLetters();
    }

    public GameEngine(String answer, com.example.wordle.Dictionary dict, GameObserver observer) {
        this(answer, dict, observer, 6);
    }

    public GameEngine(String answer, com.example.wordle.Dictionary dict, GameObserver observer, int maxRows) {
        // 防御：答案非法时兜底，避免 computeFeedback 空数组越界
        if (answer == null || answer.length() != 5 || !answer.matches("[A-Za-z]{5}")) {
            answer = "APPLE";
        }
        this.answer = answer.toUpperCase();
        this.dict = dict;
        this.observer = observer;
        this.wordLength = 5;
        this.maxRows = (maxRows >= 1 && maxRows <= 12) ? maxRows : 6;
        this.currentRow = 0;
        this.gameOver = false;
        initBoard();
    }

    private void initBoard() {
        board = new Tile[maxRows][wordLength];
        for (int r = 0; r < maxRows; r++) {
            for (int c = 0; c < wordLength; c++) {
                board[r][c] = new Tile();
            }
        }
    }

    public int getCurrentRow() { return currentRow; }
    public int getMaxRows() { return maxRows; }
    public int getWordLength() { return wordLength; }
    public boolean isGameOver() { return gameOver; }
    public void setHardMode(boolean hard) { this.hardMode = hard; }
    public boolean isHardMode() { return hardMode; }
    public String getAnswer() { return answer; }

    public Tile getTile(int row, int col) {
        if (row >= 0 && row < maxRows && col >= 0 && col < wordLength) return board[row][col];
        return null;
    }

    /** 当前行已填字母数（供系统输入法同步用） */
    public int getFilledCountInCurrentRow() {
        int count = 0;
        Tile[] row = board[currentRow];
        for (int c = 0; c < wordLength; c++) {
            if (!row[c].isEmpty()) count++;
        }
        return count;
    }

    // 输入字母
    public boolean inputLetter(char ch) {
        if (gameOver) return false;
        Tile[] row = board[currentRow];
        for (int c = 0; c < wordLength; c++) {
            if (row[c].isEmpty()) {
                row[c].letter = Character.toUpperCase(ch);
                row[c].state = Tile.State.FILLED;
                if (observer != null) observer.onTileUpdated(currentRow, c, row[c]);
                return true;
            }
        }
        return false; // 行已满
    }

    // 删除字母
    public boolean deleteLetter() {
        if (gameOver) return false;
        Tile[] row = board[currentRow];
        for (int c = wordLength - 1; c >= 0; c--) {
            if (row[c].isFilled() || row[c].isRevealed()) {
                row[c].reset();
                if (observer != null) observer.onTileUpdated(currentRow, c, row[c]);
                return true;
            }
        }
        return false;
    }

    // 提交
    public boolean submit() {
        if (gameOver) return false;
        Tile[] row = board[currentRow];

        // 检查是否填满
        if (!isRowFull(row)) {
            if (observer != null) observer.onNotEnoughLetters();
            return false;
        }

        StringBuilder guessBuilder = new StringBuilder();
        for (Tile t : row) guessBuilder.append(t.letter);
        String guess = guessBuilder.toString();
        if (guess.length() != wordLength) {
            if (observer != null) observer.onNotEnoughLetters();
            return false;
        }

        // 检查是否有效单词
        if (!dict.isValid(guess)) {
            if (observer != null) observer.onInvalidWord();
            return false;
        }

        // 检查 Hard Mode 约束
        if (hardMode && currentRow > 0) {
            if (!checkHardModeConstraints(guess)) {
                return false; // Hard mode constraint violated
            }
        }

        // 计算结果
        Tile.Feedback[] feedbacks = computeFeedback(guess, answer);

        // 更新 tile 状态（逐个显示动画）
        for (int c = 0; c < wordLength; c++) {
            row[c].state = Tile.State.REVEALED;
            row[c].feedback = feedbacks[c];
        }

        if (observer != null) {
            observer.onRowComplete(currentRow, feedbacks);
        }

        boolean won = guess.equals(answer);

        if (won) {
            gameOver = true;
            if (observer != null) observer.onGameOver(true, currentRow + 1);
        } else if (currentRow >= maxRows - 1) {
            gameOver = true;
            if (observer != null) observer.onGameOver(false, -1);
        } else {
            currentRow++;
        }

        return true;
    }

    private boolean isRowFull(Tile[] row) {
        for (Tile t : row) {
            if (t.isEmpty()) return false;
        }
        return true;
    }

    private boolean checkHardModeConstraints(String guess) {
        // Hard mode: 必须使用之前反馈中标记为 CORRECT 和 PRESENT 的字母
        Tile[] prevRow = board[currentRow - 1];
        for (int c = 0; c < wordLength; c++) {
            char prevLetter = prevRow[c].letter;
            Tile.Feedback feedback = prevRow[c].feedback;

            if (feedback == Tile.Feedback.CORRECT) {
                if (guess.charAt(c) != prevLetter) return false;
            } else if (feedback == Tile.Feedback.PRESENT) {
                if (guess.charAt(c) == prevLetter) return false; // 不能放同一个位置
                boolean found = false;
                for (int i = 0; i < wordLength; i++) {
                    if (i != c && guess.charAt(i) == prevLetter) { found = true; break; }
                }
                if (!found) return false;
            }
        }
        return true;
    }

    private Tile.Feedback[] computeFeedback(String guess, String target) {
        Tile.Feedback[] result = new Tile.Feedback[wordLength];
        // 防御：任一为空/长度不符时全灰返回，避免数组越界
        if (guess == null || target == null
                || guess.length() != wordLength || target.length() != wordLength) {
            for (int i = 0; i < wordLength; i++) {
                result[i] = Tile.Feedback.ABSENT;
            }
            return result;
        }
        char[] answerChars = target.toCharArray();
        char[] guessChars = guess.toCharArray();

        // 初始化
        for (int i = 0; i < wordLength; i++) {
            result[i] = Tile.Feedback.ABSENT;
        }

        // 标记 GREEDY: 先标 CORRECT
        boolean[] answerUsed = new boolean[wordLength];
        for (int i = 0; i < wordLength; i++) {
            if (guessChars[i] == answerChars[i]) {
                result[i] = Tile.Feedback.CORRECT;
                answerUsed[i] = true;
            }
        }

        // 再标 PRESENT
        for (int i = 0; i < wordLength; i++) {
            if (result[i] == Tile.Feedback.CORRECT) continue;
            for (int j = 0; j < wordLength; j++) {
                if (!answerUsed[j] && guessChars[i] == answerChars[j]) {
                    result[i] = Tile.Feedback.PRESENT;
                    answerUsed[j] = true;
                    break;
                }
            }
        }

        return result;
    }

    // Hard Mode 校验是否排除了 PRESENT 字母的位置
    public boolean isHardModeViolation(String guess) {
        if (currentRow == 0 || !hardMode) return false;
        return !checkHardModeConstraints(guess);
    }

    /** 仅用于恢复存档时直接跳到某行 */
    public void setCurrentRowDirectly(int row) {
        if (row >= 0 && row < maxRows) currentRow = row;
    }

    public void recycle() {
        gameOver = false;
        initBoard();
        currentRow = 0;
    }
}
