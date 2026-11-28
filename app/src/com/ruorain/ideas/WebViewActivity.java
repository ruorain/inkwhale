package com.ruorain.ideas;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Message;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/**
 * 内置浏览器：在 app 里完成 GitHub / Gitee 的登录和令牌创建。
 *
 * 这一版重点修「难用」：
 *   · 页面按手机宽度渲染（不再缩成桌面版小字），支持双指缩放和字号调节；
 *   · 提示条改成占位的横条，不再浮在页面底部挡住按钮，关掉后还能从菜单调回来；
 *   · 记住登录状态（cookie 落盘、允许第三方 cookie），下次不用重新登录；
 *   · 返回键先回网页历史，历史空了才退出；
 *   · 加载失败不再白屏，给「重试 / 在系统浏览器打开」；
 *   · target=_blank 的链接也能在同一个窗口里打开，不再点了没反应。
 */
public class WebViewActivity extends CardActivity {

    private static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;
    private static final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;

    private WebView web;
    private ProgressBar bar;
    private LinearLayout hintStrip;
    private TextView hintText;
    private TextView titleView;
    private TextView hostView;
    private View errorBox;
    private TextView errorText;

    private boolean hintDismissed = false;
    private int textZoom = 100;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        String url = getIntent().getStringExtra("url");
        String title = getIntent().getStringExtra("title");
        if (url == null) url = "https://github.com";

