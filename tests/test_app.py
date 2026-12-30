"""app.py 의 불러오기, 복원, 백업을 Flask 시험용 클라이언트로 확인한다. 자료는 모두 가상이다."""
import base64
import io
import json
import os
import sys
import tempfile
import unittest
import zipfile

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
import app as server  # noqa: E402

PREFS = {"MINICAL_NAME": "가상", "MINICAL_HIREDATE": "2020-07-01", "MINICAL_ALARM_AM": "05:30",
         "MINICAL_ALARM_OTHER": "09:00", "MINICAL_DAY_ALARMS": {"2026-12-30": "07:10"},
         "MINICAL_ANNIVERSARIES": []}


def record(y, m, d, work="", memo=""):
    return {"year": y, "month": m, "day": d, "work": work, "memos": [memo]}


def backup(records, prefs=None, raw=None):
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr(server.MEMBER, raw or json.dumps({"dayRecords": records, "preferences": prefs or {}}))
    return buf.getvalue()


class AppTest(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        self.addCleanup(self.dir.cleanup)
        old = os.environ.get("DATA_DIR")
        os.environ["DATA_DIR"] = self.dir.name
        self.addCleanup(lambda: os.environ.update(DATA_DIR=old) if old else os.environ.pop("DATA_DIR"))
        self.client = server.app.test_client()

    def restore(self, raw):
        return self.client.post("/api/import-zip", data={"file": (io.BytesIO(raw), "a.zip")})

    def load(self):
        return self.client.get("/api/load").get_json()

    def test_복원한_자료가_불러오기에_나온다(self):
        res = self.restore(backup([record(2026, 12, 29, "오전", "점심 약속"), record(2026, 12, 31, "오후")], PREFS)).get_json()
        self.assertEqual((res["ok"], res["days"], res["memoCount"]), (True, 2, 1))
        got = self.load()
        self.assertEqual((got["workStart"], got["workEnd"], got["workSeq"], got["workCodes"]),
                         ("2026-12-29", "2026-12-31", "A.B", ["오전", "오후"]))
        self.assertEqual(got["memos"], {"2026-12-29": "점심 약속"})
        self.assertEqual((got["prefs"]["name"], got["prefs"]["hireDate"], got["prefs"]["alarmAm"]),
                         ("가상", "2020-07-01", "05:30"))

    def test_피클이_쓰는_응답_항목이_남아_있다(self):
        res = self.restore(backup([record(2026, 12, 29, "오전")], PREFS)).get_json()
        self.assertLessEqual({"ok", "source", "days", "workStart", "workEnd", "memoCount", "prefs", "has", "payload"}, set(res))
        self.assertLessEqual({"ok", "zipName", "zipBytes", "zipSha", "alarmDefaults", "alarmOverrides", "alarmHistory",
                              "workStart", "workEnd", "workDays", "workCodes", "workSeq", "memos", "memoCount",
                              "prefs", "has"}, set(self.load()))
        self.assertLessEqual({"name", "hireDate", "alarmAm", "alarmOther", "dayAlarms", "anniversaries"}, set(res["prefs"]))
        out = self.client.post("/api/export-zip", json={}).get_json()
        self.assertLessEqual({"ok", "sourceZip", "sourceDataJs", "fileName", "bytes", "sha", "days", "applied",
                              "minical", "minicalKeys", "note", "base64"}, set(out))

    def test_백업에_화면의_변경이_들어간다(self):
        self.restore(backup([record(2026, 12, 29, "오전")]))
        out = self.client.post("/api/export-zip", json={
            "overrides": {"2026-12-30": {"work": "오후", "memo": "운동"}},
            "minical": {"name": "가상", "hireDate": "2020-07-01"}}).get_json()
        with zipfile.ZipFile(io.BytesIO(base64.b64decode(out["base64"]))) as z:
            doc = json.loads(z.read(server.MEMBER))
        self.assertEqual([(r["day"], r["work"], r["memos"][0]) for r in doc["dayRecords"]],
                         [(29, "오전", ""), (30, "오후", "운동")])
        self.assertEqual(doc["preferences"]["MINICAL_HIREDATE"], "2020-07-01")

    def test_4MB가_넘으면_413과_안내가_나오고_이전_복원본이_남는다(self):
        self.restore(backup([record(2026, 12, 29, "오전")]))
        res = self.restore(b"0" * (4 * 1024 * 1024 + 1))
        self.assertEqual(res.status_code, 413)
        self.assertIn("4 MB", res.get_json()["error"])
        self.assertEqual(self.load()["workCodes"], ["오전"])

    def test_zip이_아니면_거절한다(self):
        self.assertFalse(self.restore(b"not a zip").get_json()["ok"])


if __name__ == "__main__":
    unittest.main()
