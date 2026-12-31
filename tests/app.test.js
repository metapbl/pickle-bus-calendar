// 미니앱의 저장, 검색, 연차, 복원 동작을 화면을 누르는 것처럼 확인한다. 자료는 모두 가상이다.
const test = require("node:test");
const assert = require("node:assert");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");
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

const aniv = (more) => ({ id: "a", seq: 1, name: "가상", cal: "solar", leap: false, month: 3, day: 4, years: [], frozen: {}, ...more });

/** 백업 JSON 을 압축하지 않은 .zip 으로 만들어 복원한다. */
async function importBackup(page, doc) {
  const name = Buffer.from("shiftmanpro_backup.json"), body = Buffer.from(JSON.stringify(doc));
  const local = Buffer.alloc(30), dir = Buffer.alloc(46), end = Buffer.alloc(22);
  local.writeUInt32LE(0x04034b50, 0);
  local.writeUInt16LE(name.length, 26);
  dir.writeUInt32LE(0x02014b50, 0);
  dir.writeUInt32LE(body.length, 20);
  dir.writeUInt16LE(name.length, 28);
  end.writeUInt32LE(0x06054b50, 0);
  end.writeUInt16LE(1, 10);
  end.writeUInt32LE(30 + name.length + body.length, 16);
  page.importZip(new File([local, name, body, dir, name, end], "a.zip"));
  await new Promise((r) => setTimeout(r, 100));
}
const record = (year, month, day, work, memo = "") => ({ year, month, day, work, memos: [memo] });

test("2월 29일 기념일은 평년에 이름만 고쳐도 29일로 남는다", async () => {
  const page = await open(new Map([["anniv_a", JSON.stringify(aniv({ month: 2, day: 29 }))]]), null, opts);
  page.anivOpenModal("edit", page.anivList()[0], { where: "settings" });
  page.el("anvName").value = "바꾼 이름";
  page.anivSubmit();
  const [it] = page.anivList();
  assert.deepStrictEqual([it.name, it.day, page.anivSolar(it, 2027), page.anivSolar(it, 2028)], ["바꾼 이름", 29, "2027-02-28", "2028-02-29"]);
});

test("날짜 상세에서 올해 기념일을 고치면 다른 해는 그대로다", async () => {
  const page = await open(new Map([["anniv_a", JSON.stringify(aniv({ years: [2025, 2026, 2027] }))]]), null, opts);
  page.anivOpenModal("edit", page.anivList()[0], { where: "sheet", year: 2026, solar: "2026-03-04" });
  page.el("anvName").value = "올해만";
  page.anivSubmit();
  const [it] = page.anivList();
  assert.deepStrictEqual([2025, 2026, 2027].map((y) => page.anivAt(it, y).name), ["가상", "올해만", "가상"]);
});

test("앱을 켜 둔 채 날이 바뀌면 오늘도 바뀐다", async () => {
  const page = await open(new Map(), null, { today: "2026-12-31" });
  page.moveTo("2027-01-01");
  page.fireDoc("visibilitychange");
  assert.strictEqual(page.focus(), "2027-01-01");
  assert.strictEqual(page.relText("2027-01-01"), "오늘");
  assert.match(page.el("fcard").innerHTML, /01\.02/);          // 오른쪽의 내일 날짜
  page.setFocus("2026-11-15");
  page.fire("btnToday", "click");
  assert.deepStrictEqual([page.focus(), page.view().y, page.view().m], ["2027-01-01", 2027, 1]);
  page.el("hireInput").value = "2027-01-01";
  page.fire("hireInput", "change");
  assert.strictEqual(page.hireISO(), "2027-01-01");
});

test("날이 바뀌어도 보고 있던 다른 날짜는 옮기지 않는다", async () => {
  const page = await open(new Map(), null, opts);
  page.setFocus("2026-11-15");
  page.moveTo("2026-12-31");
  page.fireDoc("visibilitychange");
  assert.strictEqual(page.focus(), "2026-11-15");
});

