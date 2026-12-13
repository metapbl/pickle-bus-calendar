# 📱 근무표 2×3 위젯 (Android · Kotlin)

기기에 이미 들어 있는 캘린더(**구글 캘린더 포함**, 안드로이드 내장 `CalendarContract`)를 읽어,
**오늘부터 7일**의 근무와 메모를 `2×3` 홈 화면 위젯으로 보여 줍니다.
같은 저장소의 미니앱(`../index.html`, 교대 근무표)과 **같은 연차 계산식**과 **같은 근무 색**을 씁니다.

## 위젯

- 크기 `2×3` — `minWidth 110dp`, `minHeight 180dp`, 가로·세로 리사이즈 지원
- 토널 플랫 다크 — 카드 `#14181D`, 테두리 흰색 8%, 둥근 모서리 `22dp`
- 헤더 — `{M}월`(`17.5sp`, 왼쪽) · `잔여 연차 {N}일`(우측 정렬, 글자 `10.5sp` · 숫자만 `13.5sp` 굵게 `#DCE4EC`, 입사일 미설정이면 `입사일 설정`)
- 7일이 모두 **같은 높이의 두 줄**
  - 1행: 고정폭 날짜 `54dp`(`12(토)` `16sp` + `(토)` `12.5sp`, 1일만 `M.D`) + 원색 세로 막대 `2×14dp` + 근무명 `16sp`
  - 2행: 메모 `11.5sp` `#8B98A8`, 한 줄 말줄임. 메모가 없는 날은 `일정 없음` 없이 빈 줄
- 푸터(7일 아래 한 줄) — 마지막 갱신 시각 `{HH:mm} 기준`(`9.5sp`, `#6E7B8B`) · `↻`(`16dp`, 누르면 `650ms` 동안 돌며 새로고침) · `⚙️`(`16dp`, 앱 설정 열기). `잔여 연차` 글자를 눌러도 설정이 열립니다
- 날짜 색: 일요일·공휴일 `#FF6B78`, 토요일 `#4D8EFF`, 평일 `#E6EDF5`
- 오늘 행: 은은한 파랑 바탕 + 왼쪽 `2dp` `#448AFF` 선
- 갱신: `updatePeriodMillis` 30분 + **자정 알람**(`00:00:05`·`00:01:15`, `setAndAllowWhileIdle` — 정확한 알람 권한 불필요) + 날짜 변경(`DATE_CHANGED`) · 시간/시간대 변경 · 재부팅 · 캘린더 변경(`PROVIDER_CHANGED`) · `↻` 수동

## 캘린더를 읽는 규칙

| 캘린더 일정 제목 | 위젯에서 |
|---|---|
| `-오전`, `-오후`, `-시프트`, `-단축휴일`, `-무급휴일`, `-유급휴일`, `-주휴일`, `-연차휴가`, `-연차`, `-결근`, `-파업`, `-휴무` | 근무 (제목 앞 `-`를 뗀 이름으로 표시, 이름별 색) |
| 그 밖의 일정 | 메모 (`· 내용`, 여러 건은 `· A · B`) |

- 이름별 색은 미니앱과 같습니다: 오전 `#4DD0E1` · 오후 `#448AFF` · 시프트 `#4ADE80` · 연차휴가 `#FF6D00` · 단축휴일 `#FF4D2E` · 무급휴일 `#EF4444` · 유급휴일 `#DC2626` · 주휴일 `#BE185D` · 결근 `#A21CAF` · 파업 `#7E22CE` · 휴무 `#D84315`.
  글자색은 원색에 흰색을 42% 섞어 어두운 배경에서 읽히게 합니다.
- 여러 날에 걸친 일정은 그 날마다 표시합니다.
- 공휴일 색은 이름에 `공휴일`·`휴일`·`Holiday`·`祝日`·`节假日` 가 들어간 캘린더의 일정이 있는 날을 공휴일로 봅니다(기기 캘린더 앱의 공휴일 캘린더 이름에 따릅니다).

## 연차 계산 (미니앱과 동일)

```
periodYearFor(date) = date 의 해, 단 기념일(= 입사 월·일) 전이면 그 해 - 1
totalLeave(py)      = py - 입사연도 < 1 → 0
                      그 외 min(25, 15 + floor((py - 입사연도 - 1) / 2))
periodRange(py)     = [py 년 기념일, (py+1) 년 기념일 - 1일]
잔여 연차            = totalLeave - (그 주기 안의 -연차/-연차휴가 일수)
```

- 근로기준법 60조 기준: 1년 미만 0일, 1년 15일, 이후 2년마다 1일, 최대 25일.
- 2/29 입사는 윤년이 아닌 해의 기념일을 3/1로 봅니다(미니앱의 `Date` 규칙과 같습니다).
- 사용 일수는 일정이 있는 **날짜**를 셉니다(같은 날 여러 건이어도 1일).

## 설치

1. **APK 내려받기** — GitHub Actions가 `main`에 올라온 소스를 빌드해 Release에 올립니다.
   <https://github.com/metapbl/pickle-bus-calendar/releases/download/widget-apk-latest/shift-widget-debug.apk>
   (또는 Actions 실행 화면의 `shift-widget-debug-apk` 아티팩트)
2. APK를 열어 설치 — "출처를 알 수 없는 앱 설치" 허용이 필요할 수 있습니다.
3. 앱을 열어 **캘린더 권한 허용** → 읽을 캘린더 선택 → **입사일** 선택.
4. 홈 화면을 길게 눌러 **위젯 → 근무표 2×3** 을 추가합니다.

