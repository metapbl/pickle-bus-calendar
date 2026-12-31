# -*- coding: utf-8 -*-
"""교대 근무표 — Python 실행용 백엔드 (선택).

index.html 하나만 열어도(정적 호스팅·GitHub Pages) 앱이 그대로 동작합니다. 이 파일은 같은 폴더를
서버로 띄워 주는 선택 사항으로, 서버가 있을 때만 아래 세 가지를 대신 처리합니다.

- GET  /api/load        : data.js(빈 껍데기) 또는 마지막으로 복원한 .zip 의 근무·메모를
                          날짜 연속 문자열(초압축)로 돌려준다. 이름·입사일·모닝콜(prefs)도 함께.
- POST /api/import-zip  : 나는교대자다 Pro 백업 .zip → shiftmanpro_backup.json 을 읽어
                          dayRecords(근무·메모)와 preferences.MINICAL_*(이름·입사일·모닝콜)를 뽑고
                          DATA_DIR/restored_payload.json 에 남긴다(닫았다 열어도 유지).
- POST /api/export-zip  : 화면의 근무·메모 + 대기 중 변경(overrides) + 개인 설정을 담은
                          나는교대자다 Pro 백업 형식 .zip 을 메모리에서 만들어 base64 로 돌려준다.

실행:
    pip install -r requirements.txt
    python app.py                # http://127.0.0.1:8000
    PORT=9000 python app.py      # 포트 바꾸기
    HOST=0.0.0.0 python app.py   # 다른 기기에도 열기 (로그인이 없으니 믿을 수 있는 네트워크에서만)
"""
import base64
import datetime
import hashlib
import io
import json
import os
import re
import tempfile
import time
import zipfile

from flask import Flask, Response, jsonify, request, send_file

BASE = os.path.dirname(os.path.abspath(__file__))
DATA_JS = os.path.join(BASE, "data.js")
INDEX_HTML = os.path.join(BASE, "index.html")
MEMBER = "shiftmanpro_backup.json"
RESTORE_FILE = "restored_payload.json"          # 복원본 영구 캐시 (.gitignore 대상)
MINICAL_KEYS = ("MINICAL_NAME", "MINICAL_HIREDATE", "MINICAL_ALARM_AM",
                "MINICAL_ALARM_OTHER", "MINICAL_DAY_ALARMS",
                # 나만의 기념일·생일 [{id,seq,name,cal,leap,month,day,years:[…],frozen:{…}}]
                "MINICAL_ANNIVERSARIES",
                "MINICAL_LEAVE_BASIS")          # 연차 기준: hire(입사일) · jan1(1월 1일)
LEAVE_BASES = ("hire", "jan1")
ANNIV_NAME_MAX = 10
ALARM_DEFAULTS = {"morning": "06:00", "other": "08:00"}
ALPHA = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
DATE_RE = re.compile(r"^(\d{4})-(\d{2})-(\d{2})$")
TIME_RE = re.compile(r"^([01]\d|2[0-3]):[0-5]\d$")

app = Flask(__name__)
app.config["MAX_CONTENT_LENGTH"] = 4 * 1024 * 1024     # 백업 .zip 은 보통 40 KB 안팎
MAX_JSON_BYTES = 32 * 1024 * 1024                       # 압축을 푼 크기 — 작은 .zip 이 메모리를 채우지 못하게


# ---------------------------------------------------------------- 경로
def data_dir():
    """복원본·캐시를 두는 폴더 (환경변수 DATA_DIR 로 바꿀 수 있다)."""
    d = os.environ.get("DATA_DIR") or os.path.join(BASE, ".shiftcal_data")
    try:
        os.makedirs(d, exist_ok=True)
    except Exception:
        pass
    return d


def _restore_file():
    return os.path.join(data_dir(), RESTORE_FILE)


def _now_epoch():
    return time.time()


# ---------------------------------------------------------------- data.js
def read_data_js():
    """data.js 의 window.SHIFT_DATA → (dict, 원문). 없거나 깨졌으면 (None, None)."""
    try:
        text = open(DATA_JS, "r", encoding="utf-8").read()
    except Exception:
        return None, None
    head = "window.SHIFT_DATA="
    i = text.find(head)
    if i < 0:
        return None, None
    body = text[i + len(head):].strip()
    if body.endswith(";"):
        body = body[:-1]
    try:
        doc = json.loads(body)
    except Exception:
        return None, None
    if not isinstance(doc, dict):
        return None, None
    return doc, text


