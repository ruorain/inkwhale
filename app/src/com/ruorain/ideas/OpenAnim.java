package com.ruorain.ideas;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.animation.AnticipateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 列表行 ↔ 详情页之间的「容器变换」动画。
 *
 * 展开：整页从被点那一行的位置和大小弹开，底色从卡片色过渡到页面色，
 *       内容分层错峰入场，列表行的标题同时飞进标题栏（带一点过冲）。
 * 收起：内容先化掉，只留标题，然后整页缩回列表那一行（先蓄力再缩，收得有点弹性）。
 *
 * 详情页的窗口主题是透明的（AppTheme.Card.*），所以动画期间底下的列表真的能透出来，
 * 看起来才像是「这一行被撑开」，而不是「整屏变色再弹出一张卡片」。
 */
final class OpenAnim {

    /** 展开时长：比常规 200ms 长一点，留出回弹空间 */
    private static final int EXPAND_MS = 300;
    /** 收起时长 */
    private static final int COLLAPSE_MS = 230;

    private OpenAnim() {}

    /**
     * 从某个控件（图标按钮、行等）打开二级页面：带上起点坐标，并关掉系统侧滑，
     * 让目标页面自己从那个位置撑开。
     */
    static void launch(android.app.Activity a, android.content.Intent i, View source) {
        putRect(i, source);
        a.startActivity(i);
        a.overridePendingTransition(0, 0);
    }

    /** 同上，但需要拿返回值 */
    static void launchForResult(android.app.Activity a, android.content.Intent i, View source, int requestCode) {
        putRect(i, source);
        a.startActivityForResult(i, requestCode);
        a.overridePendingTransition(0, 0);
    }

    /** 从已知矩形（比如刚关掉的底部面板里的某一行）开始展开 */
    static void launchFromRect(android.app.Activity a, android.content.Intent i, int[] rect) {
        if (rect != null) i.putExtra("animRect", rect);
        a.startActivity(i);
        a.overridePendingTransition(0, 0);
    }

    private static void putRect(android.content.Intent i, View source) {
        if (source == null || source.getWidth() <= 0) return;
        i.putExtra("animRect", rectInWindow(source));
    }

    /** 视图相对窗口的矩形（用布局坐标累加，不受按压缩放影响） */
    static int[] rectInWindow(View v) {
        if (v == null) return null;
        int x = 0;
        int y = 0;
        View cur = v;
        while (true) {
            x += cur.getLeft();
            y += cur.getTop();
            ViewParent p = cur.getParent();
            if (!(p instanceof View)) break;
            cur = (View) p;
        }
        int[] rootLoc = new int[2];
        cur.getLocationInWindow(rootLoc);
        return new int[]{x + rootLoc[0], y + rootLoc[1], v.getWidth(), v.getHeight()};
    }

    /** 展开前先把整页藏起来，避免第一帧闪一下全屏 */
    static void hideBeforeEnter(View root) {
        root.setAlpha(0f);
    }