APK는 Android **debug keystore**로 서명된 테스트용 빌드입니다(스토어 배포용이 아닙니다).
빌드마다 서명 키가 새로 만들어지므로, **이전에 설치한 위젯 앱이 있으면 먼저 삭제한 뒤** 새 APK를 설치하세요
(그대로 덮어쓰면 `앱이 설치되지 않았습니다`로 실패할 수 있습니다). 위젯을 추가하지 못하고
`위젯을 추가할 수 없습니다`가 뜨는 문제는 v1.0.1에서 고쳤습니다(리시버 `android:exported="true"`).
글씨가 작다는 요청으로 v1.0.2에서 날짜·요일·근무명·메모·헤더 글자를 키우고(각 +1~+3sp) 새로고침 아이콘을
굵은 원형 화살표(16dp, 2.4dp 선)로 바꿨습니다.

**v1.0.3** — `단축휴일`·`무급휴일`이 `단축…`·`무급…`으로 잘리던 문제를 실제 화면 픽셀 실측으로 고쳤습니다
(좌우 여백 `11dp→8dp`, 날짜칸 `56dp→54dp`, 막대 앞뒤 여백 `4+6dp→3+4dp` → 근무명 칸이 `46.5dp→57.5dp`로 넓어져
4글자와 `10.1(토)`가 30% 이상 여유를 두고 들어갑니다). 상단 아이콘은 푸터로 내려
`잔여 연차`를 우측 정렬했고, 푸터에 마지막 갱신 시각과 `↻`·`⚙️`를 두었습니다. 자정 전환 알람도 추가했습니다.

**v1.0.4** — 설정 화면의 캘린더 선택 목록을 **구글 계정의 기본 캘린더 1개 + 삼성 공휴일 계정(`local.samsungholiday`)의
공휴일·법정기념일·절기와 세시풍속 3개**, 모두 4개로 줄였습니다. 계정 이메일을 코드에 넣지 않고 `ACCOUNT_TYPE`·
`IS_PRIMARY`·`OWNER_ACCOUNT`·`ACCOUNT_NAME` 같은 `CalendarContract` 표준 속성만으로 걸러, 구독(그룹) 캘린더·
기기 로컬 캘린더·다른 계정 캘린더는 목록에서 빠집니다(조건에 맞는 캘린더가 하나도 없는 기기에서는 전체 목록을 그대로 보여 줍니다).
이전 버전에서 저장된 선택값에서 목록에 없는 캘린더 id 는 조회할 때 함께 덜어 냅니다. 푸터의 `↻` 를 누르면
아이콘이 `650ms` 동안 돌아가며 새로고침되는 회전 애니메이션(`ProgressBar` + `animated-rotate`)이 추가되었습니다.

## 직접 빌드

```bash
cd android-widget
gradle assembleDebug          # Android SDK + JDK 17 필요
# 결과: app/build/outputs/apk/debug/app-debug.apk
```

## 개인정보

- 네트워크를 쓰지 않습니다. 캘린더는 기기 안 `CalendarContract`로만 읽고, 고른 캘린더 id와
  입사일은 기기의 `SharedPreferences` 에만 저장합니다.
- 위젯은 읽은 근무·메모를 어디로도 보내지 않습니다.

## 알려진 한계

- 캘린더 변경 알림(`PROVIDER_CHANGED`)은 안드로이드 버전에 따라 앱에 전달되지 않을 수 있습니다.
  그래서 30분 주기 갱신과 `↻` 수동 새로고침을 함께 둡니다.
- 위젯 높이가 `180dp` 근처로 아주 낮게 줄이면 두 줄이 빠듯해집니다. v1.0.3에서 푸터 한 줄(약 `19dp`)이 더해져
  편하게 보이는 최소 높이는 `200dp` 정도입니다(기본 `2×3` 크기는 그보다 높습니다).
- 자정 알람은 `setAndAllowWhileIdle`이라 초 단위 정밀도를 보장하지 않고, 기기가 절전 중이면 몇 분 늦을 수 있습니다.
  그래도 하루가 바뀌는 즉시 다시 그려지고, 30분 주기 갱신이 뒤를 받칩니다.

## 파일

| 경로 | 내용 |
|---|---|
| `app/src/main/java/io/github/metapbl/shiftwidget/ShiftWidgetProvider.kt` | 위젯 리시버(갱신·새로고침·자정) |
| `app/src/main/java/io/github/metapbl/shiftwidget/MidnightScheduler.kt` | 자정 `00:00:05`·`00:01:15` 자동 갱신 알람 |
| `app/src/main/java/io/github/metapbl/shiftwidget/WidgetUpdater.kt` | 위젯 한 장 그리기, 연차 요약 |
| `app/src/main/java/io/github/metapbl/shiftwidget/CalendarRepo.kt` | `CalendarContract` 조회·파싱 |
| `app/src/main/java/io/github/metapbl/shiftwidget/LeaveCalc.kt` | 연차 계산식 |
| `app/src/main/java/io/github/metapbl/shiftwidget/ShiftCatalog.kt` | 근무 이름·색 |
| `app/src/main/java/io/github/metapbl/shiftwidget/MainActivity.kt` | 설정 화면(캘린더 선택·입사일) |
| `app/src/main/res/layout/widget_shift.xml` | 위젯 레이아웃(7행 균등 2행) |
| `.github/workflows/build-widget-apk.yml` (저장소 루트) | APK 자동 빌드 |
