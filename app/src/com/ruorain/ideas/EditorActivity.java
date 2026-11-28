package com.ruorain.ideas;

import android.app.Activity;
import android.app.AlertDialog;
import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class EditorActivity extends BaseActivity {

    private static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;
    private static final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;
    private static final Pattern VER = Pattern.compile("(?m)^>\\s*(V\\d+(?:\\.\\d+)*)");

    private EditText editor;
    private TextView status;
    private TextView docName;
    private TextView pathLabel;
    private LinearLayout root;        // 整页根容器，展开/收起动画都作用在它上面

    private String path;      // null 表示新建
    private String sha;       // null 表示新建
    private String original;  // 打开时的原文，用于归档和判断是否改过
    private boolean exitAfterSave;  // 返回时保存成功后再收起，别停在页面上
    private boolean busy;
    private boolean closing;

    private int[] animRect;   // 从列表哪一行展开来的（窗口坐标 left, top, w, h）
    private int[] titleRect;  // 那一行标题的位置
    private String flyTitle;  // 飞进标题栏的标题文字
    private String syncNote = "";   // 底部状态行里的同步提示
    private boolean programmatic;   // 正在程序性 setText
    private boolean userEdited;     // 用户自己改过正文
    private TextView syncLabel;     // 底部右侧「本地草稿 / 已同步」

    /** 编辑器用透明窗口主题，展开/收起时列表能透出来 */
    @Override
    protected int themeRes() {
        return dark ? R.style.AppTheme_Card_Dark : R.style.AppTheme_Card_Light;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        path = getIntent().getStringExtra("path");
        animRect = getIntent().getIntArrayExtra("animRect");
        titleRect = getIntent().getIntArrayExtra("titleRect");
        flyTitle = getIntent().getStringExtra("titleText");
        // 旋转重建时不要重放展开动画：坐标已经失效了
        if (savedInstanceState != null) animRect = null;
        setContentView(build());

        // 第一帧先藏起来，等布局算完再从那一行撑开
        if (animRect != null) {
            OpenAnim.hideBeforeEnter(root);
        } else {
            // 没有起点（分享进来、AI 整理成一篇）：轻淡入，别硬切
            root.setAlpha(0f);
            root.animate().alpha(1f).setDuration(160).start();
        }

        if (path != null) {
            loadFile();
        } else {
            String prefill = getIntent().getStringExtra("prefill");
            if (prefill != null && !prefill.isEmpty()) preparePrefill(prefill);
            else prepareNew();
        }

        if (animRect != null) prepareEnterAnimation();
    }

    // ── 构建 ──────────────────────────────────────────────
    private View build() {
        LinearLayout col = UI.row(this, false);
        root = col;
        col.setBackgroundColor(Colors.bg(dark));

        col.addView(buildBar());
        col.addView(buildEditor(), UI.lp(MATCH, 0, 1f));
        col.addView(buildStatus());
        col.addView(buildToolbar());
        return col;
    }

    private View buildBar() {
        LinearLayout bar = UI.row(this, true);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(UI.dp(this, 8), UI.dp(this, 10), UI.dp(this, 8), UI.dp(this, 10));

        bar.addView(iconButton(R.drawable.ic_arrow_left, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // 和系统返回键走同一条路：改过就自动存，再收起
                onBackPressed();
            }
        }));

        LinearLayout mid = UI.row(this, false);
        mid.setGravity(Gravity.CENTER);
        docName = UI.text(this, "未命名想法.md", 14f, Colors.text(dark), Typeface.BOLD);
        docName.setMaxLines(1);
        docName.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        mid.addView(docName);
        pathLabel = UI.text(this, "新建", 11f, Colors.text3(dark));
        LinearLayout.LayoutParams plp = UI.lp(WRAP, WRAP);
        plp.topMargin = UI.dp(this, 2);
        mid.addView(pathLabel, plp);
        bar.addView(mid, UI.lp(MATCH, WRAP, 1f));

        bar.addView(iconButton(R.drawable.ic_eye, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(EditorActivity.this, PreviewActivity.class);
                i.putExtra("content", editor.getText().toString());
                i.putExtra("title", docName.getText().toString());
                OpenAnim.launch(EditorActivity.this, i, v);
            }
        }));
        bar.addView(iconButton(R.drawable.ic_cloud_upload, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveDialog();
            }
        }));
        return bar;
    }

    private View buildEditor() {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setClipToPadding(false);
        sv.setPadding(UI.dp(this, 20), UI.dp(this, 4), UI.dp(this, 20), UI.dp(this, 16));

        editor = new EditText(this);
        editor.setBackground(null);
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13.4f);
        editor.setLineSpacing(UI.dp(this, 6), 1f);
        editor.setTextColor(Colors.text(dark));
        editor.setHintTextColor(Colors.text3(dark));
        editor.setHint("开始写…");
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setPadding(0, 0, 0, 0);
        editor.setVerticalScrollBarEnabled(false);

        editor.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {}

            @Override
            public void afterTextChanged(Editable s) {
                // 程序性写入（本地缓存、网络回包、AI 整理）不算用户改动
                if (!programmatic) userEdited = true;
                updateStatus();
            }
        });

        sv.addView(editor, new ScrollView.LayoutParams(MATCH, WRAP));
        return sv;
    }

    private View buildStatus() {
        LinearLayout bar = UI.row(this, true);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(UI.dp(this, 20), UI.dp(this, 8), UI.dp(this, 20), UI.dp(this, 8));
        bar.setBackgroundColor(Colors.bg(dark));

        status = UI.text(this, "", 11.5f, Colors.text3(dark));
        status.setTypeface(Typeface.MONOSPACE);
        bar.addView(status, UI.lp(MATCH, WRAP, 1f));

        syncLabel = UI.text(this, sha == null ? "本地草稿" : "已同步", 11.5f, Colors.text3(dark));
        syncLabel.setTypeface(Typeface.MONOSPACE);
        bar.addView(syncLabel);
        return bar;
    }

    private void updateStatus() {
        if (status == null || editor == null) return;
        String s = editor.getText().toString();
        int chars = s.length();
        int lines = s.split("\n", -1).length;
        status.setText(chars + " 字 · " + lines + " 行"
                + (syncNote.isEmpty() ? "" : " · " + syncNote));
    }

    /** 程序性写正文：不动「用户改过」标记 */
    private void setEditorText(String text) {
        programmatic = true;
        editor.setText(text);
        programmatic = false;
        editor.setSelection(0);
        updateStatus();
    }

    private void setSyncNote(String note) {
        syncNote = note == null ? "" : note;
        updateStatus();
    }

    private View buildToolbar() {
        LinearLayout wrap = UI.row(this, true);
        wrap.setPadding(UI.dp(this, 10), UI.dp(this, 8), UI.dp(this, 10), UI.dp(this, 10));
        wrap.setBackgroundColor(Colors.surface(dark));
        wrap.setMinimumHeight(UI.dp(this, 52));

        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout tools = UI.row(this, true);
        tools.setGravity(Gravity.CENTER_VERTICAL);

        int[] icons = {
                R.drawable.ic_bold, R.drawable.ic_italic,
                R.drawable.ic_heading_1, R.drawable.ic_heading_2, R.drawable.ic_heading_3,
                R.drawable.ic_quote, R.drawable.ic_list, R.drawable.ic_list_ordered,
                R.drawable.ic_square_check, R.drawable.ic_code, R.drawable.ic_table,
                R.drawable.ic_link, R.drawable.ic_image, R.drawable.ic_minus
        };
        for (int i = 0; i < icons.length; i++) {
            FrameLayout btn = new FrameLayout(this);
            btn.setBackground(UI.roundRect(this, 0x00000000, 8));
            ImageView ic = UI.icon(this, icons[i], 19, Colors.text2(dark));
            btn.addView(ic, new FrameLayout.LayoutParams(UI.dp(this, 19), UI.dp(this, 19), Gravity.CENTER));
            btn.setLayoutParams(UI.lp(UI.dp(this, 38), UI.dp(this, 36)));
            final int res = icons[i];
            btn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    insertMarkdown(res);
                }
            });
            tools.addView(btn);
        }

        hs.addView(tools);

        // 右侧固定区：分隔 + AI（不参与横向滚动，永远可见）
        View sep = new View(this);
        sep.setBackgroundColor(Colors.line(dark));
        LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(UI.dp(this, 1), UI.dp(this, 18));
        sepLp.leftMargin = UI.dp(this, 5);
        sepLp.rightMargin = UI.dp(this, 5);
        wrap.addView(sep, sepLp);

        TextView aiBtn = UI.text(this, "AI 整理", 12.5f, Colors.accent(this), Typeface.BOLD);
        aiBtn.setGravity(Gravity.CENTER);
        aiBtn.setBackground(UI.roundRect(this, Colors.accentSoft(this, dark), 8));
        aiBtn.setPadding(UI.dp(this, 10), 0, UI.dp(this, 10), 0);
        aiBtn.setLayoutParams(UI.lp(WRAP, UI.dp(this, 34)));
        aiBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmPolish();
            }
        });
        UI.press(aiBtn);
        wrap.addView(aiBtn);

        LinearLayout.LayoutParams hl = UI.lp(0, WRAP, 1f);
        wrap.addView(hs, hl);
        return wrap;
    }

    // ── DeepSeek ──────────────────────────────────────────
    /** 整理会改写正文，先让用户确认 */
    private void confirmPolish() {
        String body = editor.getText().toString().trim();
        if (body.isEmpty()) {
            Banner.show(this, dark, "还没有内容可以整理", false);
            return;
        }
        Sheet.showOptions(this, dark, "让 AI 整理这篇？",
                "会改写当前正文（加小标题、理清条理）。\n原文会存到本地草稿，写坏了可以退出不保存。",
                new String[]{"开始整理"},
                new Sheet.OnPick() {
                    @Override
                    public void onPick(int index) {
                        aiPolish();
                    }
                });
    }

    private void aiPolish() {
        String key = Store.deepseekKey(this);
        if (key.isEmpty()) {
            toast("先去设置里填 DeepSeek API Key");
            return;
        }
        final String src = editor.getText().toString();
        if (src.trim().isEmpty()) {
            toast("内容是空的");
            return;
        }
        Banner.show(this, dark, "DeepSeek 正在整理…", true);
        DeepSeek.polish(key, src, new DeepSeek.Cb() {
            @Override
            public void ok(String out) {
                Banner.hide(EditorActivity.this);
                setEditorText(out);
                // AI 结果算作用户内容：别让还没回来的网络回包把它冲掉
                userEdited = true;
                Banner.show(EditorActivity.this, dark, "整理完成，记得保存", false);
            }

            @Override
            public void err(String message) {
                Banner.hide(EditorActivity.this);
                Banner.show(EditorActivity.this, dark, message, false);
            }
        });
    }

    private void insertMarkdown(int res) {
        String snippet = "**粗体**";
        if (res == R.drawable.ic_heading_1) snippet = "\n# 标题\n";
        else if (res == R.drawable.ic_heading_2) snippet = "\n## 小标题\n";
        else if (res == R.drawable.ic_heading_3) snippet = "\n### 更小标题\n";
        else if (res == R.drawable.ic_italic) snippet = "*斜体*";
        else if (res == R.drawable.ic_quote) snippet = "\n> 引用\n";
        else if (res == R.drawable.ic_list) snippet = "\n- 条目\n";
        else if (res == R.drawable.ic_list_ordered) snippet = "\n1. 条目\n";
        else if (res == R.drawable.ic_square_check) snippet = "\n- [ ] 待办\n";
        else if (res == R.drawable.ic_code) snippet = "\n```\n代码\n```\n";
        else if (res == R.drawable.ic_table) snippet = "\n| 列 | 列 |\n| --- | --- |\n| 值 | 值 |\n";
        else if (res == R.drawable.ic_link) snippet = "[链接](https://)";
        else if (res == R.drawable.ic_image) snippet = "![图片](路径)";
        else if (res == R.drawable.ic_minus) snippet = "\n---\n";

        int start = Math.max(0, editor.getSelectionStart());
        editor.getText().insert(start, snippet);
        editor.setSelection(Math.min(editor.getText().length(), start + snippet.length()));
    }

    // ── 进场 / 退场（共用 OpenAnim：从列表那一行原地弹开 / 收回到那一行）──
    private boolean expanding;

    private void prepareEnterAnimation() {
        expanding = true;
        OpenAnim.enter(this, root, docName, animRect, titleRect, flyTitle, dark,
                new Runnable() {
                    @Override
                    public void run() {
                        expanding = false;
                    }
                });
    }

    private void closeWithCollapse() {
        if (closing) return;
        closing = true;
        if (expanding) {
            // 还在展开就别收，直接关，免得两套动画打架
            finish();
            return;
        }
        OpenAnim.collapse(this, root, docName, animRect, dark, new Runnable() {
            @Override
            public void run() {
                finish();
            }
        });
    }

    // ── 加载 ──────────────────────────────────────────────
    private void prepareNew() {
        docName.setText("未命名想法.md");
        pathLabel.setText("新建 · ideas/");
        programmatic = true;
        editor.setText("# \n\n> V0.1 · " + nowStamp() + " · raw\n\n");
        programmatic = false;
        editor.setSelection(2);
        userEdited = false;
        updateStatus();
    }

    private void preparePrefill(String text) {
        docName.setText("未命名想法.md");
        pathLabel.setText("新建 · ideas/");
        setEditorText(text);
        userEdited = false;
    }

    private String nowStamp() {
        java.text.SimpleDateFormat f =
                new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US);
        return f.format(new java.util.Date());
    }

    /** 保证正文有一行 `> V0.x · 时间 · 状态`，没有就补在 H1 下面 */
    private String ensureMeta(String body) {
        if (Pattern.compile("(?m)^>\\s*V\\d+").matcher(body).find()) return body;
        String meta = "> V0.1 · " + nowStamp() + " · raw";
        String[] lines = body.split("\n", -1);
        StringBuilder sb = new StringBuilder();
        boolean inserted = false;
        for (String l : lines) {
            sb.append(l).append('\n');
            if (!inserted && l.trim().startsWith("# ")) {
                sb.append('\n').append(meta).append('\n');
                inserted = true;
            }
        }
        if (!inserted) sb.insert(0, meta + "\n\n");
        return sb.toString();
    }

    private void loadFile() {
        String token = Store.token(this);
        final String cached = Store.cachedFile(this, path);
        final String draft = Store.loadDraft(this, path);
        final boolean hasDraft = draft != null && !draft.isEmpty();
        final String fallback = hasDraft ? draft : cached;
        final boolean hadLocal = fallback != null && !fallback.isEmpty();

        // 本地有就先上屏：断网、弱网都能立刻看到、立刻改
        if (hadLocal) {
            setEditorText(fallback);
            userEdited = false;
        }
        String name = path.substring(path.lastIndexOf('/') + 1);
        docName.setText(name);
        pathLabel.setText(path.contains("/") ? path.substring(0, path.lastIndexOf('/')) : "/");

        if (token.isEmpty()) {
            if (!hadLocal) toast("先去设置里填令牌");
            return;
        }

        // 有本地内容就不弹横幅、不盖住内容：同步状态只放在底部状态行
        if (hadLocal) {
            setSyncNote("同步中…");
        } else {
            setBusy(true, "同步中…");
        }

        GitHubApi.readFile(Store.repo(this), Store.branch(this), path, token,
                new GitHubApi.Cb<GitHubApi.Doc>() {
                    @Override
                    public void ok(GitHubApi.Doc doc) {
                        setSyncNote("");
                        setBusy(false, null);
                        original = doc.text;
                        sha = doc.sha;
                        if (syncLabel != null) syncLabel.setText("已同步");
                        Store.cacheFile(EditorActivity.this, path, doc.text);
                        if (userEdited) {
                            // 用户已经在改，网络内容只进缓存，绝不把正在写的字冲掉
                            Banner.show(EditorActivity.this, dark,
                                    hasDraft ? "这个文件有未同步的本地修改" : "已保留你的修改", false);
                        } else if (!hasDraft) {
                            setEditorText(doc.text);
                            userEdited = false;
                        } else {
                            Banner.show(EditorActivity.this, dark, "这个文件有未同步的本地修改", false);
                        }
                        updateStatus();
                    }

                    @Override
                    public void err(String message) {
                        setSyncNote("");
                        setBusy(false, null);
                        if (hadLocal) {
                            Banner.show(EditorActivity.this, dark, "离线：显示的是本地缓存", false);
                        } else {
                            toast(message);
                        }
                        updateStatus();
                    }
                });
    }

    // ── 保存 ──────────────────────────────────────────────
    private void saveDialog() {
        String target = (path != null) ? path : "ideas/（按第一行标题命名）";
        Sheet.showOptions(this, dark, "保存到 GitHub", target,
                new String[]{"版本迭代（旧版归档到 .versions/）", "覆盖当前版本"},
                new Sheet.OnPick() {
                    @Override
                    public void onPick(int index) {
                        doSave(index == 0);
                    }
                });
    }

    @Override
    public void onBackPressed() {
        if (closing) return;
        if (busy) {
            // 正在提交：等它回来再决定，别这时候把页面关了
            toast("正在保存，稍等一下");
            return;
        }
        String now = editor.getText().toString();
        // 本地优先之后，打开时 original 可能还没从网络回来：这时只认「用户真的改过」
        boolean changed = original != null
                ? !now.trim().equals(original.trim())
                : userEdited;
        if (changed && !busy && !offline && !Store.token(this).isEmpty()) {
            // 直接返回也存一份，不弹确认；存完自己收起
            exitAfterSave = true;
            doSave(false);
            return;
        }
        if (changed) {
            // 离线 / 没令牌 / 正在忙：至少把内容留在本地草稿，再退出
            saveLocalDraft(now);
            toast("没联网，先存在本地了");
        }
        closeWithCollapse();
    }

    /** 把正文落到本地草稿；没写标题的新笔记也给一个之后能推上去的临时路径 */
    private String saveLocalDraft(String nowText) {
        String target = (path != null) ? path : buildNewPath(ensureMeta(nowText));
        if (target == null || target.trim().isEmpty()) {
            target = Store.humanRoot(this) + "/未命名-"
                    + new java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US)
                    .format(new java.util.Date()) + ".md";
        }
        if (nowText != null && !nowText.trim().isEmpty()) {
            Store.saveDraft(this, target, ensureMeta(nowText),
                    original != null ? original : Store.cachedFile(this, target));
            if (syncLabel != null) syncLabel.setText("本地草稿");
        }
        return target;
    }

    /** 返回键触发的保存走不下去时：存本地草稿并退出，别把用户关在编辑器里 */
    private boolean bailOutToDraft(String message) {
        if (!exitAfterSave) return false;
        exitAfterSave = false;
        saveLocalDraft(editor.getText().toString());
        toast(message);
        closeWithCollapse();
        return true;
    }

    private void doSave(boolean iterate) {
        if (busy) return;
        final String token = Store.token(this);
        final String repo = Store.repo(this);
        final String branch = Store.branch(this);
        if (token.isEmpty()) {
            if (bailOutToDraft("没填令牌，先存本地了")) return;
            toast("先去设置里填令牌");
            return;
        }

        final String body = ensureMeta(editor.getText().toString());
        if (body.trim().isEmpty()) {
            if (exitAfterSave) {
                // 空内容没什么可存的，直接收起
                exitAfterSave = false;
                closeWithCollapse();
                return;
            }
            toast("内容是空的");
            return;
        }

        final String target = (path != null) ? path : buildNewPath(body);
        if (target == null) {
            if (bailOutToDraft("没写标题，先存成本地草稿了")) return;
            toast("给这篇想法起个标题（第一行用 # 标题）");
            return;
        }

        // 离线：直接落本地草稿，联网后打开会自动提示
        if (offline) {
            Store.saveDraft(this, target, body, original != null ? original : Store.cachedFile(this, target));
            Banner.show(this, dark, "离线：已存到本地，联网后再保存", false);
            if (exitAfterSave) {
                exitAfterSave = false;
                closeWithCollapse();
            }
            return;
        }

        if (!iterate || sha == null || original == null) {
            commit(target, body, sha, iterate ? "docs: 新建 " + baseName(target) : "docs: 更新 " + baseName(target));
            return;
        }

        // 迭代：先处理归档，再写新内容
        setBusy(true, "归档旧版本…");
        int slash = target.lastIndexOf('/');
        String dir = slash < 0 ? "" : target.substring(0, slash);
        String base = baseName(target);
        final String archiveDir = ".versions/" + (dir.isEmpty() ? "" : dir + "/") + base;

        GitHubApi.listDir(repo, branch, archiveDir, token, new GitHubApi.Cb<List<String>>() {
            @Override
            public void ok(List<String> names) {
                int max = 0;
                for (String n : names) {
                    Matcher m = Pattern.compile("^V\\d+\\.(\\d+)\\.md$").matcher(n);
                    if (m.matches()) max = Math.max(max, Integer.parseInt(m.group(1)));
                }
                final String archivePath = archiveDir + "/V0." + (max + 1) + ".md";
                GitHubApi.writeFile(repo, branch, archivePath, original, null,
                        "chore: 归档 " + base + " V0." + (max + 1), token,
                        new GitHubApi.Cb<GitHubApi.PutResult>() {
                            @Override
                            public void ok(GitHubApi.PutResult r) {
                                commit(target, body, sha, "docs: 迭代 " + base + " → 归档 " + archivePath);
                            }

                            @Override
                            public void err(String message) {
                                setBusy(false, null);
                                if (bailOutToDraft("归档失败，先存成本地草稿了")) return;
                                toast("归档失败：" + message);
                            }
                        });
            }

            @Override
            public void err(String message) {
                setBusy(false, null);
                if (bailOutToDraft("读不到归档目录，先存成本地草稿了")) return;
                toast("读取归档目录失败：" + message);
            }
        });
    }

    private void commit(final String target, final String body, String shaForUpdate, String message) {
        setBusy(true, "提交中…");
        final boolean isNew = (path == null);
        GitHubApi.writeFile(Store.repo(this), Store.branch(this), target, body, shaForUpdate, message,
                Store.token(this), new GitHubApi.Cb<GitHubApi.PutResult>() {
                    @Override
                    public void ok(GitHubApi.PutResult r) {
                        setBusy(false, null);
                        sha = r.sha;
                        original = body;
                        path = target;
                        Store.cacheFile(EditorActivity.this, target, body);
                        docName.setText(baseName(target));
                        pathLabel.setText(target.contains("/") ? target.substring(0, target.lastIndexOf('/')) : "/");
                        setResult(RESULT_OK);
                        if (syncLabel != null) syncLabel.setText("已同步");

                        // 提交这段时间里用户还在打字：新内容既不能丢，也不能假装已经存进去了
                        String nowText = ensureMeta(editor.getText().toString());
                        if (!nowText.trim().equals(body.trim())) {
                            Store.saveDraft(EditorActivity.this, target, nowText, body);
                            exitAfterSave = false;
                            if (syncLabel != null) syncLabel.setText("本地草稿");
                            toast("保存期间有新修改，已暂存本地，请再保存一次");
                            return;
                        }
                        Store.clearDraft(EditorActivity.this, target);
                        if (exitAfterSave) {
                            // 返回键触发的保存：存完直接收起，不用再按一次返回
                            exitAfterSave = false;
                            closeWithCollapse();
                        } else {
                            toast(isNew ? "已创建 " + baseName(target) : "已保存 " + baseName(target));
                        }
                    }

                    @Override
                    public void err(String message) {
                        setBusy(false, null);
                        if (bailOutToDraft(message + "，已存成本地草稿")) return;
                        // 提交失败也把内容留在本地，避免白写
                        Store.saveDraft(EditorActivity.this, target, body,
                                original != null ? original : Store.cachedFile(EditorActivity.this, target));
                        Banner.show(EditorActivity.this, dark, message + "（已暂存本地）", false);
                    }
                });
    }

    private String buildNewPath(String body) {
        String title = null;
        for (String line : body.split("\n")) {
            String t = line.trim();
            if (t.startsWith("# ")) {
                title = t.substring(2).trim();
                break;
            }
            if (!t.isEmpty() && !t.equals("#")) break;
        }
        if (title == null || title.isEmpty()) return null;
        // 支持「设计/某个想法」这种写法，直接落到子目录
        String[] segs = title.split("/");
        StringBuilder sb = new StringBuilder();
        for (String seg : segs) {
            String s = seg.replaceAll("[\\\\:*?\"<>|]", "-").trim();
            if (s.isEmpty()) continue;
            if (sb.length() > 0) sb.append('/');
            sb.append(s);
        }
        String safe = sb.toString();
        if (safe.isEmpty()) safe = "未命名";
        String root = Store.humanRoot(this);
        return root + "/" + safe + ".md";
    }

    private String baseName(String p) {
        return p.substring(p.lastIndexOf('/') + 1);
    }

    private void setBusy(boolean b, String label) {
        busy = b;
        if (b) {
            if (label != null) Banner.show(this, dark, label, true);
        } else if (label != null) {
            Banner.show(this, dark, label, false);
        } else {
            // 关键：成功后要主动收掉进度横幅，否则它一直挂着
            Banner.hide(this);
        }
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

    private void toast(String s) {
        Banner.show(this, dark, s, false);
    }
}