def build_payload_from_data_js(doc):
    """data.js 의 work/memos → build_work_payload 와 같은 초압축 payload."""
    work = doc.get("work") or {}
    memos = doc.get("memos") or {}
    recs = []
    for ds in sorted(work):
        m = DATE_RE.match(str(ds))
        if not m:
            continue
        rec = {"year": int(m.group(1)), "month": int(m.group(2)), "day": int(m.group(3)),
               "work": str(work.get(ds) or "")}
        text = memos.get(ds)
        if text:
            rec["memos"] = [str(text)]
        recs.append(rec)
    if not recs:
        return None
    return build_work_payload({"dayRecords": recs})


def _dkey(y, m, d):
    return "%04d-%02d-%02d" % (y, m, d)


def build_work_payload(data):
    """dayRecords → (workStart, workDays, workCodes, workSeq, memos, memoCount).

    날짜를 하루 간격으로 이어 붙이고 근무 이름을 한 글자 코드로 바꾼다(5,226일 ≈ 5.2 KB).
    코드 0(= '.') 은 기록이 없는 날.
    """
    recs = data.get("dayRecords")
    by_day = {}
    for r in recs if isinstance(recs, list) else []:
        try:
            day = datetime.date(int(r["year"]), int(r["month"]), int(r["day"]))
        except Exception:
            continue
        if 2000 <= day.year <= 2100:      # 달력이 다루는 기간. 없는 날짜는 위에서 걸러진다
            by_day[(day.year, day.month, day.day)] = r
    if not by_day:
        return None
    days = sorted(by_day)
    first, last = days[0], days[-1]
    cur = datetime.date(first[0], first[1], first[2])
    end = datetime.date(last[0], last[1], last[2])
    codes, code_of, seq, memos = [], {}, [], {}
    while cur <= end:
        r = by_day.get((cur.year, cur.month, cur.day))
        work = r.get("work") if r else ""
        if not work or not isinstance(work, str):
            seq.append(".")
        else:
            c = code_of.get(work)
            if c is None:
                if len(codes) >= len(ALPHA):
                    seq.append(".")
                else:
                    codes.append(work)
                    c = len(codes)
                    code_of[work] = c
                    seq.append(ALPHA[c - 1])
            else:
                seq.append(ALPHA[c - 1])
        if r:
            slots = r.get("memos")
            slots = [s for s in slots if s and isinstance(s, str)] if isinstance(slots, list) else []
            if slots:
                memos[_dkey(cur.year, cur.month, cur.day)] = "\n".join(slots)
        cur += datetime.timedelta(days=1)
    return {"workStart": "%04d-%02d-%02d" % first,
            "workEnd": "%04d-%02d-%02d" % last,
            "workDays": len(by_day),
            "workCodes": codes,
            "workSeq": "".join(seq),
            "memos": memos,
            "memoCount": len(memos)}


# ---------------------------------------------------------------- 복원본 캐시
def restore_doc_read():
    try:
        with open(_restore_file(), "r", encoding="utf-8") as f:
            doc = json.load(f)
    except Exception:
        return None
    if not isinstance(doc, dict):
        return None
    payload = doc.get("payload")
    if not isinstance(payload, dict) or not payload.get("workSeq") or not payload.get("workCodes"):
        return None
    return doc


def restore_doc_write(doc):
    """겸치는 요청에도 반쯤 쓰인 파일이 보이지 않도록 임시 이름에 쓴 뒤 os.replace 로 갈아 끼운다."""
    p = _restore_file()
    fd, tmp = tempfile.mkstemp(dir=os.path.dirname(p), prefix=".restore-", suffix=".part")
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as f:
            json.dump(doc, f, ensure_ascii=False)
        os.replace(tmp, p)
    finally:
        if os.path.exists(tmp):
            os.unlink(tmp)


def restored_if_newer():
    """복원본이 data.js 보다 최신일 때만 (doc) — data.js 가 더 새로우면 None."""
    doc = restore_doc_read()
    if not doc:
        return None
    try:
        saved = float(doc.get("savedAt") or 0)
    except Exception:
        return None
    try:
        dj = os.path.getmtime(DATA_JS)
    except Exception:
        dj = 0
    if dj and saved < dj:
        return None
    return doc