test("복원 때 저장하지 못한 설정을 알리고 옛 값을 그대로 쓴다", async () => {
  const store = new Map([["hireDate", "2020-07-01"]]);
  const page = await open(store, null, { ...opts, full: (k) => ["hireDate", "leaveBasis", "userName"].includes(k) });
  await importBackup(page, { dayRecords: [record(2026, 12, 30, "오전")],
    preferences: { MINICAL_NAME: "가상", MINICAL_HIREDATE: "2015-05-05", MINICAL_LEAVE_BASIS: "jan1", MINICAL_ALARM_AM: "05:10" } });
  assert.match(page.el("restoreSub").textContent, /저장 공간.*이름·입사일·연차 기준/);
  assert.doesNotMatch(page.el("restoreSub").textContent, /모닝콜/);
  assert.deepStrictEqual([page.hireISO(), page.minical().leaveBasis, page.alarmDefault("morning")], ["2020-07-01", "hire", "05:10"]);
});

test("브라우저 복원도 없는 날짜와 범위 밖의 날짜, 글자가 아닌 값을 건너뛴다", async () => {
  const page = await open(new Map(), null, opts);
  await importBackup(page, { dayRecords: [record(26, 12, 31, "오후"), record(20260, 1, 1, "오후"), record(2026, 2, 30, "오후"), null,
    record(2026, 12, 29, ["오전"], 5), record(2026, 12, 30, "오전", "점심")] });
  assert.match(page.el("restoreTitle").textContent, /근무 2일 · 메모 1건/);
  assert.deepStrictEqual([page.day("2026-12-29").work, page.day(TODAY).work, page.day(TODAY).memo], ["", "오전", "점심"]);
});

test("근무 이름이 62가지를 넘어도 다음 날짜가 밀리지 않는다", async () => {
  const page = await open(new Map(), null, opts);
  const dayRecords = Array.from({ length: 64 }, (_, i) => new Date(2026, 0, 1 + i))
    .map((d, i) => record(2026, d.getMonth() + 1, d.getDate(), "근무" + i));
  await importBackup(page, { dayRecords: [...dayRecords, record(2026, 4, 1, "근무0")] });
  assert.deepStrictEqual(["2026-03-03", "2026-03-04", "2026-04-01"].map((d) => page.day(d).work), ["근무61", "", "근무0"]);
});

test("& 가 든 메모를 검색해도 글자가 깨지지 않는다", async () => {
  const page = await open(new Map(), null, opts);
  edit(page, { memo: "A&B <a>" });
  assert.match(search(page, "a"), /<mark>A<\/mark>&amp;B &lt;<mark>a<\/mark>&gt;/);
  assert.match(search(page, "&b"), /A<mark>&amp;B<\/mark>/);
});

test("'연차'라고 적은 날도 위젯처럼 쓴 연차로 센다", async () => {
  const page = await open(new Map([["hireDate", "2020-07-01"], ["override_2026-12-01", JSON.stringify({ work: "연차" })]]), null, opts);
  assert.strictEqual(page.leaveInfo(2026).used.length, 1);
});

test("메모만 있는 날도 .zip 백업에 들어간다", async () => {
  const page = await open(new Map(), null, opts);
  page.doRestore({ payload: { ...payload, memos: { "2026-12-20": "메모만" } } });
  const zip = await page.staticZipBlob({});
  const other = await open(new Map(), null, opts);
  other.importZip(new File([zip.blob], "a.zip"));
  await new Promise((r) => setTimeout(r, 100));
  assert.strictEqual(other.day("2026-12-20").memo, "메모만");
});

test("Esc 는 날짜 상세보다 위에 뜬 기념일 창을 먼저 닫는다", async () => {
  const page = await open(new Map(), null, opts);
  page.fire("fcard", "click", { "data-openfocus": "1" });
  page.anivOpenModal("add", null, { where: "sheet", year: 2026, solar: TODAY });
  const anivOpen = () => page.el("anvModal").classList.contains("on");
  page.fireDoc("keydown", { key: "Escape" });
  assert.deepStrictEqual([anivOpen(), sheetOpen(page)], [false, true]);
  page.fireDoc("keydown", { key: "Escape" });
  assert.strictEqual(sheetOpen(page), false);
});

test("미니앱과 위젯의 공휴일·절기 표가 같다", () => {
  const read = (p) => fs.readFileSync(path.join(__dirname, "..", p), "utf8");
  const ctx = { window: {} };
  vm.runInNewContext(read("data.js"), ctx);
  const plain = (o) => JSON.parse(JSON.stringify(o));
  const asset = (name) => JSON.parse(read("android-widget/app/src/main/assets/" + name)).days;
  assert.deepStrictEqual(plain(ctx.window.SHIFT_DATA.holidays), asset("holidays.json"));
  assert.deepStrictEqual(plain(ctx.window.SHIFT_DATA.specials), asset("special_days.json"));
});
