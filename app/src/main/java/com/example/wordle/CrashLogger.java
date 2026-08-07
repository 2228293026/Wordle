package com.example.wordle;

import android.content.Context;
import android.os.Environment;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileWriter;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 独立崩溃日志工具（零业务依赖，复制到任意 Android 项目即可用）。
 *
 * 功能：
 *  1. 全局捕获未处理异常，把堆栈写入日志文件（避免闪退后无从查起）
 *  2. log() 记录普通运行日志（带时间戳）
 *  3. readLog() 读取日志内容，方便查看/发送
 *  4. clear() 清空日志
 *
 * 用法：
 *  在 Application 或第一个 Activity 的 onCreate 最前面调用：
 *      CrashLogger.install(this);
 *  之后随便调用：
 *      CrashLogger.log("xxx");
 *      String log = CrashLogger.readLog();
 */
public class CrashLogger {

    private static final String TAG = "CrashLogger";
    private static final String DEFAULT_FILE = "app_crash.log";

    private static File logFile;
    private static boolean installed = false;
    private static boolean silent = false;

    private CrashLogger() {
    }

    /**
     * 安装全局崩溃捕获，并记录启动标记。
     * 可重复调用（幂等）。
     * 日志路径：优先 /sdcard 根目录（文件管理器直接可见），写不了再回退应用内部目录。
     */
    public static synchronized void install(Context context) {
        if (installed) return;
        installed = true;
        try {
            // 优先 /sdcard/（= Environment.getExternalStorageDirectory()）
            File sdcard = Environment.getExternalStorageDirectory();
            if (sdcard != null) {
                File candidate = new File(sdcard, DEFAULT_FILE);
                // 写入测试：能写就用 sdcard，写不了立刻回退内部
                FileWriter test = new FileWriter(candidate, true);
                test.close();
                logFile = candidate;
            }
        } catch (Exception e) {
            Log.w(TAG, "sdcard 不可写，回退内部目录: " + e.getMessage());
        }
        if (logFile == null) {
            // 兜底：应用专属外部目录（文件管理器可见，无需权限）
            // /storage/emulated/0/Android/data/<包名>/files/app_crash.log
            File dir = context.getExternalFilesDir(null);
            if (dir == null) {
                dir = context.getFilesDir(); // 最后兜底：内部目录
            }
            logFile = new File(dir, DEFAULT_FILE);
        }
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread t, Throwable e) {
                String stack = stackToString(e);
                append("CRASH on thread [" + t.getName() + "] " + t.getId() + "\n" + stack);
                Log.e(TAG, "Uncaught exception on " + t.getName(), e);
                // 常规闪退路径：写日志后结束进程
                android.os.Process.killProcess(android.os.Process.myPid());
                System.exit(10);
            }
        });
        append("=== App started ===");
    }

    /** 记录一条日志（同时打印到 Logcat） */
    public static void log(String msg) {
        append(msg);
        Log.d(TAG, msg);
    }

    /** 记录一条日志（只写文件，不打 Logcat） */
    public static void logSilently(String msg) {
        boolean old = silent;
        silent = true;
        append(msg);
        silent = old;
    }

    /** 读取整个日志文件，没有则返回空串 */
    public static String readLog() {
        if (logFile == null || !logFile.exists()) return "";
        StringBuilder sb = new StringBuilder();
        BufferedReader br = null;
        try {
            br = new BufferedReader(new InputStreamReader(new FileInputStream(logFile)));
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
        } catch (Exception e) {
            Log.e(TAG, "read log failed", e);
        } finally {
            if (br != null) {
                try { br.close(); } catch (Exception ignored) {}
            }
        }
        return sb.toString();
    }

    /** 清空日志 */
    public static void clear() {
        if (logFile == null) return;
        try {
            FileWriter fw = new FileWriter(logFile, false);
            fw.write("");
            fw.flush();
            fw.close();
        } catch (Exception e) {
            Log.e(TAG, "clear log failed", e);
        }
    }

    /** 当前日志文件路径，未初始化返回 null */
    public static String getLogPath() {
        return (logFile != null) ? logFile.getAbsolutePath() : null;
    }

    private static void append(String text) {
        if (logFile == null) return;
        FileWriter fw = null;
        try {
            fw = new FileWriter(logFile, true);
            String ts = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                    .format(new Date());
            fw.write("[" + ts + "] " + text + "\n");
            fw.flush();
        } catch (Exception e) {
            if (!silent) Log.e(TAG, "write log failed", e);
        } finally {
            if (fw != null) {
                try { fw.close(); } catch (Exception ignored) {}
            }
        }
    }

    private static String stackToString(Throwable e) {
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        e.printStackTrace(pw);
        pw.flush();
        return sw.toString();
    }
}
