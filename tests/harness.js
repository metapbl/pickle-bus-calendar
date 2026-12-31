// index.html 의 스크립트를 가짜 DOM 위에서 그대로 돌린다. 테스트 파일이 함께 쓴다.
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

const root = path.join(__dirname, "..");
const html = fs.readFileSync(path.join(root, "index.html"), "utf8");
const app = html.slice(html.lastIndexOf("<script>") + 8, html.lastIndexOf("</script>"));
const dataJs = fs.readFileSync(path.join(root, "data.js"), "utf8");

function fakeElement() {
  const on = {}, classes = new Set();
  const props = { style: { setProperty() {}, removeProperty() {} }, dataset: {}, value: "", textContent: "", innerHTML: "", on };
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
      if (k === "classList") return {
        add: (c) => void classes.add(c), remove: (c) => void classes.delete(c), contains: (c) => classes.has(c),
        toggle: (c, v = !classes.has(c)) => void (v ? classes.add(c) : classes.delete(c)),
      };
      if (k === "addEventListener") return (type, fn) => void (on[type] ??= []).push(fn);
      return () => undefined;
    },
    set(_t, k, v) { props[k] = v; return true; },
  });
}

/** 정한 날의 낮 12시에 멈춘 시계. moveTo(날짜) 로 날을 넘긴다. */
function fixedDate(iso) {
  const noon = (s) => { const [y, m, d] = s.split("-").map(Number); return new Date(y, m - 1, d, 12).getTime(); };
  let now = noon(iso);
  return class extends Date {
    constructor(...a) { super(...(a.length ? a : [now])); }
    static now() { return now; }
    static moveTo(s) { now = noon(s); }
  };
}

/** 페이지를 한 번 연다. store 는 새로고침 사이에 남는 localStorage, server 는 /api/load 응답(없으면 정적 모드).
 * opts.today 는 오늘 날짜, opts.light 가 참이면 휴대폰이 라이트 모드, opts.full(키) 이 참이면 저장 공간이 없는 것처럼 실패한다. */
async function open(store, server, opts = {}) {
  const els = {}, docOn = {};
  const localStorage = {
    get length() { return store.size; },
    key: (i) => [...store.keys()][i] ?? null,
    getItem: (k) => (store.has(k) ? store.get(k) : null),
    setItem: (k, v) => {
      if (opts.full?.(k)) throw new Error("QuotaExceededError");
      store.set(k, String(v));
    },
    removeItem: (k) => void store.delete(k),
  };
  const document = {
    getElementById: (id) => (els[id] ??= fakeElement()),
    querySelector: () => fakeElement(), querySelectorAll: () => [], createElement: fakeElement,
    addEventListener: (type, fn) => void (docOn[type] ??= []).push(fn), documentElement: fakeElement(), body: fakeElement(), head: fakeElement(),
  };
  let theme;
  document.documentElement.setAttribute = (k, v) => { if (k === "data-theme") theme = v; };
  const ctx = {
    document, localStorage, console, setTimeout: () => 0, clearTimeout() {}, setInterval: () => 0, requestAnimationFrame: () => 0,
    addEventListener() {}, innerWidth: 400, innerHeight: 800, navigator: {}, location: { href: "" },
    getComputedStyle: () => ({ getPropertyValue: () => "" }), matchMedia: (q) => ({ matches: q.includes("light") === !!opts.light, addEventListener() {} }),
    fetch: async () => (server ? { ok: true, json: async () => structuredClone(server) } : { ok: false }),
  };
  // 브라우저에서 .zip 을 읽을 때 쓰는 기능
  Object.assign(ctx, { TextDecoder, TextEncoder, DecompressionStream, CompressionStream, Response, Blob, FormData });
  if (opts.today) ctx.Date = fixedDate(opts.today);
  ctx.window = ctx;
  vm.createContext(ctx);
  vm.runInContext(dataJs, ctx);
  vm.runInContext(app, ctx);
  await new Promise((r) => setImmediate(r));
  const el = (id) => document.getElementById(id);
  /** 화면 요소에 이벤트를 보낸다. attrs 는 누른 요소의 data-* 값. */
  const fire = (id, type, attrs = {}, target = {}) => {
    const hit = { ...target, value: target.value, getAttribute: (k) => attrs[k] ?? null, hasAttribute: (k) => k in attrs };
    hit.closest = (sel) => (Object.keys(attrs).some((k) => sel.includes(`[${k}]`)) ? hit : null);
    for (const fn of el(id).on[type] ?? []) fn.call(el(id), { target: hit, key: target.key, preventDefault() {}, stopPropagation() {} });
  };
  /** 문서 전체에 보내는 이벤트(키보드, 화면으로 돌아오기). */
  const fireDoc = (type, ev = {}) => { for (const fn of docOn[type] ?? []) fn(ev); };
  return { ...ctx.__SHIFT, el, fire, fireDoc, moveTo: (iso) => ctx.Date.moveTo(iso), theme: () => theme };
}

module.exports = { open };
