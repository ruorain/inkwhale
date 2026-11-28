package com.ruorain.ideas;

import android.content.Context;

/**
 * 当前用哪个代码托管平台。
 *
 * 进程级静态值，只在 BaseActivity.onCreate 里从 Store 读一次；
 * GitHubApi 靠它决定要不要把请求转给 GiteeApi，调用点完全不用管平台。
 */
public final class Repo {

    public static final int GITHUB = 0;
    public static final int GITEE = 1;

    private static int platform = GITHUB;

    private Repo() {}

    /** 每个界面进来都重新读一下配置：设置里切过平台，别的页面才不会再往旧平台写 */
    public static void init(Context c) {
        platform = Store.isGitee(c) ? GITEE : GITHUB;
    }

    public static boolean isGitee() {
        return platform == GITEE;
    }

    /** 切换平台：落库 + 更新静态值立刻生效 */
    public static void setPlatform(Context c, int p) {
        platform = p == GITEE ? GITEE : GITHUB;
        Store.setGitee(c, platform == GITEE);
    }
}