def current_payload():
    """(payload, 이름, 복원본) — 둘 중 새로운 쪽. data.js 에 근무가 없으면(공휴일만 갱신) 복원본을 쓴다."""
    doc = restored_if_newer()
    if not doc:
        js, _text = read_data_js()
        payload = build_payload_from_data_js(js) if js else None
        if payload:
            return payload, "data.js", None
        doc = restore_doc_read()
    if doc:
        return doc.get("payload"), "복원 .zip(%s)" % str(doc.get("source") or "backup.zip")[:60], doc
    return None, "", None


# ---------------------------------------------------------------- .zip 읽기
def read_backup(raw):
    with zipfile.ZipFile(io.BytesIO(raw)) as z:
        with z.open(MEMBER) as f:
            text = f.read(MAX_JSON_BYTES + 1)
        if len(text) > MAX_JSON_BYTES:
            raise OverflowError
        data = json.loads(text.decode("utf-8"))
        info = z.getinfo(MEMBER)
    return data, info


def _clean_text(v, limit):
    s = re.sub(r"\s+", " ", str(v or "")).strip()
    return s[:limit]


def _anniv_clean(src):
    """나만의 기념일 목록 → preferences.MINICAL_ANNIVERSARIES 에 넣을 값(형식 검증·정리).

    미니앱 localStorage `anniv_<id>` 와 같은 모양을 쓴다. 개수 제한은 없다(v1.3.36 에서 상한 제거).
    """
    if isinstance(src, str):
        try:
            src = json.loads(src)
        except Exception:
            src = None
    if not isinstance(src, list):
        return []
    out = []
    for i, it in enumerate(src):
        if not isinstance(it, dict):
            continue
        name = _clean_text(it.get("name"), ANNIV_NAME_MAX)
        if not name:
            continue
        cal = "lunar" if str(it.get("cal") or "").strip() == "lunar" else "solar"
        try:
            month = int(it.get("month") or 1)
        except Exception:
            month = 1
        try:
            day = int(it.get("day") or 1)
        except Exception:
            day = 1
        if not 1 <= month <= 12:
            month = 1
        if not 1 <= day <= 31:
            day = 1
        years = []
        raw_years = it.get("years")
        if isinstance(raw_years, list):
            for y in raw_years:
                try:
                    yi = int(y)
                except Exception:
                    continue
                if 2000 <= yi <= 2100 and yi not in years:
                    years.append(yi)
        years.sort()
        # 그 해만 남긴 기록(frozen) — 설정에서 고쳐도 지난 해 기록이 바뀌지 않게 앱이 얼려 두는 값
        frozen = {}
        raw_frozen = it.get("frozen")
        if isinstance(raw_frozen, str):
            try:
                raw_frozen = json.loads(raw_frozen)
            except Exception:
                raw_frozen = None
        if isinstance(raw_frozen, dict):
            for k, v in raw_frozen.items():
                try:
                    yi = int(k)
                except Exception:
                    continue
                if not (2000 <= yi <= 2100) or not isinstance(v, dict):
                    continue
                fname = _clean_text(v.get("name"), ANNIV_NAME_MAX)
                if not fname:
                    continue
                fcal = "lunar" if str(v.get("cal") or "").strip() == "lunar" else "solar"
                try:
                    fm = int(v.get("month") or 1)
                except Exception:
                    fm = 1
                try:
                    fd = int(v.get("day") or 1)
                except Exception:
                    fd = 1
                if not 1 <= fm <= 12:
                    fm = 1
                if not 1 <= fd <= 31:
                    fd = 1
                frozen[str(yi)] = {"name": fname, "cal": fcal, "leap": bool(v.get("leap")),
                                   "month": fm, "day": fd}
        try:
            seq = int(it.get("seq"))
        except Exception:
            seq = i + 1
        out.append({
            "id": re.sub(r"[^A-Za-z0-9_-]", "", str(it.get("id") or ""))[:40],
            "seq": seq, "name": name, "cal": cal, "leap": bool(it.get("leap")),
            "month": month, "day": day, "years": years,
            "frozen": {k: frozen[k] for k in sorted(frozen)},
        })
    return out


