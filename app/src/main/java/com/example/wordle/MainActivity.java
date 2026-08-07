package com.example.wordle;
import android.animation.Animator;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import android.widget.Switch;


public class MainActivity extends Activity implements GameEngine.GameObserver {

    private static final String TAG = "Wordle";
    private static final String PREF_DAILY_DATE   = "last_daily_date_v2";
    private static final String PREF_SOLUTION     = "daily_solution_v2";
    private static final String PREF_GUESSES_JSON = "daily_guesses_json_v2";
    private static final String PREF_GAME_FINISHED= "daily_finished_v2";
    private static final String PREF_RANDOM_MODE  = "random_mode_v2";
    private static final String PREF_DIFFICULTY   = "difficulty_v2"; // easy/normal/hard

    private LinearLayout boardRoot, keyboardLayout;
    private TextView tvTimer, tvDate, tvModeLabel;
    private Button btnHelp, btnTheme, btnKeyboard;
    private EditText hiddenInput;

    private GameEngine engine;
    private Dictionary dict;
    private StatisticsManager stats;
    private ThemeManager theme;
    private KeyboardManager keyboard;
    private FeedbackMap feedbackMap = new FeedbackMap();
    private WordTranslator translator;
    private boolean randomMode = true;

    private FrameLayout[][] tileViews;
    private Tile[][] tileData;

    private boolean hardMode = false;
    private boolean animating = false;
    private String dailyAnswer = "";
    private boolean dailyFinished = false;
    private String difficulty = "normal"; // easy/normal/hard

    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        CrashLogger.install(this); // 全局崩溃日志（独立模块）
        setContentView(R.layout.activity_main);

        dict    = Dictionary.get(this);
        stats   = new StatisticsManager(this);
        theme   = new ThemeManager(this);
        keyboard= new KeyboardManager(theme);
        translator = WordTranslator.get(this);

        // 先读取存档，再绑定和刷新界面，避免启动时使用默认难度。
        SharedPreferences sp = getSharedPreferences("wordle_prefs", MODE_PRIVATE);
        difficulty = sp.getString(PREF_DIFFICULTY, "normal");
        if (!"easy".equals(difficulty) && !"hard".equals(difficulty)) {
            difficulty = "normal";
        }
        hardMode = "hard".equals(difficulty);
        randomMode = sp.getBoolean(PREF_RANDOM_MODE, true);

        bindViews();
        applyTheme();
        updateModeLabel();

        engine = new GameEngine(pickAnswer(), dict, this, getMaxRowsForDifficulty());
        engine.setHardMode(hardMode);

        buildBoard();
        buildKeyboard();
        // 旧版本存档格式不稳定，先清掉，避免启动时解析旧数据崩溃。
        getSharedPreferences("wordle_daily", MODE_PRIVATE).edit().remove(PREF_GUESSES_JSON).apply();
        restoreState();
        animateIn();
        startClock();

