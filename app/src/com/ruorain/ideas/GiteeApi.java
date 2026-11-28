package com.ruorain.ideas;

import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Gitee OpenAPI v5 的最小实现。
 *
 * 公开方法的签名、回调类型全部照抄 GitHubApi（直接复用它的 Cb / Doc / Entry /
 * PutResult / RepoInfo），这样 GitHubApi 里只要一行分发就能整体切到 Gitee。
 *
 * 几个和 GitHub 不一样、写代码时必须记住的点：
 *   · 鉴权用 access_token，GET/DELETE 放 query，POST/PUT 放 form 体；
 *   · 路径不存在时 contents 接口返回 200 + 空数组（不是 404），要自己判空；
 *   · 分支名写错时 tree 接口返回 200 + 空 tree（不是 404），所以列表为空不代表仓库为空；
 *   · 删除文件时 sha/message/branch 是 query 参数，不是请求体。
 */
public final class GiteeApi {

    private static final String API = "https://gitee.com/api/v5";
    private static final ExecutorService POOL = Executors.newFixedThreadPool(3);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private GiteeApi() {}

    // ── 公开操作 ──────────────────────────────────────────

    /** 列出仓库里所有 markdown 文件（一次 tree 请求拿全） */
    public static void listMarkdown(final String repo, final String branch, final String token,
                                    final GitHubApi.Cb<List<GitHubApi.Entry>> cb) {
        async(new Task<List<GitHubApi.Entry>>() {
            public List<GitHubApi.Entry> call() throws Exception {
                requireRepo(repo, token);
                String json = request("/repos/" + repo + "/git/trees/" + enc(branch)
                        + "?recursive=1&access_token=" + enc(token), "GET", null);
                if (json == null) {
                    throw new GitHubApi.ApiError(404, "Gitee 404 仓库 " + repo + " 不存在，或令牌没有访问权限");
                }
                List<GitHubApi.Entry> out = new ArrayList<GitHubApi.Entry>();
                JSONArray tree = new JSONObject(json).optJSONArray("tree");
                if (tree == null) return out;
                for (int i = 0; i < tree.length(); i++) {
                    JSONObject t = tree.optJSONObject(i);
                    if (t == null) continue;
                    if (!"blob".equals(t.optString("type"))) continue;
                    String p = t.optString("path", "");
                    if (!p.toLowerCase().endsWith(".md")) continue;
                    if (p.startsWith(".versions/") || p.startsWith(".trash/") || p.startsWith(".history/")) continue;
                    // README 是占位说明，不是想法，不列出来
                    String bn = p.substring(p.lastIndexOf('/') + 1);
                    if (bn.equalsIgnoreCase("readme.md")) continue;
                    out.add(new GitHubApi.Entry(p, t.optLong("size", 0)));
                }
                // 分支名写错时 Gitee 不报 404，而是返回 200 + 空 tree。
                // 查一下仓库默认分支，明显对不上就明确报错：主界面收到后会按仓库默认分支改配置再读一次。
                if (tree.length() == 0) {
                    String def = defaultBranch(repo, token);
                    if (def != null && !def.isEmpty() && !def.equals(branch)) {
                        throw new GitHubApi.ApiError(404, "Gitee 404 分支 " + branch + " 在 "
                                + repo + " 里不存在，仓库默认分支是 " + def);
                    }
                }
                return out;
            }
        }, cb);
    }

    /** 读一个文件 */
    public static void readFile(final String repo, final String branch, final String path, final String token,
                                final GitHubApi.Cb<GitHubApi.Doc> cb) {
        async(new Task<GitHubApi.Doc>() {
            public GitHubApi.Doc call() throws Exception {
                requireRepo(repo, token);
                String json = request("/repos/" + repo + "/contents/" + encPath(path)
                        + "?ref=" + enc(branch) + "&access_token=" + enc(token), "GET", null);
                if (json == null) throw new GitHubApi.ApiError(404, "Gitee 404 仓库里没有 " + path);
                JSONObject o = pickFile(json, path, branch);
                GitHubApi.Doc d = new GitHubApi.Doc();
                d.path = path;
                d.sha = o.optString("sha", "");
                d.size = o.optLong("size", 0);
                // Gitee 的 base64 可能带换行，先全部去掉再解
                String b64 = o.optString("content", "").replaceAll("\\s", "");
                if (b64.isEmpty() && d.size > 0) {
                    // 文件超过接口上限时 Gitee 不返回 content，这时绝不能当成空文件（会写坏）
                    throw new GitHubApi.ApiError(413,
                            "这篇笔记太大（" + d.size + " 字节），Gitee 接口不返回内容，暂时读不了");
                }
                d.text = b64.isEmpty() ? ""
                        : new String(Base64.decode(b64, Base64.DEFAULT), StandardCharsets.UTF_8);
                return d;
            }
        }, cb);
    }