    /**
     * 展开。
     *
     * @param root      页面根容器
     * @param titleView 收起时要留下的那个标题，也是标题飞行的落点（可为 null）
     * @param rect      起始矩形，窗口坐标 {left, top, w, h}
     * @param titleRect 列表行标题的矩形，窗口坐标（可为 null）
     * @param flyText   从列表行飞过来的标题文字（可为 null）
     * @param onDone    展开动画结束回调（可为 null）
     */
    static void enter(final Activity a, final LinearLayout root, final View titleView,
                      final int[] rect, final int[] titleRect, final String flyText,
                      final boolean dark, final Runnable onDone) {
        if (rect == null) {
            root.setAlpha(1f);
            if (onDone != null) onDone.run();
            return;
        }
        // 在第一帧绘制之前把初始状态摆好
        root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                if (root.getViewTreeObserver().isAlive()) {
                    root.getViewTreeObserver().removeOnPreDrawListener(this);
                }
                startEnter(a, root, titleView, rect, titleRect, flyText, dark, onDone);
                return true;
            }
        });
    }

    private static void startEnter(final Activity a, final LinearLayout root, final View titleView,
                                   final int[] rect, final int[] titleRect, final String flyText,
                                   final boolean dark, final Runnable onDone) {
        if (a.isFinishing() || root.getWidth() == 0) {
            root.setAlpha(1f);
            if (onDone != null) onDone.run();
            return;
        }
        final int[] loc = new int[2];
        root.getLocationInWindow(loc);

        final float sx = Math.max(0.03f, rect[2] / (float) root.getWidth());
        final float sy = Math.max(0.03f, rect[3] / (float) root.getHeight());
        final float tx = rect[0] - loc[0];
        final float ty = rect[1] - loc[1];

        // 起点正好压在那一行上：卡片色 + 14dp 圆角
        final GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setColor(Colors.surface(dark));
        bg.setCornerRadius(UI.dp(a, 14));
        root.setBackground(bg);
        root.setPivotX(0);
        root.setPivotY(0);
        root.setScaleX(sx);
        root.setScaleY(sy);
        root.setTranslationX(tx);
        root.setTranslationY(ty);
        root.setAlpha(1f);

        // 内容分层错峰入场：标题栏先到，正文跟上，状态行和工具条最后收尾
        final int[] delays = {0, 60, 110, 150};
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            int delay = delays[Math.min(i, delays.length - 1)];
            child.setAlpha(0f);
            child.setTranslationY(UI.dp(a, 8));
            child.animate()
                    .alpha(1f).translationY(0f)
                    .setStartDelay(delay)
                    .setDuration(240)
                    .setInterpolator(new OvershootInterpolator(1.05f))
                    .start();
        }

        // 底色卡片色 → 页面色，圆角 14dp → 0
        final int fromColor = Colors.surface(dark);
        final int toColor = Colors.bg(dark);
        final float radiusFrom = UI.dp(a, 14);
        final ArgbEvaluator ev = new ArgbEvaluator();
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(EXPAND_MS);
        va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator anim) {
                float f = (Float) anim.getAnimatedValue();
                bg.setColor((Integer) ev.evaluate(f, fromColor, toColor));
                bg.setCornerRadius(radiusFrom * (1f - f));
            }
        });
        va.start();

        // 整页弹开：过冲 → 回位
        root.animate()
                .scaleX(1f).scaleY(1f)
                .translationX(0f).translationY(0f)
                .setDuration(EXPAND_MS)
                .setInterpolator(new OvershootInterpolator(1.15f))
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        if (onDone != null) onDone.run();
                    }
                })
                .start();

        flyTitle(a, root, loc, titleView instanceof TextView ? (TextView) titleView : null, titleRect, flyText, dark);
    }

    /** 列表行的标题飞进标题栏，落位后换成真正的标题 */
    private static void flyTitle(Activity a, LinearLayout root, final int[] rootLoc,
                                 final TextView titleView, int[] titleRect, String flyText,
                                 boolean dark) {
        if (titleView == null || titleRect == null || flyText == null || flyText.isEmpty()) return;
        final TextView title = titleView;
        title.setAlpha(0f);

        final FrameLayout decor = (FrameLayout) a.getWindow().getDecorView();
        final int[] dloc = new int[2];
        decor.getLocationInWindow(dloc);

        final TextView fly = UI.text(a, flyText, 15f, Colors.text(dark));
        fly.setMaxLines(1);
        fly.setEllipsize(android.text.TextUtils.TruncateAt.END);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = titleRect[0] - dloc[0];
        lp.topMargin = titleRect[1] - dloc[1];
        decor.addView(fly, lp);

        // 目标位置用「没有缩放时」的布局算：整页此刻正在放大，
        // 直接读 getLocationInWindow 会拿到缩放后的坐标，标题会飞偏。
        final int[] rel = offsetIn(title, root);
        final float targetCx = rootLoc[0] + rel[0] + title.getWidth() / 2f;
        final float targetCy = rootLoc[1] + rel[1] + title.getHeight() / 2f;

        // 起点用列表行标题的矩形算，不看 fly 自己测出来的宽高
        // （刚 addView 完 getWidth() 还是 0，会把落点算偏半个标题宽）
        final float startCx = titleRect[0] + titleRect[2] / 2f;
        final float startCy = titleRect[1] + titleRect[3] / 2f;
        final float dx = targetCx - startCx;
        final float dy = targetCy - startCy;
        final float scale = fly.getTextSize() <= 0 ? 1f
                : Math.min(1f, title.getTextSize() / fly.getTextSize());

        fly.animate()
                .translationX(dx).translationY(dy)
                .scaleX(scale).scaleY(scale)
                .setDuration(EXPAND_MS)
                .setInterpolator(new OvershootInterpolator(1.1f))
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        ViewGroup p = (ViewGroup) fly.getParent();
                        if (p != null) p.removeView(fly);
                        title.setAlpha(1f);
                    }
                }).start();
    }

    /**
     * 收起：内容先化掉只留标题，然后整页缩回 rect 那一行。
     * 缩到一半时会先反向蓄一下力，收得有点弹性。
     */
    static void collapse(final Activity a, final LinearLayout root, final View titleView,
                         final int[] rect, final boolean dark, final Runnable onDone) {
        if (rect == null || root.getWidth() == 0 || a.isFinishing()) {
            if (onDone != null) onDone.run();
            return;
        }
        final int[] loc = new int[2];
        root.getLocationInWindow(loc);

        final float sx = Math.max(0.02f, rect[2] / (float) root.getWidth());
        final float sy = Math.max(0.02f, rect[3] / (float) root.getHeight());
        final float tx = rect[0] - loc[0];
        final float ty = rect[1] - loc[1];

        // 只留标题：从标题往上那条链保留，其它全部淡出
        fadeOutExcept(root, titleView, 120);

        final int fromColor = Colors.bg(dark);
        final int toColor = Colors.surface(dark);
        final GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setColor(fromColor);
        root.setBackground(bg);
        final float radiusTo = UI.dp(a, 14);
        final ArgbEvaluator ev = new ArgbEvaluator();
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(COLLAPSE_MS);
        va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator anim) {
                float f = (Float) anim.getAnimatedValue();
                bg.setColor((Integer) ev.evaluate(f, fromColor, toColor));
                bg.setCornerRadius(radiusTo * f);
            }
        });
        va.start();

        root.setPivotX(0);
        root.setPivotY(0);
        root.animate()
                .scaleX(sx).scaleY(sy)
                .translationX(tx).translationY(ty)
                .setDuration(COLLAPSE_MS)
                // 先反向一点点再缩，收得有弹性
                .setInterpolator(new DecelerateInterpolator(1.6f))
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        if (onDone != null) onDone.run();
                    }
                }).start();
    }

    /** 把 view 里除「通往 keep 的那条链」以外的子视图淡出；keep 为 null 时全淡出 */
    private static void fadeOutExcept(View view, View keep, int duration) {
        if (keep == null) {
            if (view instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) view;
                for (int i = 0; i < g.getChildCount(); i++) {
                    fadeOutExcept(g.getChildAt(i), null, duration);
                }
            } else {
                view.animate().alpha(0f).setDuration(duration).start();
            }
            return;
        }
        if (view == keep) return;
        if (view instanceof ViewGroup && isAncestorOf(view, keep)) {
            ViewGroup g = (ViewGroup) view;
            for (int i = 0; i < g.getChildCount(); i++) {
                fadeOutExcept(g.getChildAt(i), keep, duration);
            }
            return;
        }
        view.animate().alpha(0f).setDuration(duration).start();
    }

    private static boolean isAncestorOf(View ancestor, View v) {
        ViewParent p = v.getParent();
        while (p != null) {
            if (p == ancestor) return true;
            p = p.getParent();
        }
        return false;
    }

    /** 某一层子视图相对祖先的布局偏移（不受 scale / translation 影响） */
    private static int[] offsetIn(View child, View ancestor) {
        int x = 0;
        int y = 0;
        View v = child;
        while (v != null && v != ancestor) {
            x += v.getLeft();
            y += v.getTop();
            ViewParent p = v.getParent();
            v = (p instanceof View) ? (View) p : null;
        }
        return new int[]{x, y};
    }
}
