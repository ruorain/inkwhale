package com.ruorain.ideas;

import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/**
 * 引导：四步，每步一句话 + 一个大按钮。
 * 原则：一屏只做一件事，术语全换成大白话，随时能跳过。
 *
 * 1 欢迎 → 2 拿钥匙 → 3 AI（可跳过）→ 4 完成
 */
public class OnboardingActivity extends BaseActivity {

    private static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;
    private static final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;
    private static final int STEPS = 4;
    private static final String TOKEN_URL = "https://github.com/settings/personal-access-tokens/new";
    private static final String GITEE_TOKEN_URL = "https://gitee.com/profile/personal_access_tokens";
    private static final String GITEE_REPO_URL = "https://gitee.com/projects/new";
    private static final String DEEPSEEK_KEY_URL = "https://platform.deepseek.com/api_keys";
    private static final String ZHIPU_KEY_URL = "https://bigmodel.cn/usercenter/proj-mgmt/apikeys";

    private int step = 0;
    private EditText tokenInput;
    private EditText aiKeyInput;
    private TextView repoRow;
    private String selectedRepo = "";
    private String pendingToken = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 从浏览器回来，剪贴板里正好是钥匙/仓库地址就自动填
        if (step == 1 && (pendingToken == null || pendingToken.isEmpty())) {
            String clip = readClipboard();
            if (Store.isGitee(this)) {
                if (looksLikeGiteeToken(clip)) {
                    pendingToken = clip;
                    if (tokenInput != null) tokenInput.setText(clip);
                } else if (looksLikeRepo(clip) && (selectedRepo == null || selectedRepo.isEmpty())) {
                    setSelectedRepo(clip);
                }
            } else if (clip != null && clip.startsWith("github_pat_")) {
                pendingToken = clip;
                if (tokenInput != null) tokenInput.setText(clip);
            }
        }
    }

    /** 形如 账号/仓库 的字符串 */
    private boolean looksLikeRepo(String s) {
        if (s == null) return false;
        String t = s.trim();
        if (!t.matches("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")) return false;
        return true;
    }

    private String readClipboard() {
        try {
            android.content.ClipboardManager cm =
                    (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm == null || cm.getPrimaryClip() == null || cm.getPrimaryClip().getItemCount() == 0) return "";
            CharSequence t = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
            return t == null ? "" : t.toString().trim();
        } catch (Exception e) {
            return "";
        }
    }

    private void render() {
        tokenInput = null;
        repoRow = null;

        LinearLayout col = UI.row(this, false);
        col.setBackgroundColor(Colors.bg(dark));
        col.setPadding(UI.dp(this, 26), UI.dp(this, 30), UI.dp(this, 26), UI.dp(this, 24));

        col.addView(progress());

        switch (step) {
            case 0:
                renderWelcome(col);
                break;
            case 1:
                renderKey(col);
                break;
            case 2:
                renderAi(col);
                break;
            default:
                renderDone(col);
                break;
        }

        // 小屏上内容可能超过一屏（Gitee 那步有两个输入框 + 两个跳转按钮），用滚动兜住
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setBackgroundColor(Colors.bg(dark));
        sv.addView(col);
        setContentView(sv);
    }

    // ── 进度：一个数字 + 一条细线，比六个圆点好懂 ──────────
    private View progress() {
        LinearLayout box = UI.row(this, false);

        TextView t = UI.text(this, "第 " + (step + 1) + " 步 / 共 " + STEPS + " 步",
                12f, Colors.text3(dark));
        box.addView(t);

        LinearLayout track = UI.row(this, true);
        View fill = new View(this);
        fill.setBackground(UI.roundRect(this, Colors.accent(this), 2));
        track.addView(fill, new LinearLayout.LayoutParams(0, UI.dp(this, 3),
                (step + 1f) / STEPS));
        View rest = new View(this);
        rest.setBackground(UI.roundRect(this, Colors.line(dark), 2));
        track.addView(rest, new LinearLayout.LayoutParams(0, UI.dp(this, 3),
                (STEPS - step - 1f) / STEPS));

        LinearLayout.LayoutParams tlp = UI.lp(MATCH, UI.dp(this, 3));
        tlp.topMargin = UI.dp(this, 10);
        tlp.bottomMargin = UI.dp(this, 38);
        box.addView(track, tlp);
        return box;
    }

    // ── 1 欢迎 ────────────────────────────────────────────
    private void renderWelcome(LinearLayout col) {
        col.setGravity(Gravity.CENTER_HORIZONTAL);

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.inkwhale);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(UI.dp(this, 96), UI.dp(this, 96));
        wlp.gravity = Gravity.CENTER_HORIZONTAL;
        wlp.topMargin = UI.dp(this, 22);
        col.addView(logo, wlp);

        col.addView(UI.spacer(this, 28));

        col.addView(big("把想法存进 " + Store.platformLabel(this)));
        col.addView(line("删了这个 app，想法也不会丢。"));

        LinearLayout promise = UI.row(this, false);
        promise.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams plp = UI.lp(MATCH, WRAP);
        plp.topMargin = UI.dp(this, 16);

        TextView p1 = UI.text(this, Store.isGitee(this)
                ? "笔记直接存在你自己的 Gitee 仓库" : "不用注册，不用云服务", 12.5f, Colors.text3(dark));
        p1.setGravity(Gravity.CENTER);
        promise.addView(p1);

        TextView p2 = UI.text(this, "这个 app 不收集你的任何信息", 12.5f, Colors.text3(dark));
        p2.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams p2lp = UI.lp(WRAP, WRAP);
        p2lp.topMargin = UI.dp(this, 5);
        promise.addView(p2, p2lp);

        col.addView(promise, plp);

        col.addView(UI.spacer(this, 26));

        // 存在哪里：GitHub / Gitee 二选一，默认 GitHub
        col.addView(UI.text(this, "存在哪里", 12.5f, Colors.text3(dark)));
        LinearLayout.LayoutParams pickLp = UI.lp(MATCH, WRAP);
        pickLp.topMargin = UI.dp(this, 8);
        col.addView(platformPicker(), pickLp);

        col.addView(UI.spacer(this, 22));

        col.addView(huge("开始", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                step = 1;
                render();
            }
        }));

        col.addView(small("先看看演示（不用配置）", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Store.setDemo(OnboardingActivity.this, true);
                Store.setDone(OnboardingActivity.this, true);
                goMain();
            }
        }));
    }

    // ── 2 拿钥匙 / 连仓库 ────────────────────────────────
    private void renderKey(LinearLayout col) {
        if (Store.isGitee(this)) renderGitee(col);
        else renderGithub(col);
    }

    /** GitHub：只要令牌；仓库不存在时 app 能自己建，所以不逼用户现在建 */
    private void renderGithub(LinearLayout col) {
        col.addView(big("拿一把钥匙"));
        col.addView(line("点下面的按钮，登录 GitHub，生成一把 PAT，复制回来。\n权限勾 Contents 读写就行。"));

        col.addView(UI.spacer(this, 22));

        col.addView(huge("打开 GitHub", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openWeb(TOKEN_URL, "GitHub", v);
            }
        }));

        col.addView(UI.spacer(this, 22));

        col.addView(UI.text(this, "钥匙粘在这里", 13f, Colors.text3(dark)));

        tokenInput = new EditText(this);
        tokenInput.setText(pendingToken);
        tokenInput.setHint("github_pat_...");
        tokenInput.setHintTextColor(Colors.text3(dark));
        tokenInput.setTextColor(Colors.text(dark));
        tokenInput.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tokenInput.setTypeface(Typeface.MONOSPACE);
        tokenInput.setBackground(UI.roundRect(this, Colors.surface(dark), 12, Colors.line(dark), 0.8f));
        tokenInput.setPadding(UI.dp(this, 13), UI.dp(this, 13), UI.dp(this, 13), UI.dp(this, 13));
        tokenInput.setSingleLine(false);
        tokenInput.setMaxLines(3);
        LinearLayout.LayoutParams tlp = UI.lp(MATCH, WRAP);
        tlp.topMargin = UI.dp(this, 8);
        col.addView(tokenInput, tlp);

        col.addView(UI.spacer(this, 14));

        col.addView(huge("粘好了", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                submitToken();
            }
        }));

        col.addView(small("先跳过", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                goMain();
            }
        }));
    }

    /**
     * Gitee：仓库没法替用户建，所以这一步直接收「仓库 + 私人令牌」两样东西，
     * 先给两个跳转按钮（建仓库、生成令牌），再让用户填回来，最后当场验证仓库读得到。
     */
    private void renderGitee(LinearLayout col) {
        col.addView(big("连上 Gitee 仓库"));
        col.addView(line("三步走，一次弄完。令牌和仓库都填好就能用。"));

        // ① 建仓库
        col.addView(stepTitle("① 建一个仓库", "还没有的话先建一个，空的也行"));
        col.addView(pill("打开 Gitee 建仓库", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openWeb(GITEE_REPO_URL, "新建仓库", v);
            }
        }));

        // ② 拿令牌
        col.addView(stepTitle("② 拿到私人令牌", "生成时权限勾上 projects"));
        col.addView(pill("打开令牌页面", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openWeb(GITEE_TOKEN_URL, "生成私人令牌", v);
            }
        }));
        col.addView(UI.spacer(this, 8));
        tokenInput = inputBox("把令牌粘在这里", true);
        tokenInput.setText(pendingToken);
        col.addView(tokenInput);

        // ③ 选仓库（点一下从列表里选，不用手打账号名）
        col.addView(stepTitle("③ 选一个仓库", "点下面这一栏，从你的仓库里点选"));
        repoRow = UI.text(this, "", 13.5f, Colors.text2(dark));
        repoRow.setBackground(UI.roundRect(this, Colors.surface(dark), 12, Colors.line(dark), 0.8f));
        repoRow.setPadding(UI.dp(this, 14), UI.dp(this, 14), UI.dp(this, 14), UI.dp(this, 14));
        repoRow.setSingleLine(true);
        repoRow.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        repoRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickRepo();
            }
        });
        col.addView(repoRow);
        refreshRepoRow();

        col.addView(UI.spacer(this, 24));

        col.addView(huge("连上", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                submitGitee();
            }
        }));

        col.addView(small("先跳过", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                goMain();
            }
        }));
    }

    /** 小标题 + 一句说明，撑起「三步走」的结构感 */
    private View stepTitle(String title, String sub) {
        LinearLayout box = UI.row(this, false);
        TextView h = UI.text(this, title, 15f, Colors.text(dark), Typeface.BOLD);
        TextView s = UI.text(this, sub, 12.5f, Colors.text3(dark));
        LinearLayout.LayoutParams slp = UI.lp(WRAP, WRAP);
        slp.topMargin = UI.dp(this, 3);
        box.addView(h);
        box.addView(s, slp);
        LinearLayout.LayoutParams lp = UI.lp(MATCH, WRAP);
        lp.topMargin = UI.dp(this, 20);
        lp.bottomMargin = UI.dp(this, 9);
        box.setLayoutParams(lp);
        return box;
    }

    /** 小胶囊按钮：比大按钮轻，适合「打开某某页面」这种辅助动作 */
    private TextView pill(String label, View.OnClickListener l) {
        TextView btn = UI.text(this, label, 13f, Colors.accent(this), Typeface.BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setBackground(UI.roundRect(this, Colors.accentSoft(this, dark), 9));
        btn.setPadding(UI.dp(this, 13), UI.dp(this, 9), UI.dp(this, 13), UI.dp(this, 9));
        btn.setLayoutParams(UI.lp(WRAP, WRAP));
        btn.setOnClickListener(l);
        UI.press(btn);
        return btn;
    }

    private void setSelectedRepo(String repo) {
        selectedRepo = repo == null ? "" : repo.trim();
        refreshRepoRow();
    }

    private void refreshRepoRow() {
        if (repoRow == null) return;
        boolean has = selectedRepo != null && !selectedRepo.isEmpty();
        repoRow.setText(has ? selectedRepo + "   ›" : "点这里选仓库   ›");
        repoRow.setTextColor(has ? Colors.text(dark) : Colors.text3(dark));
    }

    private void openWeb(String url, String title, View from) {
        Intent i = new Intent(OnboardingActivity.this, WebViewActivity.class);
        i.putExtra("url", url);
        i.putExtra("title", title);
        OpenAnim.launch(this, i, from);
    }

    private EditText inputBox(String hint, boolean secret) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(Colors.text3(dark));
        e.setTextColor(Colors.text(dark));
        e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12.5f);
        e.setTypeface(Typeface.MONOSPACE);
        e.setBackground(UI.roundRect(this, Colors.surface(dark), 12, Colors.line(dark), 0.8f));
        e.setPadding(UI.dp(this, 13), UI.dp(this, 13), UI.dp(this, 13), UI.dp(this, 13));
        e.setSingleLine(true);
        if (secret) {
            e.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        }
        return e;
    }

    /** Gitee：先验令牌，再验仓库读得到（顺便把分支对上），都过了才进下一步 */
    private void submitGitee() {
        final String t = tokenInput == null ? "" : tokenInput.getText().toString().trim();
        if (!looksLikeGiteeToken(t)) {
            Banner.show(this, dark, "先贴私人令牌：Gitee「设置 → 私人令牌」生成的那一串", false);
            return;
        }
        if (selectedRepo == null || !looksLikeRepo(selectedRepo)) {
            Banner.show(this, dark, "先在第三步选一个仓库", false);
            pickRepo();
            return;
        }
        final String repoFinal = selectedRepo;

        Banner.show(this, dark, "检查中…", true);
        GitHubApi.whoAmI(t, new GitHubApi.Cb<String>() {
            @Override
            public void ok(String login) {
                Store.setToken(OnboardingActivity.this, t);
                Store.setDemo(OnboardingActivity.this, false);
                checkRepoThenContinue(t, login, repoFinal, false);
            }

            @Override
            public void err(String message) {
                Banner.hide(OnboardingActivity.this);
                Banner.show(OnboardingActivity.this, dark, "这把钥匙用不了：" + message, false);
            }
        });
    }

    /**
     * 验证仓库读得到。Gitee 的仓库路径用的是「登录名」，不是昵称，
     * 如果账号写错了（很常见），自动换成登录名再试一次。
     */
    private void checkRepoThenContinue(final String token, final String login,
                                       final String repo, final boolean retried) {
        GitHubApi.repoInfo(repo, token, new GitHubApi.Cb<GitHubApi.RepoInfo>() {
            @Override
            public void ok(GitHubApi.RepoInfo info) {
                Banner.hide(OnboardingActivity.this);
                String full = (info.fullName == null || info.fullName.isEmpty()) ? repo : info.fullName;
                Store.setRepo(OnboardingActivity.this, full);
                if (info.defaultBranch != null && !info.defaultBranch.isEmpty()) {
                    Store.setBranch(OnboardingActivity.this, info.defaultBranch);
                }
                step = 2;
                render();
                if (info.size == 0) {
                    // 空仓库也能用：进主页后会自动写一个说明文件把分支建出来
                    Banner.show(OnboardingActivity.this, dark, "仓库还是空的，进去后会自动建好", false);
                }
            }

            @Override
            public void err(String message) {
                Banner.hide(OnboardingActivity.this);
                int slash = repo.indexOf('/');
                String owner = slash > 0 ? repo.substring(0, slash) : repo;
                String name = slash > 0 ? repo.substring(slash + 1) : "";
                if (!retried && login != null && !login.isEmpty()
                        && !login.equalsIgnoreCase(owner) && !name.isEmpty()) {
                    String fixed = login + "/" + name;
                    Banner.show(OnboardingActivity.this, dark,
                            "账号要用 Gitee 登录名 " + login + "，换成 " + fixed + " 再试一次", false);
                    checkRepoThenContinue(token, login, fixed, true);
                    return;
                }
                Banner.show(OnboardingActivity.this, dark,
                        "仓库读不到：" + message
                                + "\n检查：① 仓库名对不对 ② Gitee 上建好了没 ③ 令牌勾了 projects 没", false);
            }
        });
    }

    /** 把令牌能访问的仓库列出来，点一个就填进输入框，避免手打出错 */
    /** 把令牌能访问的仓库列出来，点一个就选中；只有一个的情况下直接选它 */
    private void pickRepo() {
        final String t = tokenInput == null ? "" : tokenInput.getText().toString().trim();
        if (!looksLikeGiteeToken(t)) {
            Banner.show(this, dark, "先在上面贴好私人令牌，我才能列你的仓库", false);
            return;
        }
        Banner.show(this, dark, "正在读仓库列表…", true);
        GitHubApi.listRepos(t, new GitHubApi.Cb<List<String>>() {
            @Override
            public void ok(final List<String> repos) {
                Banner.hide(OnboardingActivity.this);
                if (repos == null || repos.isEmpty()) {
                    Banner.show(OnboardingActivity.this, dark,
                            "这个令牌看不到仓库，先去 Gitee 建一个", false);
                    return;
                }
                if (repos.size() == 1) {
                    setSelectedRepo(repos.get(0));
                    Banner.show(OnboardingActivity.this, dark, "已选：" + repos.get(0), false);
                    return;
                }
                String[] names = repos.toArray(new String[0]);
                Sheet.showOptions(OnboardingActivity.this, dark, "选一个仓库",
                        "笔记会存进这个仓库", names, new Sheet.OnPick() {
                            @Override
                            public void onPick(int index) {
                                setSelectedRepo(repos.get(index));
                            }
                        });
            }

            @Override
            public void err(String message) {
                Banner.hide(OnboardingActivity.this);
                Banner.show(OnboardingActivity.this, dark, "读不到仓库列表：" + message, false);
            }
        });
    }

    private void submitToken() {
        final String t = tokenInput.getText().toString().trim();
        final boolean gitee = Store.isGitee(this);
        if (gitee) {
            // Gitee 的私人令牌就是一串 32 位左右的字符，没有固定前缀
            if (!looksLikeGiteeToken(t)) {
                Banner.show(this, dark, "不对，Gitee 私人令牌是一串 32 位左右的字符", false);
                return;
            }
        } else if (!t.startsWith("github_pat_") && !t.startsWith("ghp_")) {
            Banner.show(this, dark, "不对，钥匙应该以 github_pat_ 开头", false);
            return;
        }
        Banner.show(this, dark, "检查中…", true);
        GitHubApi.whoAmI(t, new GitHubApi.Cb<String>() {
            @Override
            public void ok(String login) {
                Banner.hide(OnboardingActivity.this);
                Store.setToken(OnboardingActivity.this, t);
                Store.setDemo(OnboardingActivity.this, false);

                String cur = Store.repo(OnboardingActivity.this);
                String curOwner = cur.contains("/") ? cur.substring(0, cur.indexOf('/')) : "";
                if (login != null && !login.isEmpty() && !login.equalsIgnoreCase(curOwner)) {
                    String guess = login + "/ideas";
                    if (gitee) {
                        // Gitee 不能自动建仓库：先猜一个名字，找不到时主界面会提示去网页建好
                        Banner.show(OnboardingActivity.this, dark,
                                "记住这个名字：" + guess + "（Gitee 上先在网页建好它）", false);
                    }
                    Store.setRepo(OnboardingActivity.this, guess);
                }
                step = 2;
                render();
            }

            @Override
            public void err(String message) {
                Banner.hide(OnboardingActivity.this);
                Banner.show(OnboardingActivity.this, dark, "这把钥匙用不了：" + message, false);
            }
        });
    }

    /** Gitee 私人令牌：32 位左右的字母数字串，宽松判断即可 */
    private boolean looksLikeGiteeToken(String t) {
        if (t == null) return false;
        t = t.trim();
        if (t.length() < 16 || t.length() > 128) return false;
        for (int i = 0; i < t.length(); i++) {
            char ch = t.charAt(i);
            boolean ok = (ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'z')
                    || (ch >= 'A' && ch <= 'Z') || ch == '_' || ch == '-';
            if (!ok) return false;
        }
        return true;
    }

    /** 欢迎页上的 GitHub / Gitee 二选一 */
    private View platformPicker() {
        LinearLayout seg = UI.row(this, true);
        seg.setBackground(UI.roundRect(this, Colors.surface2(dark), 11));
        seg.setPadding(UI.dp(this, 4), UI.dp(this, 4), UI.dp(this, 4), UI.dp(this, 4));

        String[] names = {"GitHub", "Gitee（码云）"};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            boolean on = (idx == 1) == Store.isGitee(this);
            TextView btn = UI.text(this, names[i], 13f,
                    on ? Colors.text(dark) : Colors.text2(dark), Typeface.BOLD);
            btn.setGravity(Gravity.CENTER);
            btn.setBackground(UI.roundRect(this, on ? Colors.surface(dark) : 0x00000000, 8));
            btn.setPadding(0, UI.dp(this, 10), 0, UI.dp(this, 10));
            btn.setLayoutParams(UI.lp(0, WRAP, 1f));
            btn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if ((idx == 1) == Store.isGitee(OnboardingActivity.this)) return;
                    Repo.setPlatform(OnboardingActivity.this,
                            idx == 1 ? Repo.GITEE : Repo.GITHUB);
                    Store.saveCache(OnboardingActivity.this, "");
                    render();
                }
            });
            seg.addView(btn);
        }
        return seg;
    }

    // ── 3 AI（可跳过）─────────────────────────────────────
    private void renderAi(LinearLayout col) {
        final boolean zhipu = "zhipu".equals(Store.aiProvider(this));

        col.addView(big("要用 AI 吗？"));
        col.addView(line("可以让它帮你整理想法、写周报。\n不想用就点下面灰的按钮。"));

        // 服务商二选一：选完下面的快捷入口和输入提示都跟着变
        col.addView(stepTitle("用哪个", "两个都能用，先配一个就行"));
        LinearLayout seg = UI.row(this, true);
        seg.setBackground(UI.roundRect(this, Colors.surface2(dark), 11));
        seg.setPadding(UI.dp(this, 4), UI.dp(this, 4), UI.dp(this, 4), UI.dp(this, 4));
        String[] names = {"DeepSeek", "智谱 GLM"};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            boolean on = (idx == 1) == zhipu;
            TextView btn = UI.text(this, names[i], 13f,
                    on ? Colors.text(dark) : Colors.text2(dark), Typeface.BOLD);
            btn.setGravity(Gravity.CENTER);
            btn.setBackground(UI.roundRect(this, on ? Colors.surface(dark) : 0x00000000, 8));
            btn.setPadding(0, UI.dp(this, 10), 0, UI.dp(this, 10));
            btn.setLayoutParams(UI.lp(0, WRAP, 1f));
            btn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if ((idx == 1) == zhipu) return;
                    Store.setAiProvider(OnboardingActivity.this, idx == 1 ? "zhipu" : "deepseek");
                    // 顺手把默认模型切到对应家（0 = DeepSeek Flash，2 = 智谱 GLM-4.5）
                    Store.setInt(OnboardingActivity.this, "aiModelIndex", idx == 1 ? 2 : 0);
                    render();
                }
            });
            seg.addView(btn);
        }
        col.addView(seg);

        String saved = zhipu ? Store.zhipuKey(this) : Store.deepseekKey(this);
        col.addView(stepTitle(zhipu ? "智谱的 API Key" : "DeepSeek 的 API Key",
                zhipu ? "形如 xxxx.xxxx，在智谱开放平台申请" : "形如 sk-xxx，在 DeepSeek 开放平台申请"));

        // 快捷入口：直接打开对应平台申请 Key 的页面，回来从剪贴板粘
        col.addView(pill(zhipu ? "打开智谱开放平台" : "打开 DeepSeek 开放平台",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openWeb(zhipu ? ZHIPU_KEY_URL : DEEPSEEK_KEY_URL, "申请 API Key", v);
                    }
                }));

        aiKeyInput = inputBox(zhipu ? "把 Key 粘在这里" : "sk-...", true);
        if (saved != null && !saved.isEmpty()) aiKeyInput.setText(saved);
        LinearLayout.LayoutParams ilp = UI.lp(MATCH, WRAP);
        ilp.topMargin = UI.dp(this, 8);
        col.addView(aiKeyInput, ilp);

        col.addView(UI.spacer(this, 14));

        col.addView(huge("用这个", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String k = aiKeyInput.getText().toString().trim();
                if (!k.isEmpty()) {
                    if (zhipu) {
                        if (!k.contains(".")) {
                            Banner.show(OnboardingActivity.this, dark,
                                    "智谱 Key 一般是 xxxx.xxxx 这种两段的，再看看", false);
                            return;
                        }
                        Store.set(OnboardingActivity.this, "zhipuKey", k);
                        Store.setAiProvider(OnboardingActivity.this, "zhipu");
                        Store.setInt(OnboardingActivity.this, "aiModelIndex", 2);
                    } else {
                        if (!k.startsWith("sk-")) {
                            Banner.show(OnboardingActivity.this, dark,
                                    "DeepSeek Key 一般以 sk- 开头，再看看", false);
                            return;
                        }
                        Store.set(OnboardingActivity.this, "deepseekKey", k);
                        Store.setAiProvider(OnboardingActivity.this, "deepseek");
                        Store.setInt(OnboardingActivity.this, "aiModelIndex", 0);
                    }
                }
                step = 3;
                render();
            }
        }));

        col.addView(small("不用，跳过", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                step = 3;
                render();
            }
        }));
    }

    // ── 4 完成 ────────────────────────────────────────────
    private void renderDone(LinearLayout col) {
        col.setGravity(Gravity.CENTER_HORIZONTAL);

        col.addView(UI.spacer(this, 56));

        TextView mark = UI.text(this, "✓", 34f, Colors.accent(this), Typeface.BOLD);
        mark.setGravity(Gravity.CENTER);
        mark.setBackground(UI.circle(this, Colors.accentSoft(this, dark)));
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(UI.dp(this, 68), UI.dp(this, 68));
        mlp.gravity = Gravity.CENTER_HORIZONTAL;
        col.addView(mark, mlp);

        col.addView(UI.spacer(this, 24));

        col.addView(big("可以开始了"));
        col.addView(line("点右下角的 + 写第一篇。\n想聊天就点右上角的聊天气泡。"));

        col.addView(UI.spacer(this, 40));

        col.addView(huge("写第一篇", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Store.setDone(OnboardingActivity.this, true);
                Intent i = new Intent(OnboardingActivity.this, EditorActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                finish();
            }
        }));

        col.addView(small("先逛逛", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Store.setDone(OnboardingActivity.this, true);
                goMain();
            }
        }));
    }

    // ── 组件 ──────────────────────────────────────────────
    private TextView big(String s) {
        TextView t = UI.text(this, s, 26f, Colors.text(dark), Typeface.BOLD);
        t.setLineSpacing(UI.dp(this, 2), 1f);
        LinearLayout.LayoutParams lp = UI.lp(MATCH, WRAP);
        lp.bottomMargin = UI.dp(this, 12);
        t.setLayoutParams(lp);
        return t;
    }

    private TextView line(String s) {
        TextView t = UI.text(this, s, 15f, Colors.text2(dark));
        t.setLineSpacing(UI.dp(this, 6), 1f);
        return t;
    }

    private TextView huge(String s, View.OnClickListener l) {
        TextView btn = UI.text(this, s, 17f, 0xFFFFFFFF, Typeface.BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setBackground(UI.roundRect(this, Colors.accent(this), 14));
        btn.setPadding(0, UI.dp(this, 18), 0, UI.dp(this, 18));
        btn.setLayoutParams(UI.lp(MATCH, WRAP));
        btn.setOnClickListener(l);
        UI.press(btn);
        return btn;
    }

    private TextView small(String s, View.OnClickListener l) {
        TextView btn = UI.text(this, s, 14f, Colors.text3(dark));
        btn.setGravity(Gravity.CENTER);
        btn.setBackground(UI.roundRect(this, Colors.surface(dark), 14));
        btn.setPadding(0, UI.dp(this, 15), 0, UI.dp(this, 15));
        LinearLayout.LayoutParams lp = UI.lp(MATCH, WRAP);
        lp.topMargin = UI.dp(this, 10);
        btn.setLayoutParams(lp);
        btn.setOnClickListener(l);
        UI.press(btn);
        return btn;
    }

    private void goMain() {
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
        overridePendingTransition(R.anim.enter, R.anim.exit);
        finish();
    }
}
