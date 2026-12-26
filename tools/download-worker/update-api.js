const FRESH_MS = 5 * 60 * 1000;
const RETAIN_SECONDS = 24 * 60 * 60;

function json(value, status = 200) {
  return Response.json(value, { status, headers: { "Cache-Control": "no-store" } });
}

function reply(response, cacheState, method) {
  const headers = new Headers(response.headers);
  headers.set("Cache-Control", cacheState === "STALE" ? "no-store" : "public, max-age=60");
  headers.set("X-BiliOne-Cache", cacheState);
  headers.set("Access-Control-Allow-Origin", "*");
  return new Response(method === "HEAD" ? null : response.body, { status: 200, headers });
}

/** 版本查询只直连固定仓库 API，绝不经过下载加速服务。 */
export async function updateResponse(request, repository, cache, fetcher = fetch, now = Date.now, token) {
  const url = new URL(request.url);
  const page = url.searchParams.get("page") ?? "1";
  if (!/^[1-9]\d{0,5}$/.test(page) ||
      [...url.searchParams.keys()].some(key => key !== "page")) {
    return json({ error: "Invalid page" }, 400);
  }
  // 保存成功响应一天，五分钟后重新拉取；失败只回退成功缓存，不缓存错误。
  const key = new Request(`${url.origin}/api/update?page=${page}`);
  const cached = await cache.match(key);
  const fetchedAt = Number(cached?.headers.get("X-BiliOne-Fetched-At"));
  if (cached && fetchedAt > 0 && now() - fetchedAt < FRESH_MS) {
    return reply(cached, "HIT", request.method);
  }
  try {
    const headers = {
      "Accept": "application/vnd.github+json",
      "X-GitHub-Api-Version": "2022-11-28",
      "User-Agent": "BiliOne-Update-Gateway",
    };
    if (token) headers.Authorization = `Bearer ${token}`;
    const upstream = await fetcher(`https://api.github.com/repos/${repository}/releases?per_page=100&page=${page}`, {
      headers, redirect: "manual", signal: AbortSignal.timeout(10000),
    });
    if (!upstream.ok) throw new Error(`GitHub API status ${upstream.status}`);
    const releases = await upstream.json();
    if (!Array.isArray(releases) || releases.length > 100) throw new Error("Invalid release list");
    // 令牌可能看见未发布草稿；仅保留占位以维持分页长度，不向公网暴露正文或附件。
    const publicReleases = releases.map(release => release?.draft === true ? { draft: true } : release);
    const response = Response.json(publicReleases, { headers: {
      "Cache-Control": `public, max-age=${RETAIN_SECONDS}`,
      "X-BiliOne-Fetched-At": String(now()),
    } });
    await cache.put(key, response.clone());
    return reply(response, "MISS", request.method);
  } catch (error) {
    console.warn("BiliOne update fetch failed", error.message);
    if (cached && fetchedAt > 0 && now() - fetchedAt < RETAIN_SECONDS * 1000) {
      return reply(cached, "STALE", request.method);
    }
    return json({ error: "Update service temporarily unavailable" }, 503);
  }
}