        View v = build(url, title == null ? "浏览器" : title);
        setContentView(v);
        attachCardAnimation((LinearLayout) v, titleView);
        startCardAnimation();
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) {
            web.goBack();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        try {
            CookieManager.getInstance().flush();
        } catch (Exception ignored) {
            // 落盘失败无所谓
        }
        if (web != null) {
            web.stopLoading();
            web.destroy();
        }
        super.onDestroy();
    }

    private View build(String url, String title) {
        LinearLayout col = UI.row(this, false);
        col.setBackgroundColor(Colors.bg(dark));

        // ── 顶栏：返回 + 标题/域名 + 更多 ─────────────────
        LinearLayout top = UI.row(this, true);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(UI.dp(this, 8), UI.dp(this, 10), UI.dp(this, 8), UI.dp(this, 6));

        top.addView(iconButton(R.drawable.ic_arrow_left, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onBackPressed();
            }
        }));

        LinearLayout titles = UI.row(this, false);
        titleView = UI.text(this, title, 14f, Colors.text(dark), Typeface.BOLD);
        titleView.setMaxLines(1);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        titles.addView(titleView);
        hostView = UI.text(this, hostOf(url), 11f, Colors.text3(dark));
        LinearLayout.LayoutParams hlp = UI.lp(WRAP, WRAP);
        hlp.topMargin = UI.dp(this, 2);
        titles.addView(hostView, hlp);
        top.addView(titles, UI.lp(MATCH, WRAP, 1f));

        top.addView(iconButton(R.drawable.ic_ellipsis_vertical, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showMenu();
            }
        }));
        col.addView(top);

        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(false);
        bar.setMax(100);
        bar.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Colors.accent(this)));
        col.addView(bar, UI.lp(MATCH, UI.dp(this, 3)));

        // ── 提示条：占位而不是浮层，永远不挡页面按钮 ─────────
        col.addView(buildHintStrip());

        // ── 网页 + 错误兜底 ───────────────────────────────
        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackgroundColor(Colors.bg(dark));

        web = new WebView(this);
        web.setBackgroundColor(Colors.bg(dark));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        // 按手机宽度渲染：以前开了 wide viewport，网页会被缩成桌面版的小字
        s.setUseWideViewPort(false);
        s.setLoadWithOverviewMode(false);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setTextZoom(textZoom);
        s.setDefaultFontSize(16);
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setAllowFileAccess(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);

        // 登录状态要留着：允许 cookie（含第三方），退出时落盘
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.setAcceptCookie(true);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                cm.setAcceptThirdPartyCookies(web, true);
            }
        } catch (Exception ignored) {
            // 个别 ROM 上没有 CookieManager 就算了
        }

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String u, Bitmap favicon) {
                updateUrl(u);
            }

            @Override
            public void onPageFinished(WebView view, String u) {
                updateUrl(u);
                updateHint(u);
                hideError();
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String u) {
                if (u == null) return false;
                if (u.startsWith("http://") || u.startsWith("https://")) return false;
                // 邮件 / 电话 / 第三方 App 的 scheme 交给系统
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u)));
                } catch (Exception ignored) {
                    // 打不开就算了
                }
                return true;
            }

            @Override
            public void onReceivedError(WebView view, int errorCode, String description,
                                        String failingUrl) {
                showError(failingUrl, description);
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler,
                                           android.net.http.SslError error) {
                // 证书有问题就直接拦下，别让用户在里面输令牌
                handler.cancel();
                showError(error == null ? null : error.getUrl(), "证书校验失败");
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int p) {
                if (bar == null) return;
                bar.setProgress(p);
                bar.setVisibility(p >= 100 ? View.GONE : View.VISIBLE);
            }

            @Override
            public void onReceivedTitle(WebView view, String t) {
                if (titleView != null && t != null && !t.trim().isEmpty()) {
                    titleView.setText(t.trim());
                }
            }

            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture,
                                          Message resultMsg) {
                // target=_blank / window.open 的链接：在当前窗口打开，别让用户点了没反应
                try {
                    final WebView proxy = new WebView(WebViewActivity.this);
                    proxy.setWebViewClient(new WebViewClient() {
                        @Override
                        public boolean shouldOverrideUrlLoading(WebView v, String u) {
                            web.loadUrl(u);
                            v.destroy();
                            return true;
                        }
                    });
                    WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
                    transport.setWebView(proxy);
                    resultMsg.sendToTarget();
                    return true;
                } catch (Exception e) {
                    return false;
                }
            }
        });

        wrap.addView(web, new FrameLayout.LayoutParams(MATCH, MATCH));

        errorBox = buildErrorBox();
        wrap.addView(errorBox, new FrameLayout.LayoutParams(MATCH, MATCH));
        col.addView(wrap, UI.lp(MATCH, 0, 1f));

        web.loadUrl(url);
        updateUrl(url);
        updateHint(url);
        return col;
    }

    // ── 提示条 ────────────────────────────────────────────
    private View buildHintStrip() {
        hintStrip = UI.row(this, true);
        hintStrip.setGravity(Gravity.CENTER_VERTICAL);
        hintStrip.setBackgroundColor(Colors.surface2(dark));
        hintStrip.setPadding(UI.dp(this, 14), UI.dp(this, 9), UI.dp(this, 8), UI.dp(this, 9));

        ImageView ic = UI.icon(this, R.drawable.ic_triangle_alert, 16, Colors.accent(this));
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(UI.dp(this, 16), UI.dp(this, 16));
        icLp.rightMargin = UI.dp(this, 9);
        hintStrip.addView(ic, icLp);

        hintText = UI.text(this, "", 12f, Colors.text2(dark));
        hintText.setLineSpacing(UI.dp(this, 2), 1f);
        hintStrip.addView(hintText, UI.lp(0, WRAP, 1f));

        FrameLayout close = new FrameLayout(this);
        ImageView x = UI.icon(this, R.drawable.ic_x, 13, Colors.text3(dark));
        close.addView(x, new FrameLayout.LayoutParams(UI.dp(this, 13), UI.dp(this, 13), Gravity.CENTER));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(UI.dp(this, 30), UI.dp(this, 30));
        clp.leftMargin = UI.dp(this, 4);
        hintStrip.addView(close, clp);
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hintDismissed = true;
                hintStrip.setVisibility(View.GONE);
            }
        });
        return hintStrip;
    }

    private void updateHint(String url) {
        if (hintText == null || hintStrip == null) return;
        String lower = url == null ? "" : url.toLowerCase();
        String text;

        if (lower.contains("gitee.com")) {
            if (lower.contains("personal_access_tokens")) {
                text = "点右上角「生成新令牌」，权限勾上 projects，生成后点复制。";
            } else if (lower.contains("projects/new")) {
                text = "填一个仓库名、选私有，点「创建」。建好回来填 登录名/仓库名。";
            } else if (lower.contains("login") || lower.contains("session")) {
                text = "先登录 Gitee，登录完会自动回到这里。";
            } else {
                text = "在下面完成 Gitee 的操作，做完点左上角 ← 回来。";
            }
        } else if (lower.contains("github.com")) {
            if (lower.contains("login") || lower.contains("session")) {
                text = "先登录 GitHub，登录完会自动回到这里。";
            } else if (lower.contains("personal-access-tokens/new")) {
                text = "从上往下填：Token name 随便写；Expiration 选 No expiration；"
                        + "Repository access 选 All repositories；Permissions 里勾 Contents = Read and write；最后 Generate token。";
            } else if (lower.contains("secrets/actions/new")) {
                text = "Name 填 DEEPSEEK_API_KEY，Secret 粘贴 sk- 开头的 Key，点 Add secret。";
            } else if (lower.contains("personal-access-tokens")) {
                text = "找到刚创建的钥匙，点右边的复制按钮。";
            } else {
                text = "在下面完成 GitHub 的操作，做完点左上角 ← 回来。";
            }
        } else {
            text = "完成后点左上角 ← 回来。";
        }

        hintText.setText(text);
        if (!hintDismissed) hintStrip.setVisibility(View.VISIBLE);
    }

    // ── 地址 / 标题 ───────────────────────────────────────
    private String hostOf(String url) {
        try {
            String h = Uri.parse(url).getHost();
            return h == null ? "" : h;
        } catch (Exception e) {
            return "";
        }
    }

    private void updateUrl(String url) {
        if (hostView != null) hostView.setText(hostOf(url));
    }

    // ── 加载失败兜底 ──────────────────────────────────────
    private View buildErrorBox() {
        LinearLayout box = UI.row(this, false);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(Colors.bg(dark));
        box.setPadding(UI.dp(this, 30), UI.dp(this, 40), UI.dp(this, 30), UI.dp(this, 40));

        errorText = UI.text(this, "", 14f, Colors.text2(dark));
        errorText.setGravity(Gravity.CENTER);
        errorText.setLineSpacing(UI.dp(this, 4), 1f);
        box.addView(errorText);

        TextView retry = UI.text(this, "重试", 15f, 0xFFFFFFFF, Typeface.BOLD);
        retry.setGravity(Gravity.CENTER);
        retry.setBackground(UI.roundRect(this, Colors.accent(this), 12));
        retry.setPadding(UI.dp(this, 26), UI.dp(this, 11), UI.dp(this, 26), UI.dp(this, 11));
        LinearLayout.LayoutParams rlp = UI.lp(WRAP, WRAP);
        rlp.topMargin = UI.dp(this, 18);
        retry.setLayoutParams(rlp);
        retry.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hideError();
                if (web != null) web.reload();
            }
        });
        box.addView(retry);

        TextView external = UI.text(this, "用系统浏览器打开", 14f, Colors.accent(this), Typeface.BOLD);
        external.setGravity(Gravity.CENTER);
        external.setBackground(UI.roundRect(this, Colors.accentSoft(this, dark), 12));
        external.setPadding(UI.dp(this, 22), UI.dp(this, 10), UI.dp(this, 22), UI.dp(this, 10));
        LinearLayout.LayoutParams elp = UI.lp(WRAP, WRAP);
        elp.topMargin = UI.dp(this, 12);
        external.setLayoutParams(elp);
        external.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openExternally();
            }
        });
        box.addView(external);

        box.setVisibility(View.GONE);
        return box;
    }

    private void showError(String url, String description) {
        if (errorBox == null || errorText == null) return;
        String host = hostOf(url);
        errorText.setText("打不开" + (host.isEmpty() ? "这个页面" : " " + host)
                + "\n" + (description == null ? "网络可能不通" : description)
                + "\n\n可以重试，或者换系统浏览器打开。");
        errorBox.setVisibility(View.VISIBLE);
        if (bar != null) bar.setVisibility(View.GONE);
    }

    private void hideError() {
        if (errorBox != null) errorBox.setVisibility(View.GONE);
    }

    // ── 菜单 ──────────────────────────────────────────────
    private void showMenu() {
        final String[] items = {
                "刷新",
                "在系统浏览器打开",
                "复制当前链接",
                "字号 " + textZoom + "%（点一下变大）",
                "重新显示提示",
                "关闭页面"
        };
        Sheet.showOptions(this, dark, "浏览器", hostView == null ? "" : hostView.getText().toString(),
                items, new Sheet.OnPick() {
                    @Override
                    public void onPick(int index) {
                        if (index == 0) {
                            hideError();
                            if (web != null) web.reload();
                        } else if (index == 1) {
                            openExternally();
                        } else if (index == 2) {
                            copyLink();
                        } else if (index == 3) {
                            cycleZoom();
                        } else if (index == 4) {
                            explainHint();
                        } else {
                            closeCard();
                        }
                    }
                });
    }

    private void cycleZoom() {
        textZoom = textZoom >= 150 ? 90 : textZoom + 10;
        if (web != null) web.getSettings().setTextZoom(textZoom);
        Banner.show(this, dark, "字号 " + textZoom + "%", false);
    }

    private void explainHint() {
        hintDismissed = false;
        if (web != null) updateHint(web.getUrl());
        if (hintStrip != null) hintStrip.setVisibility(View.VISIBLE);
    }

    private void copyLink() {
        try {
            String u = web == null ? null : web.getUrl();
            if (u == null || u.isEmpty()) return;
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("link", u));
                Banner.show(this, dark, "链接已复制", false);
            }
        } catch (Exception ignored) {
            // 复制失败就不提示了
        }
    }

    private void openExternally() {
        try {
            String u = web == null || web.getUrl() == null ? "https://github.com" : web.getUrl();
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u)));
        } catch (Exception e) {
            Banner.show(this, dark, "没有能打开网页的应用", false);
        }
    }

    private View iconButton(int res, View.OnClickListener l) {
        FrameLayout box = new FrameLayout(this);
        box.setBackground(UI.roundRect(this, 0x00000000, 10));
        ImageView ic = UI.icon(this, res, 18, Colors.text2(dark));
        box.addView(ic, new FrameLayout.LayoutParams(UI.dp(this, 18), UI.dp(this, 18), Gravity.CENTER));
        box.setLayoutParams(UI.lp(UI.dp(this, 36), UI.dp(this, 36)));
        box.setOnClickListener(l);
        UI.press(box);
        return box;
    }
}
