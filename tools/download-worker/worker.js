import { updateResponse } from "./update-api.js";
import { releaseApkUrl } from "./release-links.js";

const text = (body, status) => new Response(body, { status, headers: { "Content-Type": "text/plain; charset=utf-8" } });

export async function handle(request, env, { cache, fetcher = fetch, now = Date.now } = {}) {
  if (request.method !== "GET" && request.method !== "HEAD") {
    return new Response("Method not allowed", { status: 405, headers: { Allow: "GET, HEAD" } });
  }
  const url = new URL(request.url);
  const repository = String(env.REPOSITORY ?? "");
  if (url.pathname === "/" || url.pathname === "/health") return Response.json({ status: "online", service: "BiliOne", configured: repository !== "" });
  if (!/^[\w.-]+\/[\w.-]+$/.test(repository)) return text("Repository is not configured", 503);
  const releases = page => updateResponse(new Request(`${url.origin}/api/update${page}`, { method: request.method }), repository, cache, fetcher, now, env.GITHUB_TOKEN);
  if (url.pathname === "/api/update") return releases(url.search);

  // 短链：最新版，或指定三段版本号。
  const short = url.pathname.match(/^\/(?:latest|download|bilione(?:-(\d+\.\d+\.\d+))?)$/i);
  let target = null;
  if (short) {
    const list = await updateResponse(new Request(`${url.origin}/api/update?page=1`), repository, cache, fetcher, now, env.GITHUB_TOKEN);
    if (!list.ok) return text("Release list temporarily unavailable", 503);
    target = releaseApkUrl(await list.json(), repository, short[1] ?? null);
    if (!target) return text("Release not found", 404);
  } else if (url.pathname.startsWith("/https://github.com/")) {
    target = url.pathname.slice(1);
  }
  // 只放行自己仓库的发布附件，不当任意代理用。
  if (!target?.startsWith(`https://github.com/${repository}/releases/download/`) || new URL(target).href !== target) return text("Forbidden", 403);
  const location = url.searchParams.get("raw") === "1" ? target : `https://gh-proxy.com/${target}`;
  return new Response(null, { status: 302, headers: { Location: location, "Cache-Control": "public, max-age=300" } });
}

export default {
  fetch: (request, env) => handle(request, env, { cache: caches.default }),
};
