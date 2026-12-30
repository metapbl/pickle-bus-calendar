// 미니앱의 저장, 검색, 연차, 복원 동작을 화면을 누르는 것처럼 확인한다. 자료는 모두 가상이다.
const test = require("node:test");
const assert = require("node:assert");
const { open } = require("./harness.js");
const leaveCases = require("./leave-cases.json");

const TODAY = "2026-12-30";
const opts = { today: TODAY };
const payload = { workStart: "2026-12-29", workEnd: "2026-12-31", workDays: 3, workCodes: ["오전", "연차휴가"], workSeq: "BAB",
  memos: { "2026-12-31": "점심 약속" }, memoCount: 1 };

/** 오늘의 날짜 상세를 열어 근무와 메모를 고치고 저장을 누른다. */
function edit(page, { work, memo } = {}) {
  page.fire("fcard", "click", { "data-openfocus": "1" });
  if (work) page.fire("workChips", "click", { "data-w": work });
  if (memo) page.fire("memoList", "input", { "data-min": "0" }, { value: memo });
  page.fire("shSave", "click");
}
function search(page, q) {
  page.fire("q", "input");
  page.el("q").value = q;
  page.fire("q", "input");
  return page.el("results").innerHTML;
}
function setAlarm(page, time) {
  page.el("alarmInput").value = time;
  page.fire("alarmInput", "input");
}
const sheetOpen = (page) => page.el("sheet").classList.contains("on");

test("날짜 상세에서 저장한 근무와 메모가 새로고침 뒤에도 남는다", async () => {
  const store = new Map();
  const page = await open(store, null, opts);
  page.doRestore({ payload });
  edit(page, { work: "오후", memo: "저녁 운동" });
  assert.strictEqual(page.el("toast").textContent, "저장했습니다");
  assert.strictEqual(sheetOpen(page), false);

  const again = await open(store, null, opts);
  assert.strictEqual(again.day(TODAY).work, "오후");
  assert.strictEqual(again.day(TODAY).memo, "저녁 운동");
});

test("원래대로를 누르면 원래 기록으로 돌아간다", async () => {
  const store = new Map();
  const page = await open(store, null, opts);
  page.doRestore({ payload });
  edit(page, { work: "오후" });
  page.fire("fcard", "click", { "data-openfocus": "1" });
  page.fire("shRevert", "click");
  assert.strictEqual(page.day(TODAY).work, "오전");
  assert.strictEqual(store.has("override_" + TODAY), false);
});

test("저장한 메모를 검색한다. 꺾쇠가 든 메모는 글자 그대로 나온다", async () => {
  const page = await open(new Map(), null, opts);
  edit(page, { memo: "</script><b>x" });
  const found = search(page, "script");
  assert.match(found, new RegExp(TODAY));
  assert.doesNotMatch(found, /<b>x/);
  assert.match(search(page, "없는말"), /empty/);
});

test("입사일 기준 연차: 근속 1년 이상의 부여, 사용, 예정, 잔여", async () => {
  const store = new Map([["hireDate", "2020-07-01"]]);
  const page = await open(store, null, opts);
  page.doRestore({ payload });
  const now = page.leaveInfo(page.periodYearFor(TODAY));
  assert.deepStrictEqual(
    [now.range.start, now.range.end, now.total, now.used.length, now.pend.length, now.left, now.step],
    ["2026-07-01", "2027-06-30", 17, 1, 1, 15, 3]);
  assert.deepStrictEqual([2021, 2022, 2023, 2040, 2041, 2050].map((y) => page.totalLeave(y)), [15, 15, 16, 24, 25, 25]);
});

for (const c of leaveCases) {
  test("연차 표: " + c.name, async () => {
    const store = new Map([["hireDate", c.hire], ["leaveBasis", c.basis]]);
    for (const d of c.used) store.set("override_" + d, JSON.stringify({ work: "연차휴가" }));
    const info = (await open(store, null, { today: c.today })).leaveInfo(c.year);
    assert.deepStrictEqual([info.total, info.used.length + info.pend.length, info.left], [c.total, c.usedCount, c.left]);
  });
}

test("1월 1일 기준: 기간은 그해 전체이고 호봉은 입사일로 계산한다", async () => {
  const page = await open(new Map([["hireDate", "2022-07-01"], ["leaveBasis", "jan1"]]), null, opts);
  const steps = [2025, 2026, 2027].map((y) => page.leaveInfo(y).step);   // 지난 해는 끝날, 올해는 오늘, 앞으로는 첫날
  assert.deepStrictEqual(steps, [2, 3, 3]);
  const { range } = page.leaveInfo(page.periodYearFor(TODAY));
  assert.deepStrictEqual([range.start, range.end], ["2026-01-01", "2026-12-31"]);
});

