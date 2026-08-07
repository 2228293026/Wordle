package com.example.wordle;

import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;

public class ShakeAnimationHelper {

    public static void shake(final View v) {
        if (v == null) return;
        v.clearAnimation();
        v.setAlpha(0f);
        v.setScaleX(0.95f);
        v.setScaleY(0.95f);

        // 脉冲弹簧效果：使用手动逐帧方式，兼容所有 API
        v.animate()
                .alpha(1f)
                .scaleX(1.02f)
                .scaleY(1f)
                .setDuration(120)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        if (v == null) return;
                        v.animate()
                                .scaleX(0.98f)
                                .scaleY(0.98f)
                                .setDuration(70)
                                .setInterpolator(new AccelerateDecelerateInterpolator())
                                .withEndAction(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (v == null) return;
                                        v.animate()
                                                .scaleX(1f)
                                                .scaleY(1f)
                                                .setDuration(90)
                                                .setInterpolator(new AccelerateDecelerateInterpolator())
                                                .start();
                                    }
                                })
                                .start();
                    }
                })
                .start();
    }
}