    /** 写一个文件；sha 为空表示新建，带 sha 表示更新 */
    public static void writeFile(final String repo, final String branch, final String path, final String text,
                                 final String sha, final String message, final String token,
                                 final GitHubApi.Cb<GitHubApi.PutResult> cb) {
        async(new Task<GitHubApi.PutResult>() {
            public GitHubApi.PutResult call() throws Exception {
                requireRepo(repo, token);
                boolean update = sha != null && !sha.isEmpty();

                // Gitee 要 application/x-www-form-urlencoded，content 是 base64 后再整串编码
                StringBuilder body = new StringBuilder();
                body.append("access_token=").append(enc(token))
                        .append("&content=").append(enc(Base64.encodeToString(
                                text.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP)))
                        .append("&message=").append(enc(message));
                if (branch != null && !branch.isEmpty()) body.append("&branch=").append(enc(branch));
                if (update) body.append("&sha=").append(enc(sha));

                String json = request("/repos/" + repo + "/contents/" + encPath(path),
                        update ? "PUT" : "POST", body.toString());
                if (json == null) {
                    throw new GitHubApi.ApiError(404,
                            "Gitee 404 写入失败：分支 " + branch + " 或路径 " + path + " 不存在");
                }
                GitHubApi.PutResult r = new GitHubApi.PutResult();
                r.path = path;
                JSONObject content = new JSONObject(json).optJSONObject("content");
                r.sha = content != null ? content.optString("sha", "") : "";
                r.size = text.getBytes(StandardCharsets.UTF_8).length;
                return r;
            }
        }, cb);
    }