def _minical_from_prefs(prefs):
    """복원 .zip 의 preferences → {이름·입사일·모닝콜·기념일, 포함 여부}. 없는 키는 None(순정 Pro 백업)."""
    prefs = prefs if isinstance(prefs, dict) else {}
    name = prefs.get("MINICAL_NAME")
    hire = prefs.get("MINICAL_HIREDATE")
    am = prefs.get("MINICAL_ALARM_AM")
    other = prefs.get("MINICAL_ALARM_OTHER")
    raw_days = prefs.get("MINICAL_DAY_ALARMS")
    if isinstance(raw_days, str):
        try:
            raw_days = json.loads(raw_days)
        except Exception:
            raw_days = None
    days = {}
    if isinstance(raw_days, dict):
        for k, v in raw_days.items():
            k2 = str(k or "").strip()
            v2 = str(v or "").strip()[:5]
            if DATE_RE.match(k2) and TIME_RE.match(v2):
                days[k2] = v2
    clean_name = _clean_text(name, 8) if name is not None else ""
    clean_hire = str(hire or "").strip() if hire is not None else ""
    if not DATE_RE.match(clean_hire):
        clean_hire = ""
    clean_am = str(am or "").strip()[:5] if am is not None else ""
    if not TIME_RE.match(clean_am):
        clean_am = ""
    clean_other = str(other or "").strip()[:5] if other is not None else ""
    if not TIME_RE.match(clean_other):
        clean_other = ""
    raw_an = prefs.get("MINICAL_ANNIVERSARIES")
    clean_an = _anniv_clean(raw_an)
    vals = {"name": clean_name, "hireDate": clean_hire, "alarmAm": clean_am,
            "alarmOther": clean_other, "dayAlarms": {k: days[k] for k in sorted(days)},
            "anniversaries": clean_an}
    has = {"name": bool(clean_name), "hireDate": bool(clean_hire), "alarmAm": bool(clean_am),
           "alarmOther": bool(clean_other), "dayAlarms": bool(days),
           # 빈 목록도 '기념일 정보가 있다'로 본다 — 백업 시점의 0건을 그대로 되돌린다
           "anniversaries": raw_an is not None}
    # 기준이 없거나 이상한 백업은 항목 자체를 넣지 않는다 — 미니앱이 지금 기준을 그대로 둔다
    basis = prefs.get("MINICAL_LEAVE_BASIS")
    has["leaveBasis"] = basis in LEAVE_BASES
    if has["leaveBasis"]:
        vals["leaveBasis"] = basis
    return vals, has


def _minical_prefs(src):
    """export 요청의 minical(이름·입사일·기본/일일 모닝콜·기념일) → preferences 에 넣을 값(형식 검증)."""
    name = _clean_text(src.get("name"), 8)
    hire = str(src.get("hireDate") or "").strip()
    if not DATE_RE.match(hire):
        hire = ""
    am = str(src.get("alarmAm") or "").strip()[:5]
    if not TIME_RE.match(am):
        am = ALARM_DEFAULTS["morning"]
    other = str(src.get("alarmOther") or "").strip()[:5]
    if not TIME_RE.match(other):
        other = ALARM_DEFAULTS["other"]
    days = {}
    raw = src.get("dayAlarms")
    if isinstance(raw, dict):
        for k, v in raw.items():
            k2 = str(k or "").strip()
            v2 = str(v or "").strip()[:5]
            if DATE_RE.match(k2) and TIME_RE.match(v2):
                days[k2] = v2
    out = {"MINICAL_NAME": name, "MINICAL_HIREDATE": hire,
           "MINICAL_ALARM_AM": am, "MINICAL_ALARM_OTHER": other,
           "MINICAL_DAY_ALARMS": {k: days[k] for k in sorted(days)},
           "MINICAL_ANNIVERSARIES": _anniv_clean(src.get("anniversaries"))}
    if src.get("leaveBasis") in LEAVE_BASES:
        out["MINICAL_LEAVE_BASIS"] = src["leaveBasis"]
    return out


# ---------------------------------------------------------------- .zip 쓰기
def _blank_record(y, m, d, work="", memo=""):
    """나는교대자다 Pro 백업 1일 레코드 (memos 는 10칸, 지운 칸도 형식 그대로)."""
    slots = [memo] + [""] * 9
    return {"year": y, "month": m, "day": d, "work": work, "workColor": "",
            "sticker": "", "sticker2": "", "memos": slots,
            "memoColors": [""] * 10, "checks": [False] * 10, "photos": [False] * 10,
            "hours": ["", "", "", ""], "mins": ["", "", "", ""], "ot": [0] * 16,
            "workBgColor": "", "subWork": "", "subWorkColor": "", "subWorkBgColor": ""}


