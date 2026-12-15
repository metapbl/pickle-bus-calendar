# 🚌 교대 근무표 (pickle-bus-calendar)

**피클(Pickle) 미니앱 전용 코드입니다.** 교대 근무자를 위한 달력 템플릿으로 근무·휴무·메모 관리, 연차·통계, 나만의 기념일·생일(양력·음력)을 지원하며, **나는교대자다 Pro** 백업 `.zip`을 올리면 기존 기록과 설정이 그대로 복원됩니다.

## 실행 방법

### 1) 피클(Pickle) 미니앱 / 정적 웹 (서버 없이)

피클 미니앱 환경 또는 정적 호스팅(GitHub Pages 등)에서는 `index.html` · `data.js` · `bus.png`만으로 동작합니다.

```bash
python3 -m http.server 8000
# 브라우저에서 http://127.0.0.1:8000/ 열기
```

브라우저에서 `index.html` 을 직접 열어도 됩니다.
서버가 없을 때는 복원본이 브라우저 `localStorage` 에 저장되고, `.zip` 해제·생성도
브라우저 안에서(`DecompressionStream` / `CompressionStream`) 처리됩니다.
(같은 브라우저·같은 주소에서만 유지됩니다. 기기를 바꾸면 `.zip` 으로 옮겨 주세요.)

### 2) Python 백엔드 (선택)

```bash
pip install -r requirements.txt
python app.py            # http://127.0.0.1:8000
PORT=9000 python app.py  # 포트 변경
```

서버로 열면 복원본이 `DATA_DIR`(기본 `.shiftcal_data/`)에 남아 브라우저를 바꿔도 유지됩니다.

## 백업 `.zip` 복원 / 내려받기

**설정 → 복원하기(.zip)** 에서 나는교대자다 Pro 백업 파일을 고르면 바로 복원됩니다.
근무·메모와 함께 `preferences` 의 `MINICAL_*`(이름·입사일·모닝콜·나만의 기념일)까지 돌아옵니다.
순정 Pro 백업(`MINICAL_*` 없음)은 근무·메모만 복원하고 오류 없이 지나갑니다.

**설정 → 백업하기(.zip)** 은 지금 화면의 근무·메모와 대기 중 변경을 담은
나는교대자다 Pro 백업 형식 `.zip` 을 내려받습니다.

## 파일

| 파일 | 설명 |
| --- | --- |
| `index.html` | 앱 화면 전체(HTML·CSS·JS 한 파일) |
| `data.js` | 기본 달력·공휴일 데이터 (+ 24절기·기념일·세시풍속 표) |
| `app.py` | (선택) Python 서버 — `/api/load`, `/api/import-zip`, `/api/export-zip` |
| `bus.png` | 아이콘 |
| `requirements.txt` | `flask` |
| `LICENSE` | MIT License |
| `android-widget/` | 📱 안드로이드 홈 화면 위젯(Kotlin, `2×2`~`4×7` 크기 조절) — 기기 캘린더를 읽어 오늘~60일 후의 근무·메모를 보여 줍니다. [안내](android-widget/README.md) · [APK](https://github.com/metapbl/pickle-bus-calendar/releases/download/widget-apk-latest/shift-widget-debug.apk) |
