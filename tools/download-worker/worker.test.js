import test from "node:test";
import assert from "node:assert/strict";
import { handle } from "./worker.js";

const env = { REPOSITORY: "someone/BiliOne" };
const root = "https://github.com/someone/BiliOne/releases/download/";
const asset = (tag, name, extra = {}) => ({ name, state: "uploaded", size: 9, browser_download_url: `${root}${tag}/${encodeURIComponent(name)}`, ...extra });
const release = (tag, name, extra = {}) => ({ draft: false, tag_name: tag, body: "", assets: [asset(tag, name)], ...extra });

function setup(list, status = 200) {
  const kept = new Map();
  const state = { list, status, calls: 0, time: 1_000_000 };
  const cache = { match: async key => kept.get(key.url)?.clone(), put: async (key, value) => void kept.set(key.url, value) };
  const fetcher = async () => { state.calls++; return new Response(JSON.stringify(state.list), { status: state.status }); };
  return { state, get: (path, settings = env, init) => handle(new Request(`https://bili.example${path}`, init), settings, { cache, fetcher, now: () => state.time }) };
}

test("没填仓库时不工作，但能探活", async () => {
  const { get } = setup([]);
  assert.equal((await get("/api/update?page=1", {})).status, 503);
  assert.deepEqual((await (await get("/health", {})).json()).configured, false);
});

test("发布列表缓存五分钟，失败时用旧的", async () => {
  const { state, get } = setup([release("0.1.0", "0.1.0-麦香鱼.apk"), { draft: true, body: "没发布的说明" }]);
  assert.equal((await (await get("/api/update?page=1")).json())[1].body, undefined);
  await get("/api/update?page=1");
  assert.equal(state.calls, 1);
  state.time += 6 * 60 * 1000;
  state.status = 500;
  const old = await get("/api/update?page=1");
  assert.equal(old.status, 200);
  assert.equal(old.headers.get("X-BiliOne-Cache"), "STALE");
  state.time += 25 * 60 * 60 * 1000;
  assert.equal((await get("/api/update?page=1")).status, 503);
});

test("页码不对直接拒绝", async () => {
  const { get } = setup([]);
  for (const query of ["?page=0", "?page=a", "?page=1&x=2"]) assert.equal((await get(`/api/update${query}`)).status, 400);
});

test("短链挑版本最高的正式安装包", async () => {
  const { get } = setup([release("0.2.0", "0.2.0-麦乐鸡块.apk"), release("0.10.0", "BiliOne-0.10.0.apk"), release("0.11.0", "0.11.0-debug.apk")]);
  assert.equal((await get("/latest")).headers.get("Location"), `https://gh-proxy.com/${root}0.10.0/BiliOne-0.10.0.apk`);
  assert.equal((await get("/bilione-0.2.0?raw=1")).headers.get("Location"), `${root}0.2.0/${encodeURIComponent("0.2.0-麦乐鸡块.apk")}`);
  assert.equal((await get("/bilione-9.9.9")).status, 404);
});

test("只放行自己仓库的附件", async () => {
  const { get } = setup([]);
  assert.equal((await get(`/${root}0.2.0/0.2.0.apk`)).status, 302);
  for (const path of ["/https://github.com/other/app/releases/download/1/a.apk", `/${root}../../../../other/app/releases/download/1/a.apk`, "/https://example.com/a.apk", "/a.apk"]) {
    assert.equal((await get(path)).status, 403, path);
  }
  assert.equal((await get("/latest", env, { method: "POST" })).status, 405);
});

test("正式包的版本号可以带 v 前缀", async () => {
  const { get } = setup([release("v0.7.0", "BiliOne-v0.7.0.apk"), release("v0.8.0", "BiliOne-v0.6.0.apk")]);
  assert.equal((await get("/latest?raw=1")).headers.get("Location"), `${root}v0.7.0/BiliOne-v0.7.0.apk`);
});
