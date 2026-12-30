// 실행: node --test tests/restore.test.js
// index.html 의 스크립트를 가짜 DOM 위에서 그대로 돌려, 복원 뒤 새로고침해도 사용자가 바꾼 설정이 남는지 본다.
const test = require("node:test");
const assert = require("node:assert");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

const root = path.join(__dirname, "..");
const html = fs.readFileSync(path.join(root, "index.html"), "utf8");
const app = html.slice(html.lastIndexOf("<script>") + 8, html.lastIndexOf("</script>"));
const dataJs = fs.readFileSync(path.join(root, "data.js"), "utf8");

const aniv = (id, name) => ({ id, seq: 1, name, cal: "solar", leap: false, month: 1, day: 2, years: [], frozen: {} });
const prefs = { name: "백업", hireDate: "2020-03-01", alarmAm: "", alarmOther: "", dayAlarms: {}, anniversaries: [aniv("a1", "백업기념일")] };
const has = { name: true, hireDate: true, alarmAm: false, alarmOther: false, dayAlarms: false, anniversaries: true };
const payload = { workStart: "2026-12-30", workEnd: "2026-12-30", workDays: 1, workCodes: ["오전"], workSeq: "A", memos: {}, memoCount: 0 };

function fakeElement() {
  const props = { style: { setProperty() {}, removeProperty() {} }, dataset: {}, value: "", textContent: "", innerHTML: "" };
  return new Proxy(function () {}, {
    get(_t, k) {
      if (k in props) return props[k];
      if (typeof k === "symbol") return undefined;
      if (/^(offset|client|scroll)(Width|Height|Top|Left)$/.test(k)) return 0;
      if (k === "length") return 0;
      if (/^(querySelectorAll|children|childNodes)$/.test(k)) return k === "querySelectorAll" ? () => [] : [];
      if (k === "getBoundingClientRect") return () => ({ width: 0, height: 0, top: 0, left: 0, right: 0, bottom: 0 });
      if (/^(parentNode|parentElement|nextSibling|firstChild|closest)$/.test(k)) return k === "closest" ? () => null : null;
      if (k === "querySelector") return () => fakeElement();
      if (k === "classList") return { add() {}, remove() {}, toggle() {}, contains: () => false };
      return () => undefined;
    },
    set(_t, k, v) { props[k] = v; return true; },
  });
}

/** 페이지를 한 번 연다. store 는 새로고침 사이에 남는 localStorage, server 는 /api/load 응답(없으면 정적 모드). */
async function open(store, server) {
  const els = {};
  const localStorage = {
    get length() { return store.size; },
    key: (i) => [...store.keys()][i] ?? null,
    getItem: (k) => (store.has(k) ? store.get(k) : null),
    setItem: (k, v) => void store.set(k, String(v)),
    removeItem: (k) => void store.delete(k),
  };
  const document = {
    getElementById: (id) => (els[id] ??= fakeElement()),
    querySelector: () => fakeElement(), querySelectorAll: () => [], createElement: fakeElement,
    addEventListener() {}, documentElement: fakeElement(), body: fakeElement(), head: fakeElement(),
  };
  const ctx = {
    document, localStorage, console, setTimeout: () => 0, clearTimeout() {}, requestAnimationFrame: () => 0,
    addEventListener() {}, innerWidth: 400, innerHeight: 800, navigator: {}, location: { href: "" },
    getComputedStyle: () => ({ getPropertyValue: () => "" }), matchMedia: () => ({ matches: false, addEventListener() {} }),
    fetch: async () => (server ? { ok: true, json: async () => structuredClone(server) } : { ok: false }),
  };
  ctx.window = ctx;
  vm.createContext(ctx);
  vm.runInContext(dataJs, ctx);
  vm.runInContext(app, ctx);
  await new Promise((r) => setImmediate(r));
  return ctx.__SHIFT;
}

const names = (shift) => Array.from(shift.anivList(), (a) => a.name);

function userEdits(store) {
  store.set("anniv_new1", JSON.stringify({ ...aniv("new1", "새기념일"), seq: 2 }));
  store.set("userName", "새이름");
  store.set("hireDate", "2015-05-05");
}

test("정적 모드: 복원 뒤 바꾼 설정이 새로고침해도 남는다", async () => {
  const store = new Map();
  const page = await open(store);
  store.set("restored_payload", JSON.stringify({ payload, prefs }));
  page.doRestore({ payload, prefs, has });
  assert.deepStrictEqual(names(page), ["백업기념일"]);
  userEdits(store);

  const again = await open(store);
  assert.deepStrictEqual(names(again), ["백업기념일", "새기념일"]);
  assert.strictEqual(store.get("userName"), "새이름");
  assert.strictEqual(again.hireISO(), "2015-05-05");
  assert.strictEqual(again.day("2026-12-30").work, "오전");
});

test("서버 모드: 같은 설정은 한 번만, 새 설정은 다시 적용한다", async () => {
  const store = new Map();
  const server = { ok: true, ...payload, prefs, has };
  assert.deepStrictEqual(names(await open(store, server)), ["백업기념일"]);
  userEdits(store);
  assert.deepStrictEqual(names(await open(store, server)), ["백업기념일", "새기념일"]);

  // 서버가 잠깐 응답하지 않아 정적 모드로 열렸다가 돌아와도 그대로다
  store.set("restored_payload", JSON.stringify({ payload, prefs }));
  await open(store);
  assert.deepStrictEqual(names(await open(store, server)), ["백업기념일", "새기념일"]);

  const newer = { ...server, prefs: { ...prefs, anniversaries: [aniv("b1", "서버기념일")] } };
  assert.deepStrictEqual(names(await open(store, newer)), ["서버기념일"]);
});

test("같은 백업을 직접 다시 복원하면 백업 내용으로 돌아간다", async () => {
  const store = new Map();
  const page = await open(store);
  page.doRestore({ payload, prefs, has });
  userEdits(store);
  page.doRestore({ payload, prefs, has });
  assert.deepStrictEqual(names(page), ["백업기념일"]);
});