def records_from_payload(payload):
    """초압축 payload → 날짜별 레코드 dict {YYYY-MM-DD: record}."""
    codes = payload.get("workCodes") or []
    seq = payload.get("workSeq") or ""
    memos = payload.get("memos") or {}
    start = payload.get("workStart") or ""
    m = DATE_RE.match(start)
    if not m:
        return {}
    cur = datetime.date(int(m.group(1)), int(m.group(2)), int(m.group(3)))
    out = {}
    for ch in seq:
        ds = cur.isoformat()
        work = ""
        if ch != ".":
            ci = ALPHA.find(ch)
            if 0 <= ci < len(codes):
                work = codes[ci]
        memo = memos.get(ds) or ""
        if work or memo:
            out[ds] = _blank_record(cur.year, cur.month, cur.day, work, memo)
        cur += datetime.timedelta(days=1)
    return out


def build_backup_zip(records, minical, exported_at=None):
    """레코드 + 개인 설정 → 나는교대자다 Pro 백업 형식 .zip 바이트."""
    doc = {"version": 1,
           "exportedAt": exported_at or datetime.datetime.utcnow().strftime("%Y-%m-%dT%H:%M:%SZ"),
           "dayRecords": [records[k] for k in sorted(records)],
           "teams": [], "subTeam": None, "alarms": [],
           "preferences": minical, "memos": [], "memoCategories": [], "segments": []}
    out = json.dumps(doc, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as zo:
        zo.writestr(MEMBER, out)
    return buf.getvalue()


# ---------------------------------------------------------------- 라우트
@app.get("/")
def index():
    """index.html 을 내려 주며, 최신 자료를 window.initialData 로 미리 넣는다."""
    try:
        html = open(INDEX_HTML, "r", encoding="utf-8").read()
    except Exception:
        return Response("index.html 을 읽지 못했습니다.", status=500, mimetype="text/plain; charset=utf-8")
    init = load().get_json()
    # 메모에 </script> 가 있어도 스크립트가 끊기지 않게 '<' 를 바꿔 넣는다
    init_js = ("<script>window.initialData=" +
               json.dumps(init, ensure_ascii=False, separators=(",", ":")).replace("<", "\\u003c") + ";</script>")
    html = html.replace('<script src="data.js"></script>', init_js + '\n<script src="data.js"></script>', 1)
    return Response(html, mimetype="text/html; charset=utf-8")


@app.get("/data.js")
def data_js():
    return send_file(DATA_JS, mimetype="application/javascript")


@app.get("/bus.png")
def bus_png():
    return send_file(os.path.join(BASE, "bus.png"), mimetype="image/png")


def alarm_keys():
    """모닝콜 기본값 — 이 껍데기에는 서버 예약·기록이 없다(앱에서 바꾼 값은 브라우저에 남는다)."""
    return {"alarmDefaults": dict(ALARM_DEFAULTS), "alarmOverrides": {}, "alarmHistory": {}}


@app.get("/api/load")
def load():
    payload, name, doc = current_payload()
    if not payload:
        return jsonify(ok=False, error="data.js에 근무 기록이 없습니다. '복원하기(.zip)'로 백업을 올려 주세요.",
                       zipName="", **alarm_keys())
    payload = dict(payload)
    payload.update({"ok": True, "zipName": name, "zipBytes": 0, "zipSha": ""})
    payload.update(alarm_keys())
    if doc:
        payload["prefs"] = doc.get("prefs") or {}
        # 복원할 때 판단한 '포함 여부'를 그대로 쓴다 — 빈 기념일 목록도 되돌리기 위해서
        payload["has"] = doc.get("has") or _prefs_has(payload["prefs"])
    return jsonify(payload)


def _prefs_has(prefs):
    prefs = prefs if isinstance(prefs, dict) else {}
    return {"name": bool(prefs.get("name")), "hireDate": bool(prefs.get("hireDate")),
            "alarmAm": bool(prefs.get("alarmAm")), "alarmOther": bool(prefs.get("alarmOther")),
            "dayAlarms": bool(prefs.get("dayAlarms")),
            "anniversaries": isinstance(prefs.get("anniversaries"), list),
            "leaveBasis": prefs.get("leaveBasis") in LEAVE_BASES}


@app.post("/api/import-zip")
def import_zip():
    """백업 .zip → 근무·메모 + 개인 설정(이름·입사일·모닝콜) 복원."""
    f = request.files.get("file")
    if f is None:
        files = list(request.files.values())
        f = files[0] if files else None
    if f is None:
        return jsonify(ok=False, error=".zip 파일을 받지 못했습니다.")
    raw = f.read()
    if not raw:
        return jsonify(ok=False, error="빈 파일입니다.")
    if not zipfile.is_zipfile(io.BytesIO(raw)):
        return jsonify(ok=False, error="압축(.zip) 파일이 아닙니다.")
    try:
        data, _info = read_backup(raw)
    except KeyError:
        return jsonify(ok=False, error="안에 shiftmanpro_backup.json 이 없는 .zip 입니다. "
                                       "나는교대자다 Pro > 백업 파일을 골라 주십시오.")
    except OverflowError:
        return jsonify(ok=False, error="압축을 푼 백업이 너무 큽니다(최대 32 MB).")
    except Exception:
        return jsonify(ok=False, error="백업 파일을 읽지 못했습니다. 파일이 손상되었는지 확인해 주십시오.")
    if not isinstance(data, dict):
        return jsonify(ok=False, error="백업 형식이 올바르지 않습니다.")
    payload = build_work_payload(data)
    if not payload:
        return jsonify(ok=False, error="백업에 근무 기록(dayRecords)이 없습니다.")

    vals, has = _minical_from_prefs(data.get("preferences"))
    doc = {"savedAt": _now_epoch(), "source": os.path.basename(str(f.filename or "backup.zip")),
           "days": payload["workDays"], "memoCount": payload["memoCount"],
           "prefs": vals, "has": has, "payload": payload}
    try:
        restore_doc_write(doc)
    except Exception:
        return jsonify(ok=False, error="복원 내용을 저장하지 못했습니다.")

    return jsonify(ok=True, source=doc["source"], days=payload["workDays"],
                   workStart=payload["workStart"], workEnd=payload["workEnd"],
                   memoCount=payload["memoCount"], prefs=vals, has=has, payload=payload)


@app.post("/api/export-zip")
def export_zip():
    """화면의 근무·메모 + 대기 중 변경(overrides) + 개인 설정을 담은 .zip 을 메모리에서 만든다."""
    body = request.get_json(silent=True) or {}
    overrides = body.get("overrides")
    if not isinstance(overrides, dict):
        overrides = {}
    minical = body.get("minical")
    if not isinstance(minical, dict):
        minical = {}
    prefs = _minical_prefs(minical)

    payload, name, _doc = current_payload()
    if not payload:
        return jsonify(ok=False, error="내려받을 근무 기록이 없습니다. 먼저 '복원하기(.zip)'로 백업을 올려 주세요.")
    records = records_from_payload(payload)
    applied = 0
    for key, ov in overrides.items():
        m = DATE_RE.match(str(key))
        if not m or not isinstance(ov, dict):
            continue
        rec = records.get(key)
        if rec is None:
            rec = _blank_record(int(m.group(1)), int(m.group(2)), int(m.group(3)))
            records[key] = rec
        if "work" in ov:
            rec["work"] = str(ov.get("work") or "")[:60]
        if "memo" in ov:
            text = str(ov.get("memo") or "").replace("\r\n", "\n").rstrip("\n")
            rec["memos"] = [text] + [""] * 9
        applied += 1

    zbytes = build_backup_zip(records, prefs)
    return jsonify(ok=True, sourceZip=name, sourceDataJs="data.js" if name == "data.js" else "",
                   fileName="shiftmanpro_updated_%s.zip" % datetime.date.today().strftime("%Y%m%d"),
                   bytes=len(zbytes), sha=hashlib.sha256(zbytes).hexdigest()[:12],
                   days=len(records), applied=applied,
                   minical=prefs, minicalKeys=len(prefs),
                   note="임시공휴일(holi)은 나는교대자다 Pro 백업 형식에 필드가 없어 .zip에 담기지 않습니다.",
                   base64=base64.b64encode(zbytes).decode("ascii"))


@app.errorhandler(413)
def too_large(_e):
    return jsonify(ok=False, error="파일이 너무 큽니다(최대 4 MB). 나는교대자다 Pro 백업 .zip을 골라 주십시오."), 413


def only_this_pc():
    """다른 사이트가 자기 주소를 이 PC로 돌려 자료를 읽지 못하게 한다(DNS rebinding)."""
    if request.host.split(":")[0] not in ("127.0.0.1", "localhost"):
        return Response("이 PC에서만 열 수 있습니다.", status=403, mimetype="text/plain; charset=utf-8")


if __name__ == "__main__":
    host = os.environ.get("HOST", "127.0.0.1")
    if host == "127.0.0.1":
        app.before_request(only_this_pc)
    port = int(os.environ.get("PORT", "8000"))
    print("교대 근무표 — http://127.0.0.1:%d/" % port)
    app.run(host=host, port=port, debug=False)
