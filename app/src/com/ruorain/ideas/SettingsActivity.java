package com.ruorain.ideas;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class SettingsActivity extends CardActivity {

    private static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;
    private static final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;

    private LinearLayout body;
    private ScrollView scroll;
    private FrameLayout host;
    /** 标题下面的「平台 · 仓库」小字，切平台后要就地改 */
    private TextView repoSub;
    /** 顶栏标题块（「设置」+ 平台·仓库），收起动画时只留它 */
    private LinearLayout titleBlock;
    /** 当前强调色对应的那个色点，切换后让它回弹一下 */
    private View selectedDot;
    /** 正在做切换动画，避免连点叠两层 */
    private boolean switching;
    /** 动画期间又点了别的：这一轮结束后按最新配置再重建一次 */
    private boolean pendingSwitch;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        host = new FrameLayout(this);
        // 平时不透明：换主题/强调色做交叉淡化时不能透出主页（以前就是这么闪的）
        host.setBackgroundColor(Colors.bg(dark));
        LinearLayout first = (LinearLayout) build();
        host.addView(first);
        setContentView(host);
        // 和点开一篇想法用同一套切换动画
        attachCardAnimation(first, titleBlock);
        startCardAnimation();
    }

    private View build() {
        LinearLayout col = UI.row(this, false);
        col.setBackgroundColor(Colors.bg(dark));
        col.setPadding(0, statusBarHeightPx(), 0, 0);
        col.addView(buildBar());

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        body = UI.row(this, false);
        body.setPadding(0, 0, 0, UI.dp(this, 30));
        scroll.addView(body);
        col.addView(scroll, UI.lp(MATCH, 0, 1f));

        rebuildBody();
        return col;
    }

    /** 收起时才把壳子设透明，让缩小的页面透出主页；平时保持不透明，避免换肤时闪 */
    @Override
    protected void closeCard() {
        if (host != null) host.setBackgroundColor(0x00000000);
        super.closeCard();
    }

    /**
     * 换主题 / 换强调色：不 recreate，原地按新配色重建页面。
     * 这样滚动位置能保住，也才能在上面盖一层 180ms 的交叉淡入淡出。
     */
    private void applyAppearance(final boolean accentChanged) {
        if (switching) {
            // 上一轮还没淡完：不能直接把这次丢掉，否则页面样式和已落库的设置会对不上
            pendingSwitch = true;
            return;
        }
        switching = true;

        final int scrollY = scroll == null ? 0 : scroll.getScrollY();
        final View oldRoot = host.getChildAt(0);

        // 颜色已经落库，按新配置重建
        dark = Store.isDark(this);
        accentColor = Colors.accent(this);
        Theme.applySystemBars(this, dark);

        final View newRoot = build();
        newRoot.setAlpha(0f);
        host.addView(newRoot);
        // 换肤后根容器是新的，退出动画要作用在它上面
        cardRoot = (LinearLayout) newRoot;
        cardTitle = titleBlock;

        // 新页面第一次布局完成后（preDraw 时 layout 已经算过）把滚动位置放回去，
        // 这样第一帧就停在原来的位置，不会先闪一下顶部
        newRoot.getViewTreeObserver().addOnPreDrawListener(
                new android.view.ViewTreeObserver.OnPreDrawListener() {
                    @Override
                    public boolean onPreDraw() {
                        if (newRoot.getViewTreeObserver().isAlive()) {
                            newRoot.getViewTreeObserver().removeOnPreDrawListener(this);
                        }
                        if (scroll != null) scroll.scrollTo(0, scrollY);
                        return true;
                    }
                });

        newRoot.post(new Runnable() {
            @Override
            public void run() {
                if (scroll != null) scroll.scrollTo(0, scrollY);

                if (accentChanged && selectedDot != null) {
                    selectedDot.setScaleX(0.72f);
                    selectedDot.setScaleY(0.72f);
                    selectedDot.animate().scaleX(1f).scaleY(1f)
                            .setDuration(240)
                            .setInterpolator(new android.view.animation.OvershootInterpolator(1.6f))
                            .start();
                }

                newRoot.animate().alpha(1f).setDuration(180).start();
                if (oldRoot != null) {
                    oldRoot.animate().alpha(0f).setDuration(180)
                            .withEndAction(new Runnable() {
                                @Override
                                public void run() {
                                    host.removeView(oldRoot);
                                    // 动画期间布局可能还没算完，再落一次滚动位置
                                    if (scroll != null) scroll.scrollTo(0, scrollY);
                                    doneSwitching();
                                }
                            }).start();
                } else {
                    doneSwitching();
                }
            }
        });
    }

    /** 一轮切换结束；这期间又点了别的就按最新配置再来一轮 */
    private void doneSwitching() {
        switching = false;
        if (pendingSwitch) {
            pendingSwitch = false;
            applyAppearance(true);
        }
    }

    private View buildBar() {
        LinearLayout bar = UI.row(this, true);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(UI.dp(this, 8), UI.dp(this, 14), UI.dp(this, 8), UI.dp(this, 10));

        bar.addView(iconButton(R.drawable.ic_arrow_left, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeCard();
            }
        }));

        titleBlock = UI.row(this, false);
        LinearLayout titles = titleBlock;
        TextView h1 = UI.text(this, "设置", 27f, Colors.text(dark), Typeface.BOLD);
        titles.addView(h1);
        repoSub = UI.text(this, subtitleText(), 12.5f, Colors.text3(dark));
        LinearLayout.LayoutParams subLp = UI.lp(WRAP, WRAP);
        subLp.topMargin = UI.dp(this, 4);
        titles.addView(repoSub, subLp);
        bar.addView(titles, UI.lp(MATCH, WRAP, 1f));
        return bar;
    }

    /** 标题下面的小字：当前平台 + 仓库；切平台或改仓库后要跟着变 */
    private String subtitleText() {
        String repo = Store.repo(this);
        return Store.platformLabel(this) + " · "
                + (repo == null || repo.isEmpty() ? "未配置仓库" : repo);
    }

    private void refreshSubtitle() {
        if (repoSub != null) repoSub.setText(subtitleText());
    }

    private void rebuildBody() {
        body.removeAllViews();
        refreshSubtitle();

        body.addView(sectionLabel("仓库"));
        body.addView(card(
                row(R.drawable.ic_cloud_upload, "平台", Store.platformLabel(this), new Runnable() {
                    @Override
                    public void run() {
                        choosePlatform();
                    }
                }),
                row(R.drawable.ic_git_branch, "仓库", repoLabel(), new Runnable() {
                    @Override
                    public void run() {
                        promptRepo();
                    }
                }),
                row(R.drawable.ic_folder_tree, "分支", Store.branch(this), new Runnable() {
                    @Override
                    public void run() {
                        promptBranch();
                    }
                }),
                row(R.drawable.ic_lock, tokenTitle(), tokenLabel(), new Runnable() {
                    @Override
                    public void run() {
                        promptToken();
                    }
                })));

        body.addView(sectionLabel("AI"));
        body.addView(card(
                row(R.drawable.ic_send, "DeepSeek API Key", deepseekLabel(), new Runnable() {
                    @Override
                    public void run() {
                        promptDeepSeek();
                    }
                }),
                row(R.drawable.ic_send, "智谱 API Key", zhipuLabel(), new Runnable() {
                    @Override
                    public void run() {
                        promptZhipu();
                    }
                }),
                row(0, "当前模型", AiClient.currentModel(this).label, null)));

        body.addView(sectionLabel("自动化"));
        body.addView(card(
                row(R.drawable.ic_git_branch, "自动周报",
                        Store.isGitee(this) ? "Gitee 暂不支持" : "部署到你的仓库",
                        new Runnable() {
                            @Override
                            public void run() {
                                if (Store.isGitee(SettingsActivity.this)) {
                                    ciUnsupported();
                                    return;
                                }
                                confirmDeployCi();
                            }
                        })));

        body.addView(sectionLabel("外观"));
        body.addView(themeCard());
        body.addView(accentCard());

        body.addView(sectionLabel("关于"));
        body.addView(card(
                row(0, "版本", versionLabel(), null),
                rowLink(R.drawable.ic_file_text, "使用说明", "怎么用 · 常见问题",
                        new RowAction() {
                            @Override
                            public void run(View v) {
                                Intent i = new Intent(SettingsActivity.this, PreviewActivity.class);
                                i.putExtra("content", Help.TEXT);
                                i.putExtra("title", "使用说明");
                                OpenAnim.launch(SettingsActivity.this, i, v);
                            }
                        }),
                row(R.drawable.ic_github, "开源地址", "ruorain/inkwhale",
                        new Runnable() {
                            @Override
                            public void run() {
                                openUrl("https://github.com/ruorain/inkwhale");
                            }
                        }),
                row(R.drawable.ic_external_link, "B 站", "@若雨の号",
                        new Runnable() {
                            @Override
                            public void run() {
                                openUrl("https://search.bilibili.com/all?keyword=%E8%8B%A5%E9%9B%A8%E3%81%AE%E5%8F%B7");
                            }
                        })));

        body.addView(sectionLabel("其他"));
        body.addView(card(
                rowLink(R.drawable.ic_file_text, "上次崩溃",
                        CrashLog.has(this) ? "有记录，点开截图发我" : "没有记录",
                        new RowAction() {
                            @Override
                            public void run(View v) {
                                if (!CrashLog.has(SettingsActivity.this)) {
                                    Banner.show(SettingsActivity.this, dark, "还没崩过", false);
                                    return;
                                }
                                Intent i = new Intent(SettingsActivity.this, PreviewActivity.class);
                                i.putExtra("content", CrashLog.last(SettingsActivity.this));
                                i.putExtra("title", "上次崩溃");
                                OpenAnim.launch(SettingsActivity.this, i, v);
                            }
                        }),
                row(0, "AI 产出目录", Store.agentRoot(this) + "/", null),
                row(0, "图标", "Lucide · ISC", null),
                row(0, "退出演示模式", Store.isDemo(this) ? "演示中，点这里退出" : "已关闭",
                        new Runnable() {
                            @Override
                            public void run() {
                                Store.setDemo(SettingsActivity.this, false);
                                Store.setDone(SettingsActivity.this, false);
                                startActivity(new Intent(SettingsActivity.this, OnboardingActivity.class));
                                finish();
                            }
                        })));
    }

    /** 版本号从系统读，别再手写 */
    private String versionLabel() {
        try {
            android.content.pm.PackageInfo pi =
                    getPackageManager().getPackageInfo(getPackageName(), 0);
            return pi.versionName + " (" + pi.versionCode + ")";
        } catch (Exception e) {
            return "—";
        }
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)));
        } catch (Exception e) {
            Banner.show(this, dark, "没有能打开网页的应用", false);
        }
    }

    /** Gitee 没有 GitHub Actions，点进来只说明一下，不走部署流程 */
    private void ciUnsupported() {
        Sheet.showOptions(this, dark, "自动周报暂不支持",
                "Gitee 没有 GitHub Actions，自动周报暂不支持（可以手动生成周报）。",
                new String[]{"知道了"},
                new Sheet.OnPick() {
                    @Override
                    public void onPick(int index) {
                        // 只是关掉面板
                    }
                });
    }

    private void confirmDeployCi() {
        Sheet.showOptions(this, dark, "启用自动周报？",
                "会在你的仓库里创建两个文件：\n"
                        + ".github/workflows/weekly.yml\n"
                        + "scripts/weekly.mjs\n\n"
                        + "之后每周日自动生成一份回顾。部署完还需要加一个 API Key 才会真的跑。",
                new String[]{"部署"},
                new Sheet.OnPick() {
                    @Override
                    public void onPick(int index) {
                        deployCi();
                    }
                });
    }

    private void deployCi() {
        Banner.show(this, dark, "正在部署…", true);
        CiDeploy.deploy(this, new CiDeploy.Cb() {
            @Override
            public void ok() {
                Banner.hide(SettingsActivity.this);
                Banner.show(SettingsActivity.this, dark, "已部署，接着去加 API Key", false);
                Intent i = new Intent(SettingsActivity.this, WebViewActivity.class);
                i.putExtra("url", "https://github.com/" + Store.repo(SettingsActivity.this)
                        + "/settings/secrets/actions/new");
                i.putExtra("title", "添加密钥");
                startActivity(i);
            }

            @Override
            public void err(String message) {
                Banner.hide(SettingsActivity.this);
                Banner.show(SettingsActivity.this, dark, message, false);
            }
        });
    }

    private String deepseekLabel() {
        String k = Store.deepseekKey(this);
        if (k == null || k.isEmpty()) return "未配置";
        return "已配置 · " + k.length() + " 字符";
    }

    private String zhipuLabel() {
        String k = Store.zhipuKey(this);
        if (k == null || k.isEmpty()) return "未配置";
        return "已配置 · " + k.length() + " 字符";
    }

    private void promptZhipu() {
        Sheet.showInput(this, dark, "智谱 API Key", "形如 xxxx.xxxx", Store.zhipuKey(this), true,
                new Sheet.OnInput() {
                    @Override
                    public void onInput(String value) {
                        Store.set(SettingsActivity.this, "zhipuKey", value);
                        rebuildBody();
                    }
                });
    }

    private void promptDeepSeek() {
        Sheet.showInput(this, dark, "DeepSeek API Key", "sk-...",
                Store.deepseekKey(this), true, new Sheet.OnInput() {
                    @Override
                    public void onInput(String value) {
                        Store.set(SettingsActivity.this, "deepseekKey", value);
                        rebuildBody();
                    }
                });
    }

    private String repoLabel() {
        String r = Store.repo(this);
        return r == null || r.isEmpty() ? "未配置" : r;
    }

    private String tokenTitle() {
        return Store.isGitee(this) ? "Gitee 私人令牌" : "访问令牌";
    }

    private String tokenLabel() {
        String t = Store.token(this);
        if (t == null || t.isEmpty()) return "未配置";
        return "已配置 · " + t.length() + " 字符";
    }

    private View accentCard() {
        LinearLayout l = UI.row(this, false);
        l.setBackground(UI.roundRect(this, Colors.surface(dark), 14, Colors.line(dark), 0.8f));

        LinearLayout head = UI.row(this, true);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(UI.dp(this, 14), UI.dp(this, 14), UI.dp(this, 14), UI.dp(this, 10));
        head.addView(UI.icon(this, R.drawable.ic_palette, 20, Colors.text3(dark)), leftIconLp());
        head.addView(UI.text(this, "强调色", 14.5f, Colors.text(dark)));
        l.addView(head);

        LinearLayout sw = UI.row(this, true);
        sw.setPadding(UI.dp(this, 16), UI.dp(this, 2), UI.dp(this, 16), UI.dp(this, 16));
        final int cur = Colors.accent(this);
        for (int i = 0; i < Colors.PRESETS.length; i++) {
            final int color = Colors.PRESETS[i];
            // 外层是固定 34dp 的槽位，里面才是 30dp 的圆点：
            // 放大回弹只作用在圆点上，有槽位的余量兜着，不会被父容器裁掉/顶出去
            FrameLayout slot = new FrameLayout(this);
            final View dot = new View(this);
            android.graphics.drawable.GradientDrawable bg = UI.circle(this, color);
            if (color == cur) {
                bg.setStroke(UI.dp(this, 2), Colors.text(dark));
                selectedDot = dot;
            }
            dot.setBackground(bg);
            slot.addView(dot, new FrameLayout.LayoutParams(
                    UI.dp(this, 30), UI.dp(this, 30), Gravity.CENTER));
            LinearLayout.LayoutParams p = UI.lp(UI.dp(this, 34), UI.dp(this, 34));
            p.rightMargin = UI.dp(this, 12);
            slot.setLayoutParams(p);
            slot.setContentDescription(Colors.PRESET_NAMES[i]);
            slot.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (color == Colors.accent(SettingsActivity.this)) return;
                    // 点中的色点弹一下（最大 1.12，仍在槽位里，不会出界）
                    dot.animate().scaleX(1.1f).scaleY(1.1f).setDuration(90)
                            .withEndAction(new Runnable() {
                                @Override
                                public void run() {
                                    Store.setInt(SettingsActivity.this, "accent", color);
                                    applyAppearance(true);
                                }
                            }).start();
                }
            });
            sw.addView(slot);
        }
        l.addView(sw);

        LinearLayout.LayoutParams lp = UI.lp(MATCH, WRAP);
        lp.leftMargin = UI.dp(this, 12);
        lp.rightMargin = UI.dp(this, 12);
        lp.topMargin = UI.dp(this, 10);
        l.setLayoutParams(lp);
        return l;
    }

    private View themeCard() {
        LinearLayout l = UI.row(this, false);
        l.setBackground(UI.roundRect(this, Colors.surface(dark), 14, Colors.line(dark), 0.8f));

        LinearLayout head = UI.row(this, true);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(UI.dp(this, 14), UI.dp(this, 14), UI.dp(this, 14), UI.dp(this, 6));
        head.addView(UI.icon(this, R.drawable.ic_monitor, 20, Colors.text3(dark)), leftIconLp());
        head.addView(UI.text(this, "主题", 14.5f, Colors.text(dark)));
        l.addView(head);

        LinearLayout seg = UI.row(this, true);
        seg.setPadding(UI.dp(this, 14), UI.dp(this, 4), UI.dp(this, 14), UI.dp(this, 14));

        String cur = Store.prefs(this).getString("theme", "auto");
        String[] keys = {"auto", "light", "dark"};
        String[] labels = {"跟随系统", "浅色", "深色"};
        for (int i = 0; i < keys.length; i++) {
            final String key = keys[i];
            boolean on = key.equals(cur);
            TextView btn = UI.text(this, labels[i], 12.5f,
                    on ? Colors.text(dark) : Colors.text2(dark), Typeface.NORMAL);
            btn.setGravity(Gravity.CENTER);
            btn.setBackground(UI.roundRect(this,
                    on ? Colors.surface(dark) : 0x00000000, 7));
            btn.setPadding(0, UI.dp(this, 8), 0, UI.dp(this, 8));
            LinearLayout.LayoutParams p = UI.lp(0, WRAP, 1f);
            p.rightMargin = UI.dp(this, 2);
            btn.setLayoutParams(p);
            btn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (key.equals(Store.prefs(SettingsActivity.this).getString("theme", "auto"))) return;
                    Store.set(SettingsActivity.this, "theme", key);
                    applyAppearance(false);
                }
            });
            seg.addView(btn);
        }
        seg.setBackground(UI.roundRect(this, Colors.surface2(dark), 9));
        LinearLayout.LayoutParams segLp = UI.lp(MATCH, WRAP);
        segLp.leftMargin = UI.dp(this, 14);
        segLp.rightMargin = UI.dp(this, 14);
        segLp.bottomMargin = UI.dp(this, 14);
        l.addView(seg, segLp);

        LinearLayout.LayoutParams lp = UI.lp(MATCH, WRAP);
        lp.leftMargin = UI.dp(this, 12);
        lp.rightMargin = UI.dp(this, 12);
        l.setLayoutParams(lp);
        return l;
    }

    private interface RowAction {
        void run(View v);
    }

    /** 和 row() 一样，但把被点的行传出来，用来做「从这一行展开」的动画 */
    private View rowLink(int icon, String label, String value, final RowAction click) {
        LinearLayout r = UI.row(this, true);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(UI.dp(this, 14), UI.dp(this, 13), UI.dp(this, 14), UI.dp(this, 13));
        r.setMinimumHeight(UI.dp(this, 50));
        r.setBackgroundColor(Colors.surface(dark));

        if (icon != 0) r.addView(UI.icon(this, icon, 18, Colors.text3(dark)), leftIconLp());
        r.addView(UI.text(this, label, 14.5f, Colors.text(dark)), UI.lp(MATCH, WRAP, 1f));
        TextView v = UI.text(this, value, 13f, Colors.text3(dark));
        v.setTypeface(Typeface.MONOSPACE);
        r.addView(v);

        r.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                click.run(x);
            }
        });
        UI.press(r);
        return r;
    }

    private View row(int icon, String label, String value, Runnable click) {
        LinearLayout r = UI.row(this, true);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(UI.dp(this, 14), UI.dp(this, 13), UI.dp(this, 14), UI.dp(this, 13));
        r.setMinimumHeight(UI.dp(this, 50));
        r.setBackgroundColor(Colors.surface(dark));

        if (icon != 0) r.addView(UI.icon(this, icon, 18, Colors.text3(dark)), leftIconLp());

        r.addView(UI.text(this, label, 14.5f, Colors.text(dark)), UI.lp(MATCH, WRAP, 1f));
        TextView v = UI.text(this, value, 13f, Colors.text3(dark));
        v.setTypeface(Typeface.MONOSPACE);
        r.addView(v);

        if (click != null) {
            r.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View x) {
                    click.run();
                }
            });
            UI.press(r);
        }
        return r;
    }

    private void promptRepo() {
        String hint = Store.isGitee(this)
                ? "账号/仓库名，例如 yourname/ideas" : "账号/仓库名，例如 ruorain/ideas";
        Sheet.showInput(this, dark, "仓库", hint, Store.repo(this), false, new Sheet.OnInput() {
            @Override
            public void onInput(String value) {
                Store.setRepo(SettingsActivity.this, value);
                rebuildBody();
            }
        });
    }

    private void promptBranch() {
        String hint = Store.isGitee(this) ? "master（Gitee 常见的默认分支）" : "main";
        Sheet.showInput(this, dark, "分支", hint, Store.branch(this), false, new Sheet.OnInput() {
            @Override
            public void onInput(String value) {
                Store.setBranch(SettingsActivity.this, value);
                rebuildBody();
            }
        });
    }

    private void promptToken() {
        boolean gitee = Store.isGitee(this);
        Sheet.showInput(this, dark, tokenTitle(),
                gitee ? "32 位左右的私人令牌（需要仓库读写权限）"
                        : "github_pat_...（Contents: Read and write）",
                Store.token(this), true, new Sheet.OnInput() {
                    @Override
                    public void onInput(String value) {
                        Store.setToken(SettingsActivity.this, value);
                        rebuildBody();
                    }
                });
    }

    /** 仓库区第一行：想在 GitHub 还是 Gitee 存笔记 */
    private void choosePlatform() {
        final String[] labels = {"GitHub", "Gitee（码云）"};
        Sheet.showOptions(this, dark, "仓库平台", "笔记存在哪个平台上",
                labels, new Sheet.OnPick() {
                    @Override
                    public void onPick(int index) {
                        int want = index == 1 ? Repo.GITEE : Repo.GITHUB;
                        boolean now = Repo.isGitee();
                        if (want == (now ? Repo.GITEE : Repo.GITHUB)) return;
                        Repo.setPlatform(SettingsActivity.this, want);
                        // 列表缓存是另一个平台仓库的快照，清掉免得串台
                        Store.saveCache(SettingsActivity.this, "");
                        rebuildBody();
                        Banner.show(SettingsActivity.this, dark,
                                "已切到 " + Store.platformLabel(SettingsActivity.this)
                                        + "，记得填仓库和令牌", false);
                    }
                });
    }

    private View sectionLabel(String s) {
        TextView t = UI.text(this, s, 11.5f, Colors.text3(dark));
        t.setLetterSpacing(0.06f);
        t.setPadding(UI.dp(this, 22), UI.dp(this, 20), UI.dp(this, 22), UI.dp(this, 7));
        return t;
    }

    private LinearLayout card(View... children) {
        LinearLayout l = UI.row(this, false);
        l.setBackground(UI.roundRect(this, Colors.surface(dark), 14, Colors.line(dark), 0.8f));
        l.setClipToOutline(true);
        for (int i = 0; i < children.length; i++) {
            if (i > 0) l.addView(UI.divider(this, dark));
            l.addView(children[i]);
        }
        LinearLayout.LayoutParams lp = UI.lp(MATCH, WRAP);
        lp.leftMargin = UI.dp(this, 12);
        lp.rightMargin = UI.dp(this, 12);
        l.setLayoutParams(lp);
        return l;
    }

    private LinearLayout.LayoutParams leftIconLp() {
        LinearLayout.LayoutParams p = UI.lp(UI.dp(this, 18), UI.dp(this, 18));
        p.rightMargin = UI.dp(this, 12);
        return p;
    }

    private View iconButton(int res, View.OnClickListener l) {
        FrameLayout box = new FrameLayout(this);
        box.setBackground(UI.roundRect(this, 0x00000000, 10));
        ImageView ic = UI.icon(this, res, 20, Colors.text2(dark));
        box.addView(ic, new FrameLayout.LayoutParams(UI.dp(this, 20), UI.dp(this, 20), Gravity.CENTER));
        box.setLayoutParams(UI.lp(UI.dp(this, 38), UI.dp(this, 38)));
        box.setOnClickListener(l);
        UI.press(box);
        return box;
    }
}
