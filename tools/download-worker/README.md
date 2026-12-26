# 更新和下载网关

域名 `bili.shuyunrainbow.cn`，**还没有部署**，仓库也还没建。

- `/api/update?page=1`：GitHub 发布列表，缓存 5 分钟；上游失败时用最多 24 小时前的成功结果。
- `/latest`、`/bilione-0.2.0`：最新版或指定版本，跳到加速下载；`?raw=1` 用 GitHub 原链。
- `/https://github.com/…`：只放行自己仓库的发布附件。

启用步骤：填 `wrangler.toml` 的 `REPOSITORY` 和应用里 `Releases.kt` 的 `UpdateRepository`；只读 `GITHUB_TOKEN` 用 Wrangler Secret 配置，不写进源码；然后部署。

测试：`node --test tools/download-worker/worker.test.js`
