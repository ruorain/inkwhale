package com.ruorain.ideas;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 二级页面基类：和「点开一篇想法」用同一套切换动画。
 *
 * 用法：
 *   onCreate 里 setContentView 之后调用 attachCardAnimation(root, 顶部标题)，
 *   然后在 onCreate 末尾调用 startCardAnimation()；
 *   关页面统一用 closeCard()（返回键已经接了）。
 *
 * 窗口用透明主题（AppTheme.Card.*），所以撑开/收回时底下的页面能透出来。
 */
public abstract class CardActivity extends BaseActivity {

    protected LinearLayout cardRoot;
    protected View cardTitle;
    private int[] cardRect;
    private int[] cardTitleRect;
    private String cardFly;
    private boolean cardClosing;
    private boolean cardExpanding;
    private boolean cardAttached;

    @Override
    protected int themeRes() {
        return dark ? R.style.AppTheme_Card_Dark : R.style.AppTheme_Card_Light;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        cardRect = getIntent().getIntArrayExtra("animRect");
        cardTitleRect = getIntent().getIntArrayExtra("titleRect");
        cardFly = getIntent().getStringExtra("titleText");
        // 消费掉，免得换主题/强调色 recreate 时重放一遍展开动画
        getIntent().removeExtra("animRect");
        getIntent().removeExtra("titleRect");
        getIntent().removeExtra("titleText");
    }

    /** 子类 setContentView 之后调用。root 是整页根容器，titleView 是顶栏标题（可为 null） */
    protected void attachCardAnimation(LinearLayout root, View titleView) {
        cardRoot = root;
        cardTitle = titleView;
        cardAttached = true;
        if (cardRect != null) {
            OpenAnim.hideBeforeEnter(root);
        } else {
            // 没有起点（从底部面板之类进来的）：轻轻淡入，不要硬切
            root.setAlpha(0f);
            root.animate().alpha(1f).setDuration(160).start();
        }
    }

    /** onCreate 末尾调用：第一帧之后开始撑开 */
    protected void startCardAnimation() {
        if (!cardAttached || cardRoot == null || cardRect == null) return;
        cardExpanding = true;
        OpenAnim.enter(this, cardRoot, cardTitle, cardRect, cardTitleRect, cardFly, dark,
                new Runnable() {
                    @Override
                    public void run() {
                        cardExpanding = false;
                    }
                });
    }

    /** 统一退场：缩回原来的位置再 finish */
    protected void closeCard() {
        if (cardClosing) return;
        cardClosing = true;
        if (cardRoot == null || cardRect == null || cardExpanding) {
            finish();
            return;
        }
        OpenAnim.collapse(this, cardRoot, cardTitle, cardRect, dark, new Runnable() {
            @Override
            public void run() {
                finish();
            }
        });
        overridePendingTransition(0, 0);
    }

    @Override
    public void onBackPressed() {
        closeCard();
    }
}