test("2월 29일 입사: 평년의 기간은 3월 1일에 시작한다", async () => {
  const page = await open(new Map([["hireDate", "2024-02-29"]]), null, opts);
  const { range } = page.leaveInfo(2026);
  assert.deepStrictEqual([range.start, range.end], ["2026-03-01", "2027-02-28"]);
});

test("입사일이 없으면 부여 0일이고 기간은 그해 전체다", async () => {
  const page = await open(new Map(), null, opts);
  const info = page.leaveInfo(page.periodYearFor(TODAY));
  assert.deepStrictEqual([info.range.start, info.range.end, info.total], ["2026-01-01", "2026-12-31", 0]);
});

test(".zip이 아닌 파일을 복원하면 이유를 알리고 자료를 그대로 둔다", async () => {
  const page = await open(new Map(), null, opts);
  page.doRestore({ payload });
  page.importZip(new File(["zip 이 아닌 글자를 스물두 바이트 넘게 적는다"], "a.txt"));
  await new Promise((r) => setTimeout(r, 50));
  assert.strictEqual(page.el("restoreTitle").textContent, "복원하지 못했습니다");
  assert.match(page.el("restoreSub").textContent, /\.zip/);
  assert.strictEqual(page.day(TODAY).work, "오전");
});

test("복원한 메모가 복원 직후와 새로고침 뒤에 검색된다", async () => {
  const store = new Map();
  const page = await open(store, null, opts);
  page.doRestore({ payload });
  assert.match(search(page, "약속"), /2026-12-31/);

  store.set("restored_payload", JSON.stringify({ payload }));
  assert.match(search(await open(store, null, opts), "약속"), /2026-12-31/);
  assert.match(search(await open(new Map(), { ok: true, ...payload }, opts), "약속"), /2026-12-31/);
});

for (const [what, key] of [["근무와 메모", "override_"], ["모닝콜", "alarm_override_"]]) {
  test(`${what} 저장에 실패하면 알리고 창과 쓴 내용을 남긴다`, async () => {
    const store = new Map();
    let full = true;
    const page = await open(store, null, { ...opts, full: (k) => full && k.startsWith(key) });
    page.doRestore({ payload });
    page.fire("fcard", "click", { "data-openfocus": "1" });
    page.fire("workChips", "click", { "data-w": "오후" });
    page.fire("memoList", "input", { "data-min": "0" }, { value: "저녁 운동" });
    setAlarm(page, "05:10");
    page.fire("shSave", "click");
    assert.match(page.el("toast").textContent, /저장하지 못했습니다/);
    assert.strictEqual(sheetOpen(page), true);
    assert.deepStrictEqual([page.day(TODAY).work, page.day(TODAY).memo, page.alarmOvGet(TODAY)], ["오전", "", null]);

    full = false;
    page.fire("shSave", "click");
    assert.deepStrictEqual([page.day(TODAY).work, page.day(TODAY).memo, page.alarmOvGet(TODAY)], ["오후", "저녁 운동", "05:10"]);
  });
}

test("복원본을 저장하지 못하면 복원을 멈추고 지금 자료와 대기 중인 변경을 남긴다", async () => {
  const store = new Map();
  const page = await open(store, null, { ...opts, full: (k) => k === "restored_payload" });
  edit(page, { work: "오후" });
  const zip = await page.staticZipBlob({ "2026-12-31": {} });
  page.importZip(new File([zip.blob], "a.zip"));
  await new Promise((r) => setTimeout(r, 100));
  assert.strictEqual(page.el("restoreTitle").textContent, "복원하지 못했습니다");
  assert.match(page.el("restoreSub").textContent, /저장 공간/);
  assert.strictEqual(store.has("override_" + TODAY), true);
});

test("설정에서 고른 연차 기준이 저장되고 .zip 백업과 복원을 거쳐 남는다", async () => {
  const page = await open(new Map([["hireDate", "2024-07-01"]]), null, opts);
  page.doRestore({ payload });
  assert.strictEqual(page.minical().leaveBasis, "hire");
  page.fire("basisSel", "change", {}, {});
  page.el("basisSel").value = "jan1";
  page.fire("basisSel", "change");
  assert.strictEqual(page.leaveInfo(2026).range.start, "2026-01-01");
  const zip = await page.staticZipBlob({});

  const store = new Map();
  const other = await open(store, null, opts);
  other.importZip(new File([zip.blob], "a.zip"));
  await new Promise((r) => setTimeout(r, 100));
  assert.strictEqual(other.minical().leaveBasis, "jan1");
  assert.strictEqual((await open(store, null, opts)).minical().leaveBasis, "jan1");
});

