function coreVersion(tag) {
  return String(tag ?? "").match(/^v?(\d+)\.(\d+)\.(\d+)(?:-.+)?$/)?.slice(1, 4).map(Number) ?? null;
}

function releaseApk(release, core, repository) {
  const label = core.join(".");
  const root = `https://github.com/${repository}/releases/download/`;
  return (release.assets ?? []).find(asset => {
    const name = String(asset?.name ?? "").replace(/^(?:BiliOne-)?v?/, "");
    return asset?.state === "uploaded" && asset.size > 0 && String(asset.browser_download_url ?? "").startsWith(root) &&
      !name.includes("debug") && (name === `${label}.apk` || (name.startsWith(`${label}-`) && name.endsWith(".apk")));
  });
}

function isNewer(core, other) {
  for (let index = 0; index < core.length; index++) {
    if (core[index] !== other[index]) return core[index] > other[index];
  }
  return false;
}

/** 短链按发布列表查实际附件，发版时不用改网关；挑选规则和应用里一致。 */
export function releaseApkUrl(releases, repository, version = null) {
  let best = null;
  for (const release of releases) {
    if (release?.draft !== false) continue;
    const core = coreVersion(release.tag_name);
    if (!core || (version && core.join(".") !== version)) continue;
    const asset = releaseApk(release, core, repository);
    if (asset && (!best || isNewer(core, best.core))) best = { core, url: asset.browser_download_url };
  }
  return best?.url ?? null;
}