        // 等布局完成后再从存档刷新一次，避免首帧显示默认的普通模式。
        ui.post(new Runnable() {
            @Override public void run() {
                refreshModeLabelFromPrefs();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshModeLabelFromPrefs();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            refreshModeLabelFromPrefs();
        }
    }

    private int getMaxRowsForDifficulty() {
        if ("easy".equals(difficulty)) return 8;
        return 6; // normal / hard
    }

    private void bindViews() {
        boardRoot     = (LinearLayout) findViewById(R.id.board_root);
        keyboardLayout= (LinearLayout) findViewById(R.id.keyboard_root);
        tvTimer       = (TextView) findViewById(R.id.tv_timer);
        tvDate        = (TextView) findViewById(R.id.tv_date);
        tvModeLabel   = (TextView) findViewById(R.id.tv_mode_label);
        btnHelp       = (Button) findViewById(R.id.btn_help);
        btnTheme      = (Button) findViewById(R.id.btn_theme);
        btnKeyboard   = (Button) findViewById(R.id.btn_keyboard);
        hiddenInput   = (EditText) findViewById(R.id.hidden_input);

        btnHelp.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showHelp(); }
        });
        btnTheme.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSettings(); }
        });
        btnKeyboard.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleSystemKeyboard(); }
        });
        setupHiddenInput();
        updateModeLabel();
    }

    private void setupHiddenInput() {
        if (hiddenInput == null) return;
        hiddenInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                syncFromSystemInput(s);
            }
        });
        hiddenInput.setOnKeyListener(new View.OnKeyListener() {
            @Override public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_ENTER) {
                    if (engine != null && !engine.isGameOver() && !animating) {
                        virtualSubmit();
                    }
                    return true;
                }
                return false;
            }
        });
    }

    private boolean inputSyncing = false;

    private void syncFromSystemInput(Editable s) {
        if (inputSyncing) return; // 防止 setText 触发回调导致无限递归
        inputSyncing = true;
        try {
            if (engine == null || engine.isGameOver() || animating) {
                if (hiddenInput != null && hiddenInput.length() > 0) {
                    hiddenInput.setText("");
                }
                return;
            }
            String text = s == null ? "" : s.toString();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < text.length(); i++) {
                char ch = text.charAt(i);
                if (ch >= 'a' && ch <= 'z') sb.append((char) (ch - 32));
                else if (ch >= 'A' && ch <= 'Z') sb.append(ch);
            }
            String letters = sb.toString();
            if (letters.length() > 5) {
                letters = letters.substring(0, 5);
                if (hiddenInput != null) hiddenInput.setText(letters); // 同步截断
            }

            // 增量同步：与当前行对比，只处理差异
            int filled = engine.getFilledCountInCurrentRow();
            if (letters.length() == filled) return; // 无变化

            if (letters.length() > filled) {
                // 新增了字母
                for (int i = filled; i < letters.length(); i++) {
                    engine.inputLetter(letters.charAt(i));
                }
            } else {
                // 删除了字母
                int diff = filled - letters.length();
                for (int i = 0; i < diff; i++) {
                    engine.deleteLetter();
                }
            }
        } finally {
            inputSyncing = false;
        }
    }

    // ---- 虚拟键盘统一入口：输入/删除/提交，同步隐藏输入框 ----
    private void virtualInput(char c) {
        engine.inputLetter(c);
        if (hiddenInput != null) {
            inputSyncing = true;
            hiddenInput.setText(hiddenInput.getText() + String.valueOf(c));
            inputSyncing = false;
        }
    }

    private void virtualDelete() {
        engine.deleteLetter();
        if (hiddenInput != null) {
            inputSyncing = true;
            String cur = hiddenInput.getText().toString();
            if (cur.length() > 0) {
                hiddenInput.setText(cur.substring(0, cur.length() - 1));
            }
            inputSyncing = false;
        }
    }

    private void virtualSubmit() {
        engine.submit();
        if (hiddenInput != null) {
            inputSyncing = true;
            hiddenInput.setText("");
            inputSyncing = false;
        }
    }

    private boolean systemKeyboardOn = false;

    private void toggleSystemKeyboard() {
        if (hiddenInput == null) return;
        final InputMethodManager imm =
                (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm == null) return;

        if (systemKeyboardOn) {
            // 当前是系统输入法 → 收起，回到虚拟键盘
            imm.hideSoftInputFromWindow(hiddenInput.getWindowToken(), 0);
            hiddenInput.clearFocus();
            systemKeyboardOn = false;
            Toast.makeText(this, "虚拟键盘模式", Toast.LENGTH_SHORT).show();
        } else {
            // 当前是虚拟键盘 → 弹出系统输入法
            hiddenInput.requestFocus();
            ui.postDelayed(new Runnable() {
                @Override public void run() {
                    if (hiddenInput == null) return;
                    imm.showSoftInput(hiddenInput, 0);
                    systemKeyboardOn = true;
                }
            }, 150);
            Toast.makeText(this, "系统输入法模式：直接打字即可", Toast.LENGTH_SHORT).show();
        }
    }

    private String pickAnswer() {
        randomMode = getSharedPreferences("wordle_prefs", MODE_PRIVATE)
                .getBoolean(PREF_RANDOM_MODE, true); // 默认随机
        if (randomMode) {
            // 随机模式：每次都是新词
            String ans = dict.getRandomAnswer();
            dailyFinished = false;
            dailyAnswer = ans;
            return ans;
        }
        // 每日模式：同一天同一个词
        SharedPreferences p = getSharedPreferences("wordle_daily", MODE_PRIVATE);
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        String saved = p.getString(PREF_DAILY_DATE, "");
        if (today.equals(saved)) {
            String ans = p.getString(PREF_SOLUTION, "");
            // 防御：旧版本可能存过空/非法答案，检测到就重新生成并覆盖
            if (ans == null || ans.length() != 5 || !ans.matches("[A-Z]{5}")) {
                ans = dict.getDailyAnswer(dayOffset());
                p.edit().putString(PREF_SOLUTION, ans).apply();
            }
            dailyAnswer = ans;
            return ans;
        }
        String ans = dict.getDailyAnswer(dayOffset());
        p.edit()
         .putString(PREF_DAILY_DATE, today)
         .putString(PREF_SOLUTION, ans)
         .putString(PREF_GUESSES_JSON, "")
         .putBoolean(PREF_GAME_FINISHED, false)
         .apply();
        dailyFinished = false;
        dailyAnswer = ans;
        return ans;
    }

    private int dayOffset() {
        return (int) ((System.currentTimeMillis() / 86400000L) % 1000);
    }

    private void applyTheme() {
        ThemeManager.ColorInfo c = theme.getCurrent();
        getWindow().getDecorView().setBackgroundColor(c.background);
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            getWindow().setStatusBarColor(c.background);
            getWindow().setNavigationBarColor(c.background);
        }
        boardRoot.setBackgroundColor(c.background);
        keyboardLayout.setBackgroundColor(c.background);
        tvTimer.setTextColor(c.textColor);
        tvDate.setTextColor(c.textColor);
        TextView tvTitle = (TextView) findViewById(R.id.tv_title);
        if (tvTitle != null) tvTitle.setTextColor(c.textColor);
        btnHelp.setTextColor(c.textColor);
        btnTheme.setTextColor(c.textColor);
    }

    private static int adjustAlpha(int color, float alpha) {
        int a = Math.round(alpha * 255);
        return (a << 24) | (color & 0x00FFFFFF);
    }

    // ---- 棋盘 ----
    private void buildBoard() {
        boardRoot.removeAllViews();
        int size = 5;
        int rows = engine.getMaxRows();
        tileViews = new FrameLayout[rows][size];
        tileData = new Tile[rows][size];
        int screen = getResources().getDisplayMetrics().widthPixels;
        int padHor = dp(12);
        int gap   = dp(4);
        int ts    = (screen - padHor * 2 - gap * (size - 1)) / size;

        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            for (int c = 0; c < size; c++) {
                FrameLayout tile = createTile(ts);
                tileViews[r][c] = tile;
                tileData[r][c]  = new Tile();
                row.addView(tile);
            }
            boardRoot.addView(row);
        }
    }

    private FrameLayout createTile(int size) {
        FrameLayout f = new FrameLayout(this);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(size, size);
        int mg = dp(2);
        p.setMargins(mg, mg, mg, mg);
        f.setLayoutParams(p);
        f.setPadding(0, 0, 0, 0);

        TextView tv = new TextView(this);
        tv.setGravity(android.view.Gravity.CENTER);
        tv.setTextSize(26);
        tv.setTextColor(theme.getCurrent().textColor);
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        f.setTag(tv); // 缓存 TextView 引用
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        f.addView(tv, tp);

        f.setBackgroundResource(R.drawable.tile_empty_bg);
        return f;
    }

    private void setTileEmpty(int r, int c) {
        FrameLayout f = tileViews[r][c];
        TextView tv = (TextView) f.getTag();
        if (tv == null) return;
        tv.setText("");
        tv.setTextColor(theme.getCurrent().textColor);
        f.setBackgroundResource(R.drawable.tile_empty_bg);
    }

    private void setTileFilled(int r, int c, char ch) {
        FrameLayout f = tileViews[r][c];
        TextView tv = (TextView) f.getTag();
        if (tv == null) return;
        tv.setText(String.valueOf(ch));
        tv.setTextColor(Color.WHITE);
        f.setBackgroundResource(R.drawable.tile_filled_bg);
    }

    private void setTileRevealed(int r, int c, char ch, Tile.Feedback fb) {
        FrameLayout f = tileViews[r][c];
        TextView tv = (TextView) f.getTag();
        if (tv == null) return;
        tv.setText(String.valueOf(ch));
        tv.setTextColor(Color.WHITE);
        int color = theme.getFeedbackColor(feedbackToInt(fb));
        android.graphics.drawable.GradientDrawable gd =
                new android.graphics.drawable.GradientDrawable();
        gd.setColor(color);
        gd.setCornerRadius(dp(6));
        f.setBackgroundDrawable(gd);
    }

    private int feedbackToInt(Tile.Feedback fb) {
        if (fb == Tile.Feedback.CORRECT)  return ThemeManager.FEEDBACK_CORRECT;
        if (fb == Tile.Feedback.PRESENT)  return ThemeManager.FEEDBACK_PRESENT;
        return ThemeManager.FEEDBACK_ABSENT;
    }

    // ---- 键盘 ----
    private void buildKeyboard() {
        keyboardLayout.removeAllViews();
        char[][] layout = keyboard.getLayout();

        for (char[] rowArr : layout) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER);
            LinearLayout.LayoutParams rp =
                    new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            rp.setMargins(0, dp(2), 0, dp(2));
            row.setLayoutParams(rp);

            int screen = (keyboardLayout.getWidth() > 0)
                    ? keyboardLayout.getWidth()
                    : getResources().getDisplayMetrics().widthPixels;
            int keyH = dp(44);
            int sideMargin = dp(8);
            int innerGap  = dp(3);
            int w = (screen - sideMargin * 2 - innerGap * (rowArr.length - 1)) / rowArr.length;

            for (char c : rowArr) { makeKey(row, c, w, keyH); }
            keyboardLayout.addView(row);
        }

        // ENTER / DEL 行
        LinearLayout fnRow = new LinearLayout(this);
        fnRow.setOrientation(LinearLayout.HORIZONTAL);
        fnRow.setGravity(android.view.Gravity.CENTER);
        LinearLayout.LayoutParams fpl =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        fpl.setMargins(dp(8), dp(4), dp(8), dp(8));
        fnRow.setLayoutParams(fpl);

        int screen = getResources().getDisplayMetrics().widthPixels;
        int delW = (screen - dp(8) * 2 - dp(4) * 2) / 5;
        int enterW = delW * 2;

        Button del = makeFuncKey("DEL", delW, dp(44));
        del.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!engine.isGameOver() && !animating) {
                    virtualDelete();
                    vibrate(10);
                }
            }
        });

        Button enter = makeFuncKey("ENTER", enterW, dp(44));
        enter.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!engine.isGameOver() && !animating) {
                    virtualSubmit();
                    vibrate(15);
                }
            }
        });

        LinearLayout.LayoutParams spaceLp =
                new LinearLayout.LayoutParams(delW, ViewGroup.LayoutParams.MATCH_PARENT);

        View space1 = new View(this);
        space1.setLayoutParams(new LinearLayout.LayoutParams(spaceLp));
        View space2 = new View(this);
        space2.setLayoutParams(new LinearLayout.LayoutParams(spaceLp));
        View space3 = new View(this);
        space3.setLayoutParams(new LinearLayout.LayoutParams(spaceLp));

        fnRow.addView(space1);
        fnRow.addView(del);
        fnRow.addView(space2);
        fnRow.addView(enter);
        fnRow.addView(space3);
        keyboardLayout.addView(fnRow);
    }

    private Button makeKey(LinearLayout parent, char c, int w, int h) {
        Button b = makeKeyButton(String.valueOf(c), w, h);
        final char cc = c;
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!engine.isGameOver() && !animating) {
                    virtualInput(cc);
                    vibrate(10);
                }
            }
        });
        b.setTag(R.id.key_char, c);
        recolorKey(b, c);
        parent.addView(b);
        return b;
    }

    private Button makeFuncKey(String text, int w, int h) {
        Button b = new Button(this);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(2), dp(2), dp(2), dp(2));
        b.setLayoutParams(p);
        b.setText(text);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setBackgroundResource(R.drawable.key_bg);
        b.setTextColor(Color.WHITE);
        b.setTypeface(null, android.graphics.Typeface.BOLD);
        return b;
    }

    private Button makeKeyButton(String text, int w, int h) {
        Button b = new Button(this);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(2), dp(2), dp(2), dp(2));
        b.setLayoutParams(p);
        b.setText(text);
        b.setTextSize(16);
        b.setAllCaps(false);
        b.setBackgroundResource(R.drawable.key_bg);
        b.setTextColor(Color.WHITE);
        b.setTypeface(null, android.graphics.Typeface.BOLD);
        return b;
    }

    private void recolorKey(Button b, char c) {
        int color = keyboard.getKeyColor(c);
        android.graphics.drawable.GradientDrawable gd =
                new android.graphics.drawable.GradientDrawable();
        gd.setColor(color);
        gd.setCornerRadius(dp(6));
        b.setBackgroundDrawable(gd);
        b.setTextColor(isDarkColor(color) ? Color.WHITE : Color.BLACK);
    }

    private boolean isDarkColor(int color) {
        int r = Color.red(color);
        int g = Color.green(color);
        int b = Color.blue(color);
        float lum = 0.299f * r + 0.587f * g + 0.114f * b;
        return lum < 150f;
    }

    private int brightness(int color) {
        return Color.red(color) + Color.green(color) + Color.blue(color);
    }

    private void updateKeyColors() {
        for (int i = 0; i < keyboardLayout.getChildCount(); i++) {
            View g = keyboardLayout.getChildAt(i);
            if (g instanceof LinearLayout) {
                LinearLayout row = (LinearLayout) g;
                for (int j = 0; j < row.getChildCount(); j++) {
                    View v = row.getChildAt(j);
                    if (v instanceof Button) {
                        Button b = (Button) v;
                        Object tag = b.getTag(R.id.key_char);
                        if (tag instanceof Character) {
                            recolorKey(b, (Character) tag);
                        }
                    }
                }
            }
        }
    }

    private void vibrate(long ms) {
        try {
            android.os.Vibrator v = (android.os.Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (v != null) {
                v.vibrate(ms);
            }
        } catch (Exception ignored) {}
    }

    // ---- 物理键盘 ----
    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (engine.isGameOver() || animating) return super.onKeyUp(keyCode, event);
        // 系统输入法激活时，按键交给 EditText 处理，避免退格双删
        if (hiddenInput != null && hiddenInput.hasFocus()) {
            return super.onKeyUp(keyCode, event);
        }
        if (keyCode == KeyEvent.KEYCODE_DEL) {
            virtualDelete(); return true;
        }
        if (keyCode == KeyEvent.KEYCODE_ENTER) {
            virtualSubmit(); return true;
        }
        char c = (char) event.getUnicodeChar();
        if (c >= 'a' && c <= 'z') { virtualInput(Character.toUpperCase(c)); return true; }
        if (c >= 'A' && c <= 'Z') { virtualInput(c); return true; }
        return super.onKeyUp(keyCode, event);
    }

    // ---- 游戏回调 ----
    @Override public void onTileUpdated(int row, int col, Tile tile) {
        // 同步镜像数据（字母/状态/反馈），否则提交后重绘会丢字母
        tileData[row][col].letter = tile.letter;
        tileData[row][col].state = tile.state;
        tileData[row][col].feedback = tile.feedback;

        FrameLayout f = tileViews[row][col];
        TextView tv = (TextView) f.getTag();
        if (tv == null) return;
        tv.setText(String.valueOf(tile.letter));

        if (tile.isEmpty()) {
            setTileEmpty(row, col);
        } else if (tile.isRevealed()) {
            setTileRevealed(row, col, tile.letter, tile.feedback);
        } else {
            setTileFilled(row, col, tile.letter);
        }
    }

    @Override public void onRowComplete(int row, Tile.Feedback[] feedbacks) {
        final int revealRow = row;
        final Tile.Feedback[] revealFeedbacks = feedbacks;
        for (int c = 0; c < 5; c++) {
            tileData[row][c].state = Tile.State.REVEALED;
            tileData[row][c].feedback = feedbacks[c];
            feedbackMap.update(tileData[row][c].letter, feedbackToInt(feedbacks[c]));
            keyboard.updateKeyColor(tileData[row][c].letter, feedbackToInt(feedbacks[c]));
        }
        animateRevealRow(revealRow, revealFeedbacks, new Runnable() {
            @Override public void run() {
                updateKeyColors();
                persistDaily();
            }
        });
    }

    @Override public void onGameOver(boolean won, int guessCount) {
        final boolean finalWon = won;
        final int finalGuessCount = guessCount;
        dailyFinished = true;
        stats.recordGame(won, won ? guessCount : -1, hardMode);
        persistDaily();
        ui.postDelayed(new Runnable() {
            @Override public void run() {
                showEndDialog(finalWon, finalWon ? finalGuessCount : -1);
            }
        }, 1200);
    }

    @Override public void onInvalidWord() {
        shakeCurrentRow();
        Toast.makeText(this, "不在词库中", Toast.LENGTH_SHORT).show();
    }

    @Override public void onNotEnoughLetters() {
        shakeCurrentRow();
        Toast.makeText(this, "请输入 5 个字母", Toast.LENGTH_SHORT).show();
    }

    // ---- 动画 ----
    private void animateRevealRow(final int row, final Tile.Feedback[] fbs, final Runnable done) {
        animating = true;
        AnimatorSet set = new AnimatorSet();
        java.util.ArrayList<Animator> list = new java.util.ArrayList<Animator>();

        for (int c = 0; c < 5; c++) {
            final int cc = c;
            AnimatorSet pair = new AnimatorSet();
            pair.playSequentially(
                    ObjectAnimator.ofFloat(tileViews[row][cc], "rotationX", 0f, 90f).setDuration(150),
                    ObjectAnimator.ofFloat(tileViews[row][cc], "rotationX", -90f, 0f).setDuration(170)
            );
            pair.addListener(new Animator.AnimatorListener() {
                @Override public void onAnimationStart(Animator a) {}
                @Override public void onAnimationCancel(Animator a) {}
                @Override public void onAnimationRepeat(Animator a) {}
                @Override public void onAnimationEnd(Animator a) {
                    setTileRevealed(row, cc, tileData[row][cc].letter, fbs[cc]);
                }
            });
            list.add(pair);
            pair.setStartDelay((long) c * 180);
        }

        set.playTogether(list.toArray(new Animator[0]));
        set.setDuration(1200);
        set.addListener(new Animator.AnimatorListener() {
            @Override public void onAnimationStart(Animator a) {}
            @Override public void onAnimationCancel(Animator a) {}
            @Override public void onAnimationRepeat(Animator a) {}
            @Override public void onAnimationEnd(Animator a) {
                animating = false;
                if (done != null) done.run();
            }
        });
        set.start();
    }

    private void shakeCurrentRow() {
        int row = engine.getCurrentRow();
        if (row >= 0 && row < boardRoot.getChildCount()) {
            View rowView = boardRoot.getChildAt(row);
            ShakeAnimationHelper.shake(rowView);
        }
    }

    private void animateIn() {
        boardRoot.setAlpha(0f);
        boardRoot.setScaleX(0.92f);
        boardRoot.setScaleY(0.92f);
        boardRoot.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(420).setStartDelay(60)
                .setInterpolator(new DecelerateInterpolator()).start();

        keyboardLayout.setAlpha(0f);
        keyboardLayout.setTranslationY(20f);
        keyboardLayout.animate().alpha(1f).translationY(0f)
                .setDuration(420).setStartDelay(140).start();
    }

    private void showEndDialog(boolean won, int guessCount) {
        String title, msg;
        // 答案 + 中文翻译
        String translated = translator.translate(dailyAnswer);
        String answerLine = "答案：" + dailyAnswer
                + (translated.length() > 0 ? "  " + translated : "");

        if (won) {
            title = "恭喜！";
            String[] good = {"天才！","太强了！","不错！","可以的","惊险","有惊无险","不容易啊","终于！"};
            msg = (guessCount > 0 && guessCount <= engine.getMaxRows())
                    ? good[guessCount - 1] : "";
            msg += "\n" + guessCount + "/" + engine.getMaxRows() + "\n\n" + answerLine;
        } else {
            title = "游戏结束";
            msg = answerLine;
        }

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(msg)
                .setCancelable(false)
                .setPositiveButton("再来一局", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { restart(true); }
                })
                .setNegativeButton("统计", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { }
                })
                .setNeutralButton("设置", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { }
                })
                .create();

        // 覆盖"统计/设置"按钮的默认点击行为，防止结束弹窗被自动关闭导致卡死
        dialog.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface d) {
                if (dialog.getButton(AlertDialog.BUTTON_NEGATIVE) != null) {
                    dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            showStats();
                        }
                    });
                }
                if (dialog.getButton(AlertDialog.BUTTON_NEUTRAL) != null) {
                    dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            showSettings();
                        }
                    });
                }
            }
        });
        dialog.show();

        if (won) showConfetti();
    }

    private void showStats() {
        new AlertDialog.Builder(this)
                .setTitle("统计")
                .setMessage("场次：" + stats.getPlayed()
                        + "\n胜率：" + String.format("%.0f%%", stats.getWinPercent())
                        + "\n连胜：" + stats.getStreak()
                        + "\n顶峰：" + stats.getMaxStreak())
                .setPositiveButton("关闭", null)
                .setNeutralButton("清空", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        stats.reset();
                        Toast.makeText(MainActivity.this, "已清空", Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private void refreshAllTiles() {
        for (int r = 0; r < engine.getMaxRows(); r++) {
            for (int c = 0; c < 5; c++) {
                Tile t = tileData[r][c];
                if (t.isEmpty()) {
                    setTileEmpty(r, c);
                } else if (t.isRevealed()) {
                    setTileRevealed(r, c, t.letter, t.feedback);
                } else {
                    setTileFilled(r, c, t.letter);
                }
            }
        }
    }

    private void showSettings() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(24), dp(8), dp(24), dp(8));

        // 难度单选
        TextView diffLabel = new TextView(this);
        diffLabel.setText("难度");
        diffLabel.setTextColor(0xFFFFFFFF);
        diffLabel.setTextSize(16);
        layout.addView(diffLabel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final android.widget.RadioGroup rg = new android.widget.RadioGroup(this);
        rg.setOrientation(android.widget.RadioGroup.VERTICAL);
        final android.widget.RadioButton rbEasy = new android.widget.RadioButton(this);
        rbEasy.setText("简单（8 次机会）");
        final android.widget.RadioButton rbNormal = new android.widget.RadioButton(this);
        rbNormal.setText("普通（6 次机会）");
        final android.widget.RadioButton rbHard = new android.widget.RadioButton(this);
        rbHard.setText("困难（6 次 + 硬规则）");
        rg.addView(rbEasy);
        rg.addView(rbNormal);
        rg.addView(rbHard);
        if ("easy".equals(difficulty)) rbEasy.setChecked(true);
        else if ("hard".equals(difficulty)) rbHard.setChecked(true);
        else rbNormal.setChecked(true);

        // 点选难度立即生效并保存（不依赖"保存"按钮）
        rg.setOnCheckedChangeListener(new android.widget.RadioGroup.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.RadioGroup group, int checkedId) {
                String newDiff;
                if (rbEasy.isChecked()) newDiff = "easy";
                else if (rbHard.isChecked()) newDiff = "hard";
                else newDiff = "normal";
                if (!newDiff.equals(difficulty)) {
                    difficulty = newDiff;
                    hardMode = "hard".equals(difficulty);
                    engine.setHardMode(hardMode);
                    getSharedPreferences("wordle_prefs", MODE_PRIVATE)
                            .edit().putString(PREF_DIFFICULTY, difficulty).commit();
                    refreshModeLabelFromPrefs();
                    String diffName = "easy".equals(difficulty) ? "简单" :
                            ("hard".equals(difficulty) ? "困难" : "普通");
                    // 棋盘空 → 立即重建应用新行数；否则下一局生效
                    boolean boardEmpty = engine.getCurrentRow() == 0
                            && engine.getFilledCountInCurrentRow() == 0
                            && !engine.isGameOver();
                    if (boardEmpty) {
                        restart(false);
                        Toast.makeText(MainActivity.this,
                            "难度：" + diffName + "，棋盘已更新", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(MainActivity.this,
                            "难度：" + diffName + "（下一局生效）", Toast.LENGTH_SHORT).show();
                    }
                }
            }
        });
        layout.addView(rg, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 说明文字（难度）
        TextView desc = new TextView(this);
        desc.setText("简单=更多机会；普通=标准规则；困难=必须复用提示字母，黄字不能放回原位。难度在下一局生效。");
        desc.setTextColor(0xFFAAAAAA);
        desc.setTextSize(13);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(8);
        layout.addView(desc, dlp);

        // 开关行：随机单词
        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setGravity(android.view.Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams row2lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        row2lp.topMargin = dp(12);
        row2.setLayoutParams(row2lp);

        TextView label2 = new TextView(this);
        label2.setText("随机单词 (每局不同)");
        label2.setTextColor(0xFFFFFFFF);
        label2.setTextSize(16);
        row2.addView(label2, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final Switch sw2 = new Switch(this);
        sw2.setChecked(randomMode);
        row2.addView(sw2);

        layout.addView(row2, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 说明文字（随机单词）
        TextView desc2 = new TextView(this);
        desc2.setText("开启：每次都是新单词；关闭：每日挑战（同一天同词）。");
        desc2.setTextColor(0xFFAAAAAA);
        desc2.setTextSize(13);
        LinearLayout.LayoutParams dlp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp2.topMargin = dp(8);
        layout.addView(desc2, dlp2);

        new AlertDialog.Builder(this)
                .setTitle("设置")
                .setView(layout)
                .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String newDiff;
                        if (rbEasy.isChecked()) newDiff = "easy";
                        else if (rbHard.isChecked()) newDiff = "hard";
                        else newDiff = "normal";
                        difficulty = newDiff;
                        hardMode = "hard".equals(difficulty);
                        engine.setHardMode(hardMode);
                        randomMode = sw2.isChecked();
                        getSharedPreferences("wordle_prefs", MODE_PRIVATE)
                                .edit()
                                .putString(PREF_DIFFICULTY, difficulty)
                                .putBoolean(PREF_RANDOM_MODE, randomMode)
                                .commit();
                        refreshModeLabelFromPrefs();
                        String diffName = "easy".equals(difficulty) ? "简单" :
                                ("hard".equals(difficulty) ? "困难" : "普通");
                        // 棋盘还是空的（当前局未开始）→ 立即应用新难度，不用等下一局
                        boolean boardEmpty = engine.getCurrentRow() == 0
                                && engine.getFilledCountInCurrentRow() == 0
                                && !engine.isGameOver();
                        if (boardEmpty) {
                            restart(false);
                            Toast.makeText(MainActivity.this,
                                "难度：" + diffName + "，棋盘已更新", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(MainActivity.this,
                                "难度：" + diffName + "（下一局生效）", Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void refreshModeLabelFromPrefs() {
        String savedDifficulty = getSharedPreferences("wordle_prefs", MODE_PRIVATE)
                .getString(PREF_DIFFICULTY, "normal");
        if (!"easy".equals(savedDifficulty) && !"hard".equals(savedDifficulty)) {
            savedDifficulty = "normal";
        }
        difficulty = savedDifficulty;
        hardMode = "hard".equals(difficulty);
        updateModeLabel();
    }

    private void updateModeLabel() {
        if (tvModeLabel == null) return;
        if ("easy".equals(difficulty)) {
            tvModeLabel.setText("简单 8次");
            tvModeLabel.setTextColor(0xFF4CAF50);
        } else if ("hard".equals(difficulty)) {
            tvModeLabel.setText("困难 Hard");
            tvModeLabel.setTextColor(0xFFFF4444);
        } else {
            tvModeLabel.setText("普通 6次");
            tvModeLabel.setTextColor(0xFF4CAF50);
        }
    }

    private void showHelp() {
        new AlertDialog.Builder(this)
                .setTitle("玩法说明")
                .setMessage(
                        "【基本玩法】\n" +
                        "猜一个 5 字母单词，默认 6 次机会。\n\n" +
                        "【颜色含义】\n" +
                        "绿 = 字母和位置都对\n" +
                        "黄 = 字母对，但位置错\n" +
                        "灰 = 字母不在答案中\n\n" +
                        "【输入方式】\n" +
                        "1. 点下方虚拟键盘，或点顶部「键盘」切换系统输入法\n" +
                        "2. 打完 5 个字母点 ENTER 提交\n" +
                        "3. 不在词库中的词无法提交\n\n" +
                        "【难度怎么调】\n" +
                        "点顶部「设置」→ 选难度 → 保存。\n" +
                        "简单=8次机会；普通=6次（推荐）；\n" +
                        "困难=必须复用提示字母，黄字不能放回原位。\n" +
                        "难度在下一局生效。")
                .setPositiveButton("开始游戏！", null)
                .show();
    }

    private void restart(boolean keep) {
        dailyFinished = false;
        dailyAnswer = pickAnswer();
        // 重建引擎：recycle 不换答案，随机模式下必须重新生成；按难度设置行数
        difficulty = getSharedPreferences("wordle_prefs", MODE_PRIVATE)
                .getString(PREF_DIFFICULTY, "normal");
        if (!"easy".equals(difficulty) && !"hard".equals(difficulty)) {
            difficulty = "normal";
        }
        hardMode = "hard".equals(difficulty);
        updateModeLabel();
        engine = new GameEngine(dailyAnswer, dict, this, getMaxRowsForDifficulty());
        engine.setHardMode(hardMode);
        boardRoot.removeAllViews();
        buildBoard();
        // 清空键盘反馈色（KeyboardManager 内部那份），否则上一局颜色残留
        keyboard.clearColors();
        feedbackMap.clear();
        updateKeyColors();
        // 同步隐藏输入框：新局当前行为空，EditText 必须清空，否则旧字母会灌进新局
        syncHiddenInputToBoard();
        persistDaily();
        animateIn();
    }

    // 让隐藏输入框的内容与当前行格子一致（防止旧文本干扰/删不掉）
    private void syncHiddenInputToBoard() {
        if (hiddenInput == null) return;
        inputSyncing = true;
        StringBuilder sb = new StringBuilder();
        int row = engine.getCurrentRow();
        for (int c = 0; c < 5; c++) {
            Tile t = tileData[row][c];
            if (t != null && !t.isEmpty()) sb.append(t.letter);
        }
        hiddenInput.setText(sb.toString());
        inputSyncing = false;
    }

    // ---- 存档 ----
    private void persistDaily() {
        SharedPreferences p = getSharedPreferences("wordle_daily", MODE_PRIVATE);
        SharedPreferences.Editor e = p.edit();
        e.putString(PREF_SOLUTION, dailyAnswer);
        e.putBoolean(PREF_GAME_FINISHED, dailyFinished);

        ArrayList<String> rows = new ArrayList<String>();
        for (int r = 0; r < engine.getMaxRows(); r++) {
            StringBuilder sb = new StringBuilder();
            for (int c = 0; c < 5; c++) {
                Tile t = tileData[r][c];
                if (t.isEmpty()) {
                    sb.append("-");
                } else {
                    sb.append(t.letter).append('-');
                    if (t.feedback == Tile.Feedback.CORRECT)      sb.append("C");
                    else if (t.feedback == Tile.Feedback.PRESENT)  sb.append("P");
                    else                                           sb.append("A");
                }
                sb.append('|');
            }
            rows.add(sb.toString());
        }
        try {
            e.putString(PREF_GUESSES_JSON, new JSONObject()
                    .put("rows", new JSONArray(rows.toArray()))
                    .toString());
        } catch (JSONException ignored) {}
        e.apply();
    }

    private void restoreState() {
        SharedPreferences p = getSharedPreferences("wordle_daily", MODE_PRIVATE);
        String json = p.getString(PREF_GUESSES_JSON, "");
        if (TextUtils.isEmpty(json)) return;
        try {
            JSONObject obj = new JSONObject(json);
            JSONArray rows = obj.getJSONArray("rows");
            int lim = Math.min(rows.length(), engine.getMaxRows());
            for (int r = 0; r < lim; r++) {
                String row = rows.getString(r);
                String[] cells = row.split("\\|");
                int cnt = 0;
                for (int c = 0; c < Math.min(cells.length, 5); c++) {
                    if (cells[c].isEmpty() || cells[c].equals("-")) {
                        tileData[r][c].reset();
                        setTileEmpty(r, c);
                    } else {
                        char ch = cells[c].charAt(0);
                        char fb = cells[c].length() >= 3 ? cells[c].charAt(2) : 'A';
                        tileData[r][c].letter = ch;
                        tileData[r][c].state = Tile.State.FILLED;
                        switch (fb) {
                            case 'C':
                                tileData[r][c].feedback = Tile.Feedback.CORRECT;
                                tileData[r][c].state = Tile.State.REVEALED;
                                feedbackMap.update(ch, ThemeManager.FEEDBACK_CORRECT);
                                break;
                            case 'P':
                                tileData[r][c].feedback = Tile.Feedback.PRESENT;
                                tileData[r][c].state = Tile.State.REVEALED;
                                feedbackMap.update(ch, ThemeManager.FEEDBACK_PRESENT);
                                break;
                            default:
                                tileData[r][c].feedback = Tile.Feedback.ABSENT;
                                tileData[r][c].state = Tile.State.REVEALED;
                                feedbackMap.update(ch, ThemeManager.FEEDBACK_ABSENT);
                                break;
                        }
                        if (tileData[r][c].isRevealed()) setTileRevealed(r, c, ch, tileData[r][c].feedback);
                        else setTileFilled(r, c, ch);
                        cnt++;
                    }
                }
                if (cnt > 0) engine.setCurrentRowDirectly(r);
            }
            updateKeyColors();
            syncHiddenInputToBoard(); // 恢复进度后让输入框与当前行一致
            if (p.getBoolean(PREF_GAME_FINISHED, false)) dailyFinished = true;
        } catch (JSONException ignored) {}
    }

    private void showConfetti() {
        final ViewGroup root = (ViewGroup) findViewById(android.R.id.content);
        int[] palette = {
                0xFF6AAA64, 0xFFC9B458, 0xFF787C7E, 0xFFF5793A,
                0xFF85C0F9, 0xFFA4AEC4, 0xFFE91E63, 0xFFFF9800
        };
        int count = 50;
        for (int i = 0; i < count; i++) {
            final ImageView iv = new ImageView(this);
            int color = palette[(int) (Math.random() * palette.length)];
            iv.setBackgroundColor(color);
            ViewGroup.LayoutParams p = new ViewGroup.LayoutParams(dp(10), dp(10));
            iv.setLayoutParams(p);
            iv.setX((float) (Math.random() * getResources().getDisplayMetrics().widthPixels));
            iv.setY(-dp(20));
            root.addView(iv);
            iv.animate()
                    .y(getResources().getDisplayMetrics().heightPixels + 50)
                    .setStartDelay((long) (Math.random() * 600))
                    .setDuration((long) (1800 + Math.random() * 2000))
                    .alpha(0)
                    .setInterpolator(new AccelerateInterpolator())
                    .withEndAction(new Runnable() {
                        @Override public void run() {
                            if (iv.getParent() != null) ((ViewGroup) iv.getParent()).removeView(iv);
                        }
                    })
                    .start();
        }
    }

    private void startClock() {
        final Handler h = new Handler(Looper.getMainLooper());
        h.post(new Runnable() {
            @Override public void run() {
                String time = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
                String date = new SimpleDateFormat("yyyy/MM/dd", Locale.US).format(new Date());
                if (tvTimer != null) tvTimer.setText(time);
                if (tvDate != null) tvDate.setText(date);
                h.postDelayed(this, 1000);
            }
        });
    }

    private int dp(int d) {
        return (int) (d * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override public void onBackPressed() {
        if (dailyFinished || engine.isGameOver()) {
            showStats();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("退出？")
                .setMessage("今日进度已保存")
                .setPositiveButton("退出", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        persistDaily();
                        finish();
                    }
                })
                .setNegativeButton("继续", null)
                .show();
    }
}
