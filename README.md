# 🚌 교대 근무표 (pickle-bus-calendar)

**피클(Pickle) 미니앱 전용 코드입니다.** 교대 근무자를 위한 달력 템플릿으로 근무·휴무·메모 관리, 연차·통계, 나만의 기념일·생일(양력·음력)을 지원하며, **나는교대자다 Pro** 백업 `.zip`을 올리면 기존 기록과 설정이 그대로 복원됩니다.

## 쓰는 방법

### 1) 피클(Pickle)에서 바로 쓰기 — 가장 간단한 방법

1. 피클에게 이 저장소 주소(`https://github.com/metapbl/pickle-bus-calendar`)를 주고 **"이 코드로 내 근무표 미니앱 만들어 줘"** 라고 부탁합니다.
2. 열린 미니앱의 **설정** 탭 → `변경 내역` 카드에서 **복원하기(.zip)** 를 누르고, 쓰던 폰에서 받아 둔 백업 `.zip` 파일을 고릅니다. 근무·메모와 함께 이름·입사일·모닝콜·나만의 기념일 같은 설정(`MINICAL_*`)까지 그대로 돌아옵니다.
3. 폰을 바꾸거나 앱을 다시 깔 때도 같습니다. 지금 쓰는 미니앱에서 **백업하기(.zip)** 로 받아 둔 파일을 새 폰의 미니앱에 **복원하기(.zip)** 로 넣으면 됩니다.

**구글 캘린더 적용** 도 피클 안에서만 동작합니다. 미니앱의 이 버튼이 피클에게 요청을 보내 구글 캘린더와 `data.js` 를 함께 맞춥니다.

### 2) 서버 없이 웹으로 바로 쓰기

설치도 서버도 필요 없습니다. `index.html` 이 화면이고, `data.js` 가 기본 달력·공휴일 데이터입니다.

- **GitHub Pages**: 저장소 **Settings → Pages** 에서 Source 를 `Deploy from a branch`, Branch 를 `main` / `/(root)` 로 정해 저장하면 `https://metapbl.github.io/pickle-bus-calendar/` 에서 열립니다.
- **파일로 열기**: 내려받은 폴더의 `index.html` 을 브라우저에서 직접 열어도 됩니다.

서버가 없을 때는 복원본이 브라우저 `localStorage` 에 저장되고, `.zip` 해제·생성도
브라우저 안에서(`DecompressionStream` / `CompressionStream`) 처리됩니다.
그래서 **같은 브라우저·같은 주소에서만** 기록이 남습니다. 기기를 바꾸거나 브라우저 저장
데이터를 지우기 전에는 **백업하기(.zip)** 로 `.zip` 을 받아 두고, 새 곳에서
**복원하기(.zip)** 로 넣어 주세요. (`구글 캘린더 적용` 은 피클이 함께 도는 작업을 부르는
버튼이라, 웹 단독으로 열면 동작하지 않습니다.)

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
| `bus.png` | 아이콘 |
| `app.py` | (선택) 로컬 개발·테스트용 Python 서버(`requirements.txt` 는 `flask`) — 웹으로 쓰는 데는 필요 없습니다 |
| `LICENSE` | MIT License |
| `android-widget/` | 📱 안드로이드 홈 화면 위젯(Kotlin, `2×2`–`4×7` 크기 조절) — 기기 캘린더를 읽어 오늘부터 60일 뒤까지의 근무·메모를 보여 줍니다. [안내](android-widget/README.md) · [APK](https://github.com/metapbl/pickle-bus-calendar/releases/download/widget-apk-latest/shift-widget-debug.apk) |
