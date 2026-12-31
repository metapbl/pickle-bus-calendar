"""app.py 의 불러오기, 복원, 백업을 Flask 시험용 클라이언트로 확인한다. 자료는 모두 가상이다."""
import base64
import io
import json
import os
import re
import runpy
import sys
import tempfile
import unittest
import zipfile
from unittest import mock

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

    def test_연차_기준이_백업과_복원에_남는다(self):
        self.restore(backup([record(2026, 12, 29, "오전")]))
        out = self.client.post("/api/export-zip", json={"minical": {"leaveBasis": "jan1"}}).get_json()
        self.assertEqual(out["minical"]["MINICAL_LEAVE_BASIS"], "jan1")
        res = self.restore(base64.b64decode(out["base64"])).get_json()
        self.assertEqual((res["prefs"]["leaveBasis"], res["has"]["leaveBasis"]), ("jan1", True))
        self.assertEqual(self.load()["prefs"]["leaveBasis"], "jan1")

    def test_연차_기준이_없거나_이상하면_넣지_않는다(self):
        for prefs in ({}, {"MINICAL_LEAVE_BASIS": "abc"}, {"MINICAL_LEAVE_BASIS": ["jan1"]}):
            res = self.restore(backup([record(2026, 12, 29, "오전")], prefs)).get_json()
            self.assertNotIn("leaveBasis", res["prefs"])
            self.assertFalse(res["has"]["leaveBasis"])
        out = self.client.post("/api/export-zip", json={"minical": {"name": "가상"}}).get_json()
        self.assertNotIn("MINICAL_LEAVE_BASIS", out["minical"])

    def test_메모의_스크립트_태그가_화면을_끊지_않는다(self):
        memo = "</script><b>x"
        self.restore(backup([record(2026, 12, 29, "오전", memo)]))
        html = self.client.get("/").get_data(as_text=True)
        self.assertNotIn(memo, html)
        init = re.search(r"<script>window\.initialData=(.*?);</script>", html).group(1)
        self.assertEqual(json.loads(init)["memos"], {"2026-12-29": memo})

    def test_없는_날짜와_범위_밖의_날짜는_건너뛴다(self):
        res = self.restore(backup([record(2026, 13, 1, "오전"), record(1999, 12, 31, "오전"), record(2101, 1, 1, "오전"),
                                   record(2026, 2, 29, "오전"), record(2026, 12, 29, "오후")])).get_json()
        self.assertEqual((res["ok"], res["days"], res["workStart"], res["workEnd"]), (True, 1, "2026-12-29", "2026-12-29"))
        self.assertEqual(self.load()["workCodes"], ["오후"])

    def test_쓸_수_있는_날짜가_없으면_거절한다(self):
        self.assertFalse(self.restore(backup([record(2026, 13, 1, "오전")])).get_json()["ok"])

    def test_풀면_32MB가_넘는_파일을_거절하고_이전_복원본이_남는다(self):
        self.restore(backup([record(2026, 12, 29, "오전")]))
        good = json.dumps({"dayRecords": [record(2026, 12, 30, "오후")]})
        res = self.restore(backup([], raw=good + " " * (32 * 1024 * 1024))).get_json()
        self.assertFalse(res["ok"])
        self.assertIn("32 MB", res["error"])
        self.assertEqual(self.load()["workCodes"], ["오전"])

    def test_글자가_아닌_근무와_메모는_빈_값으로_본다(self):
        bad = [{**record(2026, 12, 28), "work": ["오전"], "memos": [5, "점심"]}, {**record(2026, 12, 29, "오후"), "memos": 5}]
        res = self.restore(backup(bad))
        self.assertEqual(res.status_code, 200)
        got = res.get_json()["payload"]
        self.assertEqual((got["workSeq"], got["workCodes"], got["memos"]), (".A", ["오후"], {"2026-12-28": "점심"}))
        self.assertFalse(self.restore(backup(5)).get_json()["ok"])

    def test_근무가_없는_data_js_가_새로워져도_복원본을_쓴다(self):
        self.restore(backup([record(2026, 12, 29, "오전")], PREFS))
        path = os.path.join(self.dir.name, "data.js")
        for work, want in (({}, ["오전"]), ({"2026-12-30": "오후"}, ["오후"])):
            with open(path, "w", encoding="utf-8") as f:
                f.write("window.SHIFT_DATA=" + json.dumps({"work": work, "memos": {}}) + ";")
            os.utime(path, (4e9, 4e9))
            with mock.patch.object(server, "DATA_JS", path):
                got = self.load()
            self.assertEqual((got["ok"], got["workCodes"]), (True, want))
            self.assertEqual("prefs" in got, not work)

    def test_이_PC에서만_열면_다른_주소로_온_요청을_거절한다(self):
        env = {k: v for k, v in os.environ.items() if k not in ("HOST", "PORT")}
        for extra, want in (({}, 403), ({"HOST": "0.0.0.0"}, 200)):
            with mock.patch.dict(os.environ, {**env, **extra}, clear=True), mock.patch("flask.Flask.run"), \
                    mock.patch("builtins.print"):
                client = runpy.run_path(server.__file__, run_name="__main__")["app"].test_client()
                self.assertEqual(client.get("/api/load", headers={"Host": "evil.example:8000"}).status_code, want)
                for host in ("127.0.0.1:8000", "localhost:8000"):
                    self.assertEqual(client.get("/api/load", headers={"Host": host}).status_code, 200)

    def test_HOST를_정하지_않으면_이_PC에서만_열린다(self):
        env = {k: v for k, v in os.environ.items() if k not in ("HOST", "PORT")}
        for extra, want in (({}, "127.0.0.1"), ({"HOST": "0.0.0.0"}, "0.0.0.0")):
            with mock.patch.dict(os.environ, {**env, **extra}, clear=True), mock.patch("flask.Flask.run") as run, \
                    mock.patch("builtins.print"):
                runpy.run_path(server.__file__, run_name="__main__")
            self.assertEqual(run.call_args.kwargs["host"], want)


if __name__ == "__main__":
    unittest.main()
