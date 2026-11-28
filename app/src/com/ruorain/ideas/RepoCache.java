package com.ruorain.ideas;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 仓库内容的本地快照。
 *
 * 原则：本地已经有的东西，任何「正在读取仓库」都不能把它挡住或者冲掉——
 * 先拿缓存上屏，网络回来再静默替换；正文只在本地完全没有时才等网络。
 */
final class RepoCache {

    private static final String K_LIST_REPO = "listCacheRepo";

    private RepoCache() {}

    /** 列表缓存；没有就返回 null */
    static List<GitHubApi.Entry> cachedList(Context c) {
        // 换了仓库或分支就别拿旧的列表充数
        String tagged = Store.prefs(c).getString(K_LIST_REPO, null);
        if (tagged != null && !tagged.equals(tag(c))) return null;
        String json = Store.loadCache(c);
        if (json == null || json.isEmpty()) return null;
        try {
            List<GitHubApi.Entry> out = new ArrayList<GitHubApi.Entry>();
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                out.add(new GitHubApi.Entry(o.optString("p", ""), o.optLong("s", 0)));
            }
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    /** 存列表缓存；空结果不覆盖，一次异常响应不该把本地列表清空 */
    static void saveList(Context c, List<GitHubApi.Entry> files) {
        if (files == null || files.isEmpty()) return;
        JSONArray arr = new JSONArray();
        for (int i = 0; i < files.size(); i++) {
            GitHubApi.Entry e = files.get(i);
            try {
                JSONObject o = new JSONObject();
                o.put("p", e.path);
                o.put("s", e.size);
                arr.put(o);
            } catch (Exception ignored) {
                // 单条失败不影响整体
            }
        }
        Store.saveCache(c, arr.toString());
        Store.set(c, K_LIST_REPO, tag(c));
    }

    private static String tag(Context c) {
        // 带上平台：切到 Gitee 后不能拿 GitHub 仓库的旧列表充数
        return Store.platformLabel(c) + "|" + Store.repo(c) + "|" + Store.branch(c);
    }

    /** 正文缓存；没有就返回空串 */
    static String cachedBody(Context c, String path) {
        return Store.cachedFile(c, path);
    }

    /** 后台把某篇正文刷进缓存，不打扰界面 */
    static void warmBody(Context c, final String path) {
        final Context app = c.getApplicationContext();
        String token = Store.token(app);
        if (token.isEmpty()) return;
        GitHubApi.readFile(Store.repo(app), Store.branch(app), path, token,
                new GitHubApi.Cb<GitHubApi.Doc>() {
                    @Override
                    public void ok(GitHubApi.Doc doc) {
                        Store.cacheFile(app, path, doc.text);
                    }

                    @Override
                    public void err(String message) {
                        // 后台静默失败，下次打开再试
                    }
                });
    }
}