    /** 列一个目录下的文件名；目录不存在返回空列表 */
    public static void listDir(final String repo, final String branch, final String dir, final String token,
                               final GitHubApi.Cb<List<String>> cb) {
        async(new Task<List<String>>() {
            public List<String> call() throws Exception {
                requireRepo(repo, token);
                String json = request("/repos/" + repo + "/contents/" + encPath(dir)
                        + "?ref=" + enc(branch) + "&access_token=" + enc(token), "GET", null);
                List<String> names = new ArrayList<String>();
                if (json == null) return names;
                if (json.trim().startsWith("[")) {
                    JSONArray arr = new JSONArray(json);
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o != null) names.add(o.optString("name", ""));
                    }
                }
                return names;
            }
        }, cb);
    }

    /** 删除一个文件（需要它的 sha） */
    public static void deleteFile(final String repo, final String branch, final String path, final String sha,
                                  final String message, final String token, final GitHubApi.Cb<String> cb) {
        async(new Task<String>() {
            public String call() throws Exception {
                requireRepo(repo, token);
                String url = "/repos/" + repo + "/contents/" + encPath(path)
                        + "?access_token=" + enc(token)
                        + "&sha=" + enc(sha)
                        + "&message=" + enc(message);
                if (branch != null && !branch.isEmpty()) url += "&branch=" + enc(branch);
                String json = request(url, "DELETE", null);
                if (json == null) throw new GitHubApi.ApiError(404, "Gitee 404 仓库里没有 " + path);
                return path;
            }
        }, cb);
    }

    /** 仓库元信息：用来判断「空仓库」还是「分支名配错了」 */
    public static void repoInfo(final String repo, final String token, final GitHubApi.Cb<GitHubApi.RepoInfo> cb) {
        async(new Task<GitHubApi.RepoInfo>() {
            public GitHubApi.RepoInfo call() throws Exception {
                requireRepo(repo, token);
                String json = request("/repos/" + repo + "?access_token=" + enc(token), "GET", null);
                if (json == null) {
                    throw new GitHubApi.ApiError(404, "Gitee 404 仓库 " + repo + " 不存在，或令牌没有访问权限"
                            + "（账号要用 Gitee 登录名，不是昵称）");
                }
                JSONObject o = new JSONObject(json);
                GitHubApi.RepoInfo r = new GitHubApi.RepoInfo();
                r.fullName = o.optString("full_name", repo);
                // 空仓库（还没有任何提交）的 default_branch 是 null，先按 master 走，初始化时会建出来
                String db = o.optString("default_branch", "");
                r.defaultBranch = (db == null || db.isEmpty()) ? "master" : db;
                // Gitee 的仓库对象没有 size 字段：用「有没有推送记录」当空仓库判断
                r.size = o.isNull("pushed_at") ? 0 : 1;
                r.isPrivate = o.optBoolean("private", false);
                return r;
            }
        }, cb);
    }

    /** Gitee 不能自动建仓库：让用户先去网页建好 */
    public static void createRepo(final String name, final boolean priv, final String token,
                                  final GitHubApi.Cb<String> cb) {
        fail(cb, "Gitee 暂不支持自动创建仓库，请先在网页上建好");
    }

    /**
     * 空仓库初始化：Gitee 没有「创建仓库时自动带 README」这一步的话，
     * 仓库就是没有分支的空壳。实测往空仓库 POST 第一个文件会自己建分支，所以这里写个 README 兜底。
     */
    public static void initRepo(final String repo, final String branch, final String token,
                                final GitHubApi.Cb<String> cb) {
        async(new Task<String>() {
            public String call() throws Exception {
                requireRepo(repo, token);
                String b = (branch == null || branch.trim().isEmpty()) ? "master" : branch.trim();
                String name = repo.substring(repo.lastIndexOf('/') + 1);
                String readme = "# " + name + "\n\n这里是「墨鲸」的笔记仓库。\n";
                StringBuilder body = new StringBuilder();
                body.append("access_token=").append(enc(token))
                        .append("&content=").append(enc(Base64.encodeToString(
                                readme.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP)))
                        .append("&message=").append(enc("init: 初始化仓库"))
                        .append("&branch=").append(enc(b));
                String json = request("/repos/" + repo + "/contents/README.md", "POST", body.toString());
                if (json == null) {
                    throw new GitHubApi.ApiError(404, "Gitee 404 仓库 " + repo + " 不存在，或令牌没有访问权限");
                }
                return b;
            }
        }, cb);
    }

    /** 列出令牌能访问的仓库（账号/仓库名），给「从我的仓库里选」用 */
    public static void listRepos(final String token, final GitHubApi.Cb<List<String>> cb) {
        async(new Task<List<String>>() {
            public List<String> call() throws Exception {
                if (token == null || token.isEmpty()) {
                    throw new GitHubApi.ApiError(401, "Gitee 401 还没有填写私人令牌");
                }
                String json = request("/user/repos?per_page=100&sort=updated&access_token="
                        + enc(token), "GET", null);
                if (json == null) throw new GitHubApi.ApiError(401, "Gitee 401 令牌无效");
                List<String> out = new ArrayList<String>();
                JSONArray arr = new JSONArray(json);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    String fn = o.optString("full_name", "");
                    if (!fn.isEmpty()) out.add(fn);
                }
                return out;
            }
        }, cb);
    }

    /** 用令牌查它是谁的 */
    public static void whoAmI(final String token, final GitHubApi.Cb<String> cb) {
        async(new Task<String>() {
            public String call() throws Exception {
                if (token == null || token.isEmpty()) {
                    throw new GitHubApi.ApiError(401, "Gitee 401 还没有填写私人令牌");
                }
                String json = request("/user?access_token=" + enc(token), "GET", null);
                if (json == null) throw new GitHubApi.ApiError(401, "Gitee 401 令牌无效");
                return new JSONObject(json).optString("login", "");
            }
        }, cb);
    }

    /** 检查 token 与仓库是否可用 */
    public static void checkConnection(final String repo, final String branch, final String token,
                                       final GitHubApi.Cb<String> cb) {
        async(new Task<String>() {
            public String call() throws Exception {
                requireRepo(repo, token);
                String json = request("/repos/" + repo + "?access_token=" + enc(token), "GET", null);
                if (json == null) {
                    throw new GitHubApi.ApiError(404, "Gitee 404 仓库 " + repo + " 不存在，或令牌没有访问权限");
                }
                JSONObject o = new JSONObject(json);
                return o.optString("full_name", repo) + " · " + o.optString("default_branch", branch);
            }
        }, cb);
    }

    // ── 内部 ──────────────────────────────────────────────

    private interface Task<T> {
        T call() throws Exception;
    }

    private static <T> void async(final Task<T> task, final GitHubApi.Cb<T> cb) {
        POOL.execute(new Runnable() {
            public void run() {
                try {
                    final T v = task.call();
                    MAIN.post(new Runnable() {
                        public void run() {
                            cb.ok(v);
                        }
                    });
                } catch (final Exception e) {
                    MAIN.post(new Runnable() {
                        public void run() {
                            cb.err(friendly(e));
                        }
                    });
                }
            }
        });
    }

    /** 不支持的操作也要回到主线程再回调，保持和正常接口一样的时序 */
    private static <T> void fail(final GitHubApi.Cb<T> cb, final String message) {
        MAIN.post(new Runnable() {
            public void run() {
                cb.err(message);
            }
        });
    }

    /** 仓库默认分支；拿不到就返回 null（不打断主流程） */
    private static String defaultBranch(String repo, String token) {
        try {
            String json = request("/repos/" + repo + "?access_token=" + enc(token), "GET", null);
            if (json == null) return null;
            return new JSONObject(json).optString("default_branch", "");
        } catch (Exception e) {
            return null;
        }
    }

    private static void requireRepo(String repo, String token) throws Exception {
        if (repo == null || repo.trim().isEmpty()) {
            throw new GitHubApi.ApiError(400, "还没有填写 Gitee 仓库（账号/仓库名），去设置里填一下");
        }
        if (token == null || token.isEmpty()) {
            throw new GitHubApi.ApiError(401, "Gitee 401 还没有填写私人令牌");
        }
    }

    /**
     * contents 接口对文件返回对象，对目录返回数组；
     * 路径或分支不存在时返回 200 + 空数组，要当成「没找到」。
     */
    private static JSONObject pickFile(String json, String path, String branch) throws Exception {
        JSONObject o;
        String t = json == null ? "" : json.trim();
        if (t.startsWith("[")) {
            JSONArray arr = new JSONArray(t);
            if (arr.length() == 0) {
                throw new GitHubApi.ApiError(404,
                        "Gitee 404 仓库里没有 " + path + "（分支 " + branch + " 可能不对）");
            }
            o = arr.getJSONObject(0);
        } else {
            o = new JSONObject(t);
        }
        if ("dir".equals(o.optString("type"))) {
            throw new GitHubApi.ApiError(400, path + " 是个目录，不是文件");
        }
        return o;
    }

    private static String friendly(Exception e) {
        if (e instanceof GitHubApi.ApiError) return e.getMessage();
        String m = e.getMessage();
        if (m == null) m = e.getClass().getSimpleName();
        if (m.contains("Unable to resolve host")) return "无法解析 gitee.com，检查网络";
        if (m.contains("timed out") || m.contains("timeout")) return "请求超时，网络不稳";
        if (m.contains("SSL") || m.contains("Cert")) return "TLS 握手失败（可能有代理或证书问题）";
        return m;
    }

    private static String request(String path, String method, String body) throws Exception {
        URL url = new URL(path.startsWith("http") ? path : API + path);
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(15000);
        c.setReadTimeout(25000);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("User-Agent", "ideas-android/1.0");
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=utf-8");
            OutputStream os = c.getOutputStream();
            os.write(body.getBytes(StandardCharsets.UTF_8));
            os.flush();
            os.close();
        }

        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String text = readAll(in);

        if (code == 404) return null;
        if (code >= 400) throw new GitHubApi.ApiError(code, explain(code, text));
        return text;
    }

    private static String explain(int code, String body) {
        String detail = "";
        try {
            if (body != null && body.length() > 0) {
                JSONObject o = new JSONObject(body);
                detail = o.optString("message", "");
                if (detail.isEmpty()) detail = o.optString("error", "");
            }
        } catch (Exception ignored) {
            // 不是 JSON 就算了
        }
        // Gitee 的 message 常带 "401 Unauthorized: " 前缀，去掉省得重复
        if (detail.startsWith(code + " ")) {
            int i = detail.indexOf(':');
            if (i > 0) detail = detail.substring(i + 1).trim();
        }
        String hint;
        if (code == 401) hint = "令牌无效或已过期";
        else if (code == 403) {
            hint = detail.contains("rate limit") || detail.contains("限流")
                    ? "触发了 Gitee 限流，稍后再试"
                    : "权限不足（仓库需要「读取/写入」权限）";
        } else if (code == 400) hint = "请求被拒绝";
        else if (code == 409) hint = "冲突：远端在你读取后又被改过";
        else if (code == 422) hint = "请求被拒绝（分支可能不存在）";
        else hint = "";
        String out = "Gitee " + code + (hint.isEmpty() ? "" : " " + hint);
        if (!detail.isEmpty()) out += "：" + detail;
        return out;
    }

    private static String readAll(InputStream in) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String enc(String s) {
        try {
            return java.net.URLEncoder.encode(s == null ? "" : s, "UTF-8").replace("+", "%20");
        } catch (Exception e) {
            return s;
        }
    }

    private static String encPath(String p) {
        String[] parts = p.split("/");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append('/');
            sb.append(enc(parts[i]));
        }
        return sb.toString();
    }
}