test("연차 기준이 없거나 이상한 백업은 지금 기준을 바꾸지 않는다", async () => {
  for (const leaveBasis of [undefined, "", "abc"]) {
    const page = await open(new Map([["leaveBasis", "jan1"]]), null, opts);
    page.doRestore({ payload, prefs: { leaveBasis }, has: { leaveBasis: true } });
    assert.strictEqual(page.minical().leaveBasis, "jan1");
  }
});

test("기념일 저장에 실패하면 알리고 입력 창과 지금 목록을 남긴다", async () => {
  let full = true;
  const page = await open(new Map(), null, { ...opts, full: (k) => full && k.startsWith("anniv_") });
  page.anivOpenModal("add", null, { where: "settings" });
  page.el("anvName").value = "가상 기념일";
  page.el("anvMonth").value = "3";
  page.el("anvDay").value = "4";
  page.anivSubmit();
  assert.match(page.el("anvMsg").textContent, /저장하지 못했습니다/);
  assert.strictEqual(page.el("anvModal").classList.contains("on"), true);
  assert.strictEqual(page.anivList().length, 0);

  full = false;
  page.anivSubmit();
  assert.strictEqual(page.el("toast").textContent, "기념일을 추가했습니다");
  full = true;
  page.anivOpenModal("edit", page.anivList()[0], { where: "settings" });
  page.el("anvName").value = "바꾼 이름";
  page.anivSubmit();
  assert.match(page.el("anvMsg").textContent, /저장하지 못했습니다/);
  assert.strictEqual(page.anivList()[0].name, "가상 기념일");
});

test("복원 때 저장하지 못한 기념일은 건수를 알린다", async () => {
  const page = await open(new Map(), null, { ...opts, full: (k) => k.startsWith("anniv_") });
  const anniversaries = [{ id: "a", seq: 1, name: "가상", cal: "solar", leap: false, month: 1, day: 2, years: [], frozen: {} }];
  const r = page.doRestore({ payload, prefs: { anniversaries }, has: { anniversaries: true } });
  assert.deepStrictEqual([r.anniversaries, r.failed], [0, 1]);
});

test("복원 때 기념일을 다 저장하지 못하면 원래 목록을 그대로 둔다", async () => {
  const one = (id, name) => ({ id, seq: 1, name, cal: "solar", leap: false, month: 1, day: 2, years: [], frozen: {} });
  const store = new Map([["anniv_old", JSON.stringify(one("old", "원래 기념일"))]]);
  const page = await open(store, null, { ...opts, full: (k) => k === "anniv_b" });
  const anniversaries = [one("a", "새 기념일"), one("b", "못 넣는 기념일")];
  const r = page.doRestore({ payload, prefs: { anniversaries }, has: { anniversaries: true } });
  assert.deepStrictEqual([r.anniversaries, r.failed], [0, 2]);
  assert.deepStrictEqual(Array.from(page.anivList(), (x) => x.name), ["원래 기념일"]);
});

test("입사일, 이름, 모닝콜 기본 시간을 저장하지 못하면 저장했다고 하지 않는다", async () => {
  const store = new Map([["hireDate", "2020-07-01"]]);
  let full = false;
  const page = await open(store, null, { ...opts, full: () => full });
  full = true;
  for (const [id, value] of [["hireInput", "2021-03-02"], ["nameInput", "가상"], ["defMorning", "05:10"]]) {
    page.el("toast").textContent = "";
    page.el(id).value = value;
    page.fire(id, "change");
    assert.match(page.el("toast").textContent, /저장하지 못했습니다/, id);
  }
  assert.strictEqual(page.minical().hireDate, "2020-07-01");
});

test("테마를 고른 적이 없으면 휴대폰 설정을 따르고, 고르면 그 값을 지킨다", async () => {
  const store = new Map();
  assert.strictEqual((await open(store, null, { ...opts, light: true })).theme(), "light");
  assert.strictEqual((await open(store, null, opts)).theme(), "dark");
  const page = await open(store, null, { ...opts, light: true });
  page.fire("themeBtn", "click");
  assert.strictEqual(page.theme(), "dark");
  assert.strictEqual((await open(store, null, { ...opts, light: true })).theme(), "dark");
});
