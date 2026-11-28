package com.ruorain.ideas;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Markdown 预览页。演示模式点开想法、周报、使用说明都走这里。
 * 从列表行打开时会做和编辑器一样的「容器变换」动画。
 */
public class PreviewActivity extends BaseActivity {

    private static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;
    private static final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;

    private LinearLayout root;
    /** 显示文档标题的那个 TextView：收起时只留下它 */
    private TextView titleView;
    private int[] animRect;
    private int[] titleRect;
    private String flyTitle;
    private boolean closing;

    /** 预览页也用透明窗口：从列表行展开时底下的列表要能透出来 */
    @Override
    protected int themeRes() {
        return dark ? R.style.AppTheme_Card_Dark : R.style.AppTheme_Card_Light;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        String content = getIntent().getStringExtra("content");
        String title = getIntent().getStringExtra("title");
        animRect = getIntent().getIntArrayExtra("animRect");
        titleRect = getIntent().getIntArrayExtra("titleRect");
        flyTitle = getIntent().getStringExtra("titleText");
        // 旋转重建不重放展开动画
        if (savedInstanceState != null) animRect = null;

        setContentView(build(content, title));

        if (animRect != null) {
            OpenAnim.hideBeforeEnter(root);
            OpenAnim.enter(this, root, titleView, animRect, titleRect, flyTitle, dark, null);
        } else {
            // 没有起点（从设置/使用说明进来）：轻轻淡入，不要硬切
            root.setAlpha(0f);
            root.animate().alpha(1f).setDuration(160).start();
        }
    }

    private View build(String content, String title) {
        LinearLayout col = UI.row(this, false);
        root = col;
        col.setBackgroundColor(Colors.bg(dark));

        col.addView(buildBar(title));

        WebView wv = new WebView(this);
        wv.setBackgroundColor(Colors.bg(dark));
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(false);
        s.setDefaultTextEncodingName("utf-8");
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(false);
        s.setLoadWithOverviewMode(false);
        wv.setVerticalScrollBarEnabled(false);
        wv.loadDataWithBaseURL(null, Markdown.toHtml(content, dark, Colors.accent(this)),
                "text/html", "utf-8", null);

        col.addView(wv, UI.lp(MATCH, 0, 1f));
        return col;
    }

    private View buildBar(String title) {
        LinearLayout bar = UI.row(this, true);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(UI.dp(this, 8), UI.dp(this, 10), UI.dp(this, 8), UI.dp(this, 10));

        bar.addView(iconButton(R.drawable.ic_arrow_left, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeWithCollapse();
            }
        }));

        LinearLayout mid = UI.row(this, false);
        mid.setGravity(Gravity.CENTER);
        TextView name = UI.text(this, "预览", 14f, Colors.text(dark), Typeface.BOLD);
        mid.addView(name);
        titleView = UI.text(this, title == null ? "" : title, 11f, Colors.text3(dark));
        LinearLayout.LayoutParams slp = UI.lp(WRAP, WRAP);
        slp.topMargin = UI.dp(this, 2);
        titleView.setMaxLines(1);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        mid.addView(titleView, slp);
        bar.addView(mid, UI.lp(MATCH, WRAP, 1f));

        bar.addView(iconButton(R.drawable.ic_pencil, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeWithCollapse();
            }
        }));
        return bar;
    }

    /** 收起：内容化掉只留标题，缩回列表那一行 */
    private void closeWithCollapse() {
        if (closing) return;
        closing = true;
        if (animRect == null) {
            finish();
            return;
        }
        OpenAnim.collapse(this, root, titleView, animRect, dark, new Runnable() {
            @Override
            public void run() {
                finish();
            }
        });
    }

    @Override
    public void onBackPressed() {
        closeWithCollapse();
    }

    private View iconButton(int res, View.OnClickListener l) {
        FrameLayout box = new FrameLayout(this);
        box.setBackground(UI.roundRect(this, 0x00000000, 10));
        ImageView ic = UI.icon(this, res, 20, Colors.text2(dark));
        box.addView(ic, new FrameLayout.LayoutParams(UI.dp(this, 20), UI.dp(this, 20), Gravity.CENTER));
        box.setLayoutParams(UI.lp(UI.dp(this, 38), UI.dp(this, 38)));
        box.setOnClickListener(l);
        return box;
    }
}
