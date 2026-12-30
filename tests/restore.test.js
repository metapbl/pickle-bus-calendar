// 실행: node --test tests/restore.test.js
// 복원 뒤 새로고침해도 사용자가 바꾼 설정이 남는지 본다.
const test = require("node:test");
const assert = require("node:assert");
const { open } = require("./harness.js");

const aniv = (id, name) => ({ id, seq: 1, name, cal: "solar", leap: false, month: 1, day: 2, years: [], frozen: {} });
const prefs = { name: "백업", hireDate: "2020-03-01", alarmAm: "", alarmOther: "", dayAlarms: {}, anniversaries: [aniv("a1", "백업기념일")] };
const has = { name: true, hireDate: true, alarmAm: false, alarmOther: false, dayAlarms: false, anniversaries: true };
const payload = { workStart: "2026-12-30", workEnd: "2026-12-30", workDays: 1, workCodes: ["오전"], workSeq: "A", memos: {}, memoCount: 0 };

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

test("서버 모드: 응답에 빈 연차 기준 항목이 생기거나 없어져도 옛 백업을 다시 적용하지 않는다", async () => {
  const plain = { ok: true, ...payload, prefs, has };
  const { name, ...rest } = has;
  const sorted = { ...plain, has: { ...rest, name } };                       // Flask 는 항목을 이름순으로 정렬해 보낸다
  const withKey = { ...plain, has: { ...rest, leaveBasis: false, name } };
  for (const [before, after] of [[sorted, withKey], [withKey, sorted]]) {
    const store = new Map();
    await open(store, before);
    userEdits(store);
    assert.deepStrictEqual(names(await open(store, after)), ["백업기념일", "새기념일"]);
    assert.strictEqual(store.get("userName"), "새이름");
  }
});

test("같은 백업을 직접 다시 복원하면 백업 내용으로 돌아간다", async () => {
  const store = new Map();
  const page = await open(store);
  page.doRestore({ payload, prefs, has });
  userEdits(store);
  page.doRestore({ payload, prefs, has });
  assert.deepStrictEqual(names(page), ["백업기념일"]);
});
