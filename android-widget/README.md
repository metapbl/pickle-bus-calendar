# 📱 근무표 위젯 (Android · Kotlin)

기기에 이미 들어 있는 캘린더(**구글 캘린더 포함**, 안드로이드 내장 `CalendarContract`)를 읽어,
**오늘부터 60일 후(총 61일)** 의 근무와 메모를 홈 화면 위젯에 보여 주고, 위아래로 넘겨 볼 수 있습니다.
위젯은 **`2×2` ~ `4×7`** 로 늘리고 줄일 수 있고, 크기를 바꿔도 **카드 한 줄의 높이(`36dp`)와 글씨 크기는 그대로**입니다(v1.2.1).
같은 저장소의 미니앱(`../index.html`, 교대 근무표)과 **같은 연차 계산식**과 **같은 근무 색**을 씁니다.

## 위젯

- 크기 **`2×2` ~ `4×7`** (v1.2.1) — `minWidth`/`minResizeWidth` `110dp`, `minHeight`/`minResizeHeight` `110dp`,
  `maxResizeWidth` `500dp`, `maxResizeHeight` `800dp`, `resizeMode="horizontal|vertical"`. 기본 배치는 지금과 같은 `2×3`(`targetCellWidth 2` · `targetCellHeight 3`)
- **시스템 라이트/다크 모드 자동** (v1.1.1) — 다크는 `#14181D` 톤 그대로, 라이트는 미니앱 `토널 플랫` 라이트 톤(`#FFFFFF` 카드 · `#F3F5F7` 바탕 · `#111827` 먹색 글씨 · `#16A34A` 초록 포인트). 색은 모두 `res/values/colors.xml`(라이트) · `res/values-night/colors.xml`(다크)에 있고 레이아웃·drawable·Kotlin(`Context.getColor`)이 같은 이름을 씁니다
- 둥근 모서리 `22dp`
- 헤더 — `근무표`(고정 제목, `17.5sp`, 왼쪽 · v1.1.5) · `잔여 연차 {N}일`(우측 정렬, 글자 `10.5sp` · 숫자만 `13.5sp` 굵게 `@color/leave_num`, 입사일 미설정이면 `입사일 설정`)
- 가운데 **61일 목록**(`ListView`, 세로 스크롤) — **오늘 ~ 오늘의 60일 후**, **오늘은 인덱스 `0`** (v1.1.4 · 범위 v1.2.1)
  - 한 행은 **왼쪽 칸(날짜·근무) + 오른쪽 칸(두 줄)** 두 칸(`item_widget_day.xml`) — **A안**(v1.2.1)
    - 왼쪽 칸 `62dp`(`paddingStart 4dp`) — 세로 두 줄
      1. 날짜 `12.14(일)` — 숫자 `15sp` 굵게 + 요일 `11.5sp` 굵게(높이 `16dp`)
         - 날짜 표기(v1.1.5) — **1일**과 **목록 1번(오늘)** 은 `M.D`(`12.14(일)` · `1.1(금)`), 나머지 날은 `D`(`15(월)`). 달은 이 두 곳이 알려 줍니다
      2. 근무 — 원색 세로 막대 `2×11dp` + 근무명 `12.5sp` 굵게(높이 `14dp`, 위 `3dp` 띄움). `단축휴일`·`무급휴일`도 이 칸에 그대로 들어갑니다
      - 날짜와 근무가 한 칸에 묶여 `12.14(일)` 과 근무 막대가 같은 줄에서 자리를 다투지 않고, 좁은 `2칸`에서도 날짜가 잘리지 않습니다
    - 오른쪽 칸(`weight 1`, `marginStart 4dp`) — 두 줄 모두 `11.5sp`
      1. `tvRight1`(**공휴일** 빨강 `@color/date_sun` · **24절기·기념일·세시풍속** 노랑 `@color/special_amber`) — 맨 앞 점 없이 ` · ` 로 이어 씀
      2. `tvRight2`(**개인 메모**) — 맨 앞 점 `· `, `@color/memo` 회색
    - **A안 배치 규칙(확정)** — 짧은 메모가 날마다 위아래로 흔들리지 않게 **2행 자리를 기본**으로 씁니다
      1. 공휴일·절기가 있는 날 → 1행: 공휴일·절기 / 2행: `· 메모`(여러 건은 ` · ` 로 이음). 메모가 없으면 2행은 `INVISIBLE`
      2. 공휴일·절기 없음 + **짧은 메모 1건(12자 이하)** → 1행은 `INVISIBLE`(자리만 비움) / 2행: `· 메모`
         → 공휴일이 있는 날의 메모와 **같은 높이(2행)** 에 놓입니다
      3. 공휴일·절기 없음 + **메모 2건 이상이거나 1건이 긴 경우(12자 초과)** → 1행: `· 첫 메모` / 2행: `· 나머지` — 비어 있던 1행까지 써서 좁은 `2칸`에서도 메모가 더 보입니다.
         긴 메모 1건은 가운데에서 가장 가까운 띄어쓰기에서 두 줄로 나눕니다(단어가 두 줄에 걸치지 않게)
      4. 메모도 공휴일·절기도 없음 → 두 줄 모두 `INVISIBLE`(줄 높이는 그대로)
    - 두 줄 높이(`16dp` · `14dp`)가 고정이라 안쪽 글자를 감춰도 **행 내용 높이(`16 + 3 + 14 = 33dp`)는 늘 같습니다** —
      행 높이가 고정(`36dp`)이어도 모든 날의 날짜·근무 줄 위치가 정확히 같습니다(v1.1.7 규칙)
  - **카드 높이 `36dp` 고정**(v1.2.1) — `RemoteViews.setViewLayoutHeight`(Android 12+)로 **모든 위젯 크기에서 같은 `36dp`** 를 넣습니다.
    v1.2.0 의 `2×3` 실측 행 높이(`(327 − 69 − 6) ÷ 7 = 36dp`) 그대로라, 크기를 바꿔도 글씨·줄 높이가 지금과 똑같고 **보이는 날 수만** 달라집니다
    | 세로 칸 | 위젯 높이(추정) | 보이는 행 |
    | --- | --- | --- |
    | 2칸 | 약 `215dp` | **4행 강행** |
    | 3칸(지금) | 약 `327dp` | 7행 |
    | 4칸 | 약 `439dp` | 10행 |
    | 5칸 | 약 `551dp` | 13행 |
    | 6칸 | 약 `663dp` | 16행 |
    | 7칸 | 약 `775dp` | 19행 |
    - `2칸`은 카드 높이를 깎지 않고 **4행을 그대로 넣습니다**(`(215 − 69 − 3) ÷ 4 = 35.75dp` → `36dp` 유지, 마지막 행이 아래에서 1dp 잘리지만 내용 여유 3dp 안이라 글씨는 그대로)
    - 목록 영역에 행이 정수로 들어가지 않고 남는 자투리(0~35dp)는 목록 **아래 여백**(`setViewPadding`)으로 비워, 다음 날짜가 반쯤 걸쳐 잘려 보이지 않습니다
  - **날짜 사이 구분선**(v1.1.9) — 목록(`ListView`)에 `divider="@color/divider"` · `dividerHeight="1dp"`. 라이트 `#E5E7EB`, 다크 `#0EFFFFFF`
    - 높이 기준(v1.1.3): 삼성 One UI 세로 홈 화면은 `OPTION_APPWIDGET_MIN_HEIGHT` 가 실제 높이보다 작게 오기 때문에,
      **세로 모드에서는 `OPTION_APPWIDGET_MAX_HEIGHT`, 가로 모드에서는 `MIN_HEIGHT`** 를 씁니다. 소수점 아래는 버려 8번째 행이 반쯤 걸치지 않습니다.
    - 목록은 `clipChildren`·`clipToPadding` 이 `true` 인 `FrameLayout` 안에 있어 **푸터 영역을 절대 침범하지 않습니다**(v1.1.3).
  - 기본 스크롤 위치는 **오늘**(`RemoteViews.setScrollPosition(0)`, Android 12+). 목록의 첫 행이 오늘이라 위로는 더 올라갈 것이 없고, 아래로 넘기면 앞으로 60일
  - **오늘 복귀 (v1.1.4)** — **오늘이 목록 인덱스 0** 이라, 런처가 목록(`ListView`)을 기본 위치(0번)에서 열면 그대로 **오늘이 1번**입니다.
    v1.1.2·v1.1.3 의 지연 스크롤 보정(`markScrollToToday`·`consumeScrollToToday`·`scheduleScrollOnly`·
    `partiallyUpdateAppWidget`)은 **모두 걷어 냈습니다** — 오늘이 0번이면 보정할 것이 없고, 삼성 One UI 런처가 어떤 타이밍에 목록을 열어도 결과가 같습니다.
  - `↻` 새로고침은 **확실히 0번(오늘)에서 새로 시작**합니다 — 목록 인텐트의 data URI 에 `refreshNonce` 를 붙여(`shiftwidget://list/{위젯 id}/{행 높이}/{nonce}`),
    런처가 기존 어댑터의 스크롤 위치를 물려받지 않고 새 공장(`RemoteViewsFactory`)을 만들게 합니다.
    30분 주기·자정·날짜 변경 갱신에서는 nonce 를 올리지 않아 **목록이 다시 만들어지지 않습니다**(불필요한 깜빡임 없음)
- 푸터(목록 아래 한 줄, 고정) — 마지막 갱신 시각 `{HH:mm} 기준`(`9.5sp`, `@color/footer_time`) · `↻`(아이콘 `16dp`·터치 영역 `26dp`, 누르면 `650ms` 동안 돌며 새로고침 후 오늘 위치로) · `⚙️`(아이콘 `16dp`·터치 영역 `26dp`, 앱 설정 열기). `잔여 연차` 글자를 눌러도 설정이 열립니다
- 날짜 색: 일요일·공휴일 `@color/date_sun`(다크 `#FF6B78` / 라이트 `#DC2626`), 토요일 `@color/date_sat`(다크 `#4D8EFF` / 라이트 `#2563EB`), 평일 `@color/date_text`
- 오늘 행: **둥근 바탕 하나로 강조**(v1.1.6) — 다크는 `#2E448AFF`(rgba(68,138,255,0.18)), 라이트는 `#DCFCE7`, 모서리 `8dp`(`@drawable/bg_row_today`). **테두리·왼쪽 강조선·그림자는 없음**
- 갱신: `updatePeriodMillis` 30분 + **자정 알람**(`00:00:05`·`00:01:15`, `setAndAllowWhileIdle` — 정확한 알람 권한 불필요) + 날짜 변경(`DATE_CHANGED`) · 시간/시간대 변경 · 재부팅 · 캘린더 변경(`PROVIDER_CHANGED`) · 위젯 크기 변경(`onAppWidgetOptionsChanged`) · 라이트/다크 전환(`CONFIGURATION_CHANGED`) · `↻` 수동

## 캘린더를 읽는 규칙

| 캘린더 일정 제목 | 위젯에서 |
|---|---|
| `-오전`, `-오후`, `-시프트`, `-단축휴일`, `-무급휴일`, `-유급휴일`, `-주휴일`, `-연차휴가`, `-연차`, `-결근`, `-파업`, `-휴무` | 근무 (제목 앞 `-`를 뗀 이름으로 표시, 이름별 색) |
| 그 밖의 일정 | 개인 메모 (`· 내용`, 여러 건은 `· A · B`, 회색 · 2행 오른쪽 칸) |

- **읽는 캘린더(v1.2.0)** — 삼성 캘린더의 `공휴일`·`법정기념일`·`절기와 세시풍속`(계정 `local.samsungholiday`) **3종은 읽지도, 설정 목록에 보여 주지도 않습니다.**
  공휴일·절기·기념일·풍속은 앱에 내장한 표(`assets/holidays.json` · `assets/special_days.json`)로 그리고, 캘린더는 **구글 기본 캘린더 같은 메모용 캘린더**만 읽습니다.

- **메모 중복(v1.0.9)** — 같은 날 여러 캘린더가 같은 기념일을 띄어쓰기만 다르게 넣으면(공휴일 캘린더 `어린이날` + 법정기념일 캘린더 `어린이 날`) **먼저 읽힌 표기 한 건만** 보여 줍니다. 비교는 줄바꿈·탭·줄바꿈 없는 공백을 모두 뺀 글자로 합니다. 글자가 실제로 다른 메모(`입하`, `시원이치과` 등)는 그대로 따로 표시합니다.

- 이름별 색은 미니앱과 같습니다: 오전 `#4DD0E1` · 오후 `#448AFF` · 시프트 `#4ADE80` · 연차휴가 `#FF6D00` · 단축휴일 `#FF4D2E` · 무급휴일 `#EF4444` · 유급휴일 `#DC2626` · 주휴일 `#BE185D` · 결근 `#A21CAF` · 파업 `#7E22CE` · 휴무 `#D84315`.
  글자색은 원색에 흰색을 42% 섞어 어두운 배경에서 읽히게 합니다.
- 여러 날에 걸친 일정은 그 날마다 표시합니다.
- 공휴일 색은 내장 표(`assets/holidays.json`)에 있는 날입니다. v1.1.9 까지 쓰던 "이름에 `공휴일`·`휴일` 이 들어간 캘린더" 규칙은 삼성 캘린더 3종을 빼면서 함께 걷어냈습니다(v1.2.0).

### 공휴일 표를 앱에 내장 (v1.1.1)

- `assets/holidays.json` 에 **2000~2100년 공휴일 2,037건**을 넣었습니다. 같은 저장소 `data.js` 의 `holidays` 와 같은 표이고,
  「관공서의 공휴일에 관한 규정」 개정(대통령령 제36290호, 2026-04-30 공포 · 2026-05-11 시행)에 따른 **제헌절(7.17) 복원 · 5.1 `노동절` · 제헌절·노동절 대체공휴일** 이 들어 있습니다.
- 이 표에 있는 날은 **삼성 `공휴일` 캘린더를 켜지 않아도** 빨간 날로 그리고, 그 이름을 메모로 답니다(예: `· 제헌절`).
- 구글 캘린더(`제헌절`)나 삼성 캘린더(`어린이 날`)에 같은 이름이 또 있으면 **1건만** 남깁니다 —
  비교 키는 `·`(앞에 붙은 것)와 모든 공백(`[\s\u00A0]`)을 뺀 글자라 `어린이 날` = `어린이날` 입니다.
- 캘린더 권한이 없어도 이 표만으로 공휴일 색·이름은 그대로 보입니다.

### 절기·기념일·세시풍속 표를 앱에 내장 (v1.2.0)

- `assets/special_days.json` 에 **2000~2100년 24절기 · 기념일 8개 · 세시풍속 7개, 3,933건**을 넣었습니다(날짜 3,690일).
  - 24절기 — 소한·대한·입춘·우수·경칩·춘분·청명·곡우·입하·소만·망종·하지·소서·대서·입추·처서·백로·추분·한로·상강·입동·소설·대설·동지
  - 기념일 8개 — `식목일` · `4·19` · `어버이날` · `스승의 날` · `5·18` · `부부의 날` · `6·25` · `국군의 날`
    (요청에 따라 `4·19`는 `4·19혁명`을 빼고 `4·19`만, `이순신 탄신일`은 넣지 않습니다)
  - 세시풍속 7개 — `정월대보름` · `한식` · `단오` · `초복` · `중복` · `말복` · `칠석`
- 이 표에 있는 날은 2행 왼쪽 칸에 **노란 글씨**로 나오고, 그날이 공휴일이면 공휴일(빨강)이 먼저 나옵니다.
- 한 날에 두세 개가 겹치면(`식목일 · 청명 · 한식`, `현충일 · 단오 · 망종`) 모두 ` · ` 로 이어 보여 줍니다(101년 동안 2개 겹침 약 430일, 3개 겹침 15~18일, 4개 이상은 없음).
  같은 이름이 공휴일과 절기에 함께 있으면 **공휴일 하나만** 남깁니다(예: 2024-10-01 `국군의날`).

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
   Release 자산 이름은 워크플로가 올리는 `shift-widget-debug.apk` 그대로이고,
   옆에서 건네드리는 파일은 버전을 붙여 `shift-widget-v1.2.0.apk` 로 이름 붙였습니다(내용은 같은 빌드).
2. APK를 열어 설치 — "출처를 알 수 없는 앱 설치" 허용이 필요할 수 있습니다.
3. 앱을 열어 **캘린더 권한 허용** → 읽을 캘린더 선택 → **입사일** 선택.
4. 홈 화면을 길게 눌러 **위젯 → 근무표** 를 추가하고, 필요하면 손가락으로 `2×2` ~ `4×7` 로 늘리고 줄입니다.

APK는 스토어 배포용이 아닙니다. 워크플로에 **고정 서명 Secrets**(`KEYSTORE_BASE64`·`KEYSTORE_PASS`·`KEY_ALIAS`·`KEY_PASS`)가
등록되어 있으면 그 키로 서명되어 **v1.1.1부터는 앱을 지우지 않고 덮어쓰기 업데이트**가 되고, 입사일·캘린더 설정도 그대로 남습니다
(빌드 로그에 `고정 키스토어로 서명된 것을 확인했습니다` 가 남습니다). Secrets 가 없으면 Android 기본 debug 키로 빌드되어
빌드마다 키가 새로 생기므로, 그때는 **이전에 설치한 위젯 앱을 먼저 삭제한 뒤** 설치해야 합니다.
위젯을 추가하지 못하고
`위젯을 추가할 수 없습니다`가 뜨는 문제는 v1.0.1에서 고쳤습니다(리시버 `android:exported="true"`).
글씨가 작다는 요청으로 v1.0.2에서 날짜·요일·근무명·메모·헤더 글자를 키우고(각 +1~+3sp) 새로고침 아이콘을
굵은 원형 화살표(16dp, 2.4dp 선)로 바꿨습니다.

**v1.0.3** — `단축휴일`·`무급휴일`이 `단축…`·`무급…`으로 잘리던 문제를 실제 화면 픽셀 실측으로 고쳤습니다
(좌우 여백 `11dp→8dp`, 날짜칸 `56dp→54dp`, 막대 앞뒤 여백 `4+6dp→3+4dp` → 근무명 칸이 `46.5dp→57.5dp`로 넓어져
4글자와 `10.1(토)`가 30% 이상 여유를 두고 들어갑니다). 상단 아이콘은 푸터로 내려
`잔여 연차`를 우측 정렬했고, 푸터에 마지막 갱신 시각과 `↻`·`⚙️`를 두었습니다. 자정 전환 알람도 추가했습니다.

**v1.2.1** — **A안 레이아웃 + `2×2`~`4×7` 크기 조절 + 오늘~+60일(61일) 목록.**
카드 한 줄의 높이를 `36dp` 로 고정해, 위젯 크기를 바꿔도 글씨·줄 높이는 지금 그대로이고 **보이는 날 수만** 달라집니다.

- `item_widget_day.xml` — 한 행을 **왼쪽 칸(`62dp`)** 과 **오른쪽 칸(`weight 1`)** 으로 나눴습니다. 왼쪽은 날짜(`15sp`+요일 `11.5sp`, 높이 `16dp`) 아래 근무(막대 `2×11dp`+근무명 `12.5sp`, 높이 `14dp`, 위 `3dp`), 오른쪽은 공휴일·절기(`tvRight1`, `16dp`)와 메모(`tvRight2`, `14dp`) 두 줄입니다. 루트 `minHeight` `36dp`·`padding 0dp`.
- `WidgetRow` — **A안 배치**: 공휴일·절기가 있으면 1행=공휴일·절기 / 2행=`· 메모`, 없으면 **짧은 메모 1건(12자 이하)은 2행**에(1행은 비움) 적어 메모 높이가 날마다 흔들리지 않게 하고, 메모가 길거나 여러 건이면 1행·2행 두 줄로 나눠 적습니다(긴 메모 1건은 가운데 가까운 띄어쓰기에서 자름).
- `WidgetUpdater` — `rowHeightDp` 가 **항상 `36dp`**(v1.2.0 의 `2×3` 실측값). `visibleRows`·`listBottomPadDp` 로 목록 영역에 온전히 들어가는 행 수를 세고, 남는 자투리를 `setViewPadding` 으로 목록 아래 여백에 비웁니다(다음 행이 반쯤 걸쳐 잘리지 않음). `2칸`(높이 `250dp` 이하)은 **4행 강행**.
- `widget_info.xml` — `minWidth`/`minResizeWidth`/`minHeight`/`minResizeHeight` `110dp`, `maxResizeWidth` `500dp`, `maxResizeHeight` `800dp`, `resizeMode` 가로·세로, `targetCellWidth 2`·`targetCellHeight 3`(기본 `2×3`).
- `CalendarRepo` — `DAYS_AFTER = 60` · `TOTAL_DAYS = 61`(오늘 ~ 60일 후).
- 이름·설명 — 위젯 이름을 `근무표 2×3` → **`근무표`**, 설명·앱 부제를 `60일(61일)`·`2×2 ~ 4×7` 로 갱신.

**v1.2.0** — **2행을 좌우로 나누고, 공휴일·절기·기념일·풍속을 앱에 내장했습니다.**

- `assets/special_days.json`(3,933건) 신규 — 24절기·기념일 8개·세시풍속 7개 `CalendarRepo` 가 `holidays.json` 과 같이 읽습니다.
- `CalendarRepo` — 삼성 캘린더 `local.samsungholiday` 3종을 **목록·조회에서 제외**(`isSamsungHoliday`), 기본 선택은 구글 기본 캘린더.
  `DayData` 가 `holidayNames`(빨강) · `specials`(노랑) · `memos`(회색)로 나뉘고, 한 날의 중복 키를 셋이 함께 씁니다.
  캘린더에 적어 둔 이름이 내장 표와 겹치면(`·성탄절`, `대체공휴일`) **내장 표 하나만** 남깁니다.
- `WidgetRow` — 2행 왼쪽 칸은 `SpannableString` 으로 공휴일(빨강)·절기(노랑) 색을 항목별로 넣고, 메모 칸은 `· ` 로 시작합니다.
  메모가 있는 날은 절기가 없어도 왼쪽 칸(`63dp`)을 비워 둔 채 보여 메모 점의 시작선을 모든 행에서 같게 맞춥니다.
- `item_widget_day.xml` — 2행을 높이 `14dp` 수평 `LinearLayout` 으로: `tvSpecialWide`(weight 1) / `tvSpecialNarrow`(63dp) + `mm`(weight 1).
- `values`·`values-night/colors.xml` — `special_amber` 추가(라이트 `#D97706`, 다크 `#F5C542`).

**v1.1.9** — **메모 위 여백을 `3dp` 로 1dp 더 띄우고, 날짜 사이에 구분선을 넣었습니다.**

- `item_widget_day.xml` — 메모 줄(`mm`)의 `layout_marginTop` 을 `2dp` → **`3dp`**.
- `widget_shift.xml` — 목록(`widgetList`)에 `divider="@color/divider"` · `dividerHeight="1dp"`(라이트 `#E5E7EB` · 다크 `#0EFFFFFF`).
- `WidgetUpdater` — 구분선 6개분 **`6dp`** 를 목록 영역에서 먼저 빼고 7로 나눕니다(`(위젯 높이 − 69 − 6) ÷ 7`).
  2×3 실측 기준 행 높이는 `42dp` → **`41dp`** 로 1dp 줄고, 그만큼 구분선이 들어가 **7행은 그대로 한 화면**입니다.
  행 내용 높이는 `1행 + 3dp + 14dp`(≈`35.75dp`)라 `41dp` 안에 위·아래 `2.6dp` 씩 여유가 남아 메모가 잘리지 않습니다.
- 행 높이 하한·미리보기 기본값을 `34dp`·`35dp` → **`36dp`** 로 올렸습니다(내용 `35.75dp` 가 잘리지 않는 값).

**v1.1.8** — **1행(`날짜 | 근무명`)과 2행(메모) 사이를 `2dp` 띄웠습니다.** 두 줄이 바로 닿아 답답해 보이던 것을
행 안의 남는 여백에서 `2dp` 만 옮겨 쓴 것이라, 글씨 크기·행 높이·1행 위치 통일(v1.1.7)은 그대로입니다.

- `item_widget_day.xml` — 메모 줄(`mm`)에 `layout_marginTop="2dp"` 추가(기존 `layout_marginStart="4dp"`·높이 `14dp` 고정·`INVISIBLE` 은 그대로).
- 행 내용 높이는 `1행 + 2dp + 14dp`(≈`34.75dp`), 행 높이 `42dp`(2×3 실측)에서 위 `3.6dp`·아래 `3.6dp` 여유라 메모가 잘리지 않습니다.

**v1.1.7** — **메모 유무와 상관없이 모든 행의 `날짜 | 근무명`(1행) 세로 위치를 같게 맞췄습니다.**
메모가 없는 날은 2행을 `GONE` 으로 감춰 행 내용이 1행뿐이었고(그래서 그 행만 1행이 아래로 내려앉았고),
메모가 있는 날은 `1행+메모` 를 합쳐 세로 가운데에 놓여 1행이 위로 올라갔습니다 — `17`→`18(금)`→`19` 줄 간격이 4.7dp 어긋났습니다.

- `item_widget_day.xml` — 2행(`mm`) 높이를 `wrap_content` → **`14dp` 고정**.
- `WidgetRow` — 메모가 없는 날은 `GONE` → **`INVISIBLE`**. 자리(`14dp`)만 남기고 그리지 않습니다.
- 그래서 모든 행의 내용 높이가 `1행 + 14dp`(≈`32.75dp`)로 같고, 행 높이 `42dp`(2×3 실측)의 세로 가운데에 놓여
  1행 윗선이 모든 행에서 `4.6dp` 로 일치합니다. 메모 두 줄도 아래로 잘리지 않고(아래 여유 `9.3dp`), 2행 자리를 늘 두므로
  메모가 있는 날의 행 높이도 다른 날과 같습니다. 행 높이 계산·오늘 강조 바탕·글씨 크기는 그대로입니다.

**v1.1.6** — **오늘(목록 1번) 행을 둥근 바탕으로 뚜렷하게 강조합니다.** v1.1.5 까지는 다크에서 5% 파랑 바탕에 왼쪽 `2dp` 선을
덧붙였는데, 바탕이 너무 옅어 오늘이 눈에 잘 들어오지 않았습니다. 시안 1안에서 **테두리와 왼쪽 선을 뺀** 최종안 그대로,
행 전체의 둥근 바탕 하나로만 강조합니다.

- `values-night/colors.xml` — `row_today_bg` `#0D7BAAFF`(5%) → **`#2E448AFF`**(rgba(68,138,255, 0.18)).
- `values/colors.xml` — `row_today_bg` `#E9F7EF` → **`#DCFCE7`**(시안 값 그대로).
- `drawable/bg_row_today.xml` — 모서리 `7dp` → **`8dp`**. `solid` 한 겹뿐이고 **stroke·shadow 없음**.
- `item_widget_day.xml` — 오늘만 보이던 왼쪽 `2dp` 선 뷰(`tline`)를 **없앴습니다**. 그 `2dp` 는 날짜칸 `paddingStart` `2dp → 4dp` 로 옮겨,
  날짜 글씨 시작선(위젯 왼쪽 끝 `12dp`)은 v1.0.6 이후와 똑같습니다. 근무 색 표식 막대(`bar`, `2×14dp`)는 그대로입니다.
- `WidgetRow` — 오늘 행은 `@drawable/bg_row_today`, 나머지 날은 투명(`bg_row_plain`). `tline` 가시성 지정을 지웠습니다.
- 쓰이지 않게 된 `row_today_line` 색은 두 `colors.xml` 에서 지웠습니다.

**v1.1.5** — **머리말 제목을 `근무표` 로 고정하고, 목록 1번(오늘)에 달·일을 함께 적습니다.**
머리말이 `12월` 이라 오늘이 며칠인지가 목록 1번에서 바로 읽히지 않았습니다. 이제 머리말은 `근무표`,
목록 1번은 `12.13(일)` 처럼 `M.D(요일)` 로 나옵니다(1일 행의 `1.1(금)` 규칙과 같습니다).

- `WidgetUpdater` — `R.id.hdrMonth` 에 `"${today.monthValue}월"` 대신 `@string/widget_title`(`근무표`)을 넣습니다.
  머리말 높이(`minHeight 24dp`)·글씨 크기(`17.5sp`)·잔여 연차 줄은 그대로입니다.
- `WidgetRow` — 날짜 숫자를 `1일 → M.D`, `오늘(isToday) → M.D`, 그 밖 → `D` 로 고릅니다.
  오늘은 늘 인덱스 `0`(`CalendarRepo.TODAY_INDEX`)이라 `position == 0` 과 `isToday` 가 같은 날입니다.
- `item_widget_day.xml` — 날짜칸 `54dp → 60dp`. `12.13(일)`(`12.13` `16sp` + `(일)` `12.5sp`, 여덟 글자)이
  `maxLines="1"` 한 줄에서 잘리지 않고, 다음 달 1일 `10.1(토)` 도 6dp 여유가 생겼습니다. 근무명 칸(`wk`, `weight=1`)은 그대로입니다.
- `widget_shift.xml` — `hdrMonth` 기본 텍스트도 `@string/widget_title`(`근무표`)로 바꿨습니다(미리보기용).

**v1.1.4** — **목록 범위를 `오늘 ~ 30일 후`(총 31일)로 바꿔, 오늘이 늘 목록 1번에 오게 했습니다.**
삼성 One UI 런처는 위젯의 `ListView` 를 **늘 인덱스 0** 에서 엽니다. v1.1.3 까지는 오늘이 인덱스 30 이라
"목록을 연 뒤에 오늘로 스크롤을 옮기는" 지연 보정이 필요했고, 조회·바인딩 타이밍에 따라 맨 위(30일 전)에서 시작하는 일이 남아 있었습니다.
오늘을 **인덱스 0** 으로 옮기면 어떤 타이밍에 열려도 **오늘이 1번**입니다.

- `CalendarRepo` — `DAYS_BEFORE = 0` · `DAYS_AFTER = 30` · `TOTAL_DAYS = 31` · `TODAY_INDEX = 0`.
  목록은 **오늘 ~ 30일 후**이고 지난 날짜는 목록에 없습니다(잔여 연차 계산은 그대로 주기 전체를 캘린더에서 읽습니다).
- `WidgetUpdater` — 지연 스크롤 장치(`markScrollToToday`·`consumeScrollToToday`·`scheduleScrollOnly`·
  `applyScrollToToday`·`partiallyUpdateAppWidget`·핸들러 예약)를 **모두 삭제**했습니다. 그리는 경로에는 `setScrollPosition(0)` 만 남습니다.
- `WidgetUpdater.updateAll(context, spinning, resetScroll)` — `resetScroll = true` 일 때만 `refreshNonce` 를 올려
  목록 인텐트(data URI)가 달라지게 합니다. `ShiftWidgetProvider` 는 `↻` 가 끝난 그리기에서만 이 값을 켭니다.
- `ShiftWidgetService` — `onDataSetChanged()` 는 **데이터를 읽기만** 합니다(v1.1.2 규칙 유지). 목록은 31행(`getCount()`).
- 행 높이(한 화면 7행 · 세로는 `MAX_HEIGHT` 기준) · `FrameLayout(clipChildren)` 로 푸터 겹침 방지 · 내장 공휴일 · 라이트/다크는 v1.1.3 그대로입니다.

**v1.1.3** — **위젯 기본 위치를 오늘(1번)로 확실히 잡습니다.**
v1.1.2 는 루프를 멈췄지만, 갱신 직후 **고정 350ms** 뒤에 `setScrollPosition(30)` 을 담은 부분 갱신을 보냈습니다.
첫 로드에서 `CalendarContract` 61일 조회가 350ms 보다 늦게 끝나거나 `ListView` 가 아직 61행을 바인딩하기 전에 실행되면
위치가 먹지 않고 **맨 위(30일 전, 지난달 13일 = 인덱스 0)** 에서 시작했습니다.

- `WidgetUpdater.updateAll()` 은 이제 **`markScrollToToday(id)` 로 표시만** 하고 목록 데이터를 새로 읽게 합니다.
- `ShiftWidgetFactory.onDataSetChanged()` 는 `load()` 가 **끝난 직후** `consumeScrollToToday(appWidgetId)` 가 true 일 때만
  `scheduleScrollOnly(context, appWidgetId)` 를 부릅니다 → 스크롤은 **데이터가 다 들어온 뒤**에만 실행됩니다.
  표시는 위젯마다 **한 번만** 소비되므로 같은 로드에서 두 번 잡지 않습니다.
- `scheduleScrollOnly()` 는 `setScrollPosition` 만 담은 부분 갱신을 **150ms · 500ms 두 번** 예약합니다(행 바인딩이 늦는 기기 대비).
  `setRemoteAdapter` 가 없어 `onDataSetChanged()` 가 다시 불릴 수 없고, 예약은 이 두 번이 전부라 **무한 루프가 원천 차단**됩니다.
- 목록 인텐트의 data URI 에 위젯 id 를 넣어, 크기가 같은 위젯 두 장이 어댑터를 나눠 쓰지 않게 했습니다.
- **8번째 행이 푸터 위로 겹치던 문제** — 루트의 `clipChildren="false"` 때문에 목록 밑동이 푸터 위로 삐져나와 그려졌습니다.
  `widget_shift.xml` 에서 `ListView` 를 `clipChildren`·`clipToPadding` 이 `true` 인 `FrameLayout`(`layout_weight="1"`, `marginTop="1dp"`)으로 감싸 막았습니다.
- **2×3 인데 8행이 들어가던 문제** — 위젯 높이를 `OPTION_APPWIDGET_MIN_HEIGHT` 로만 읽어 실제보다 작게 잡혔습니다.
  세로 모드에서는 `OPTION_APPWIDGET_MAX_HEIGHT`, 가로 모드에서는 `MIN_HEIGHT` 를 쓰고, 행 높이의 소수점 아래를 버려 **한 화면에 정확히 7행**이 차도록 했습니다
  (`CHROME_DP` 69dp = 위 여백 8 + 머리말 24 + 구분선 1 + 목록 위 1 + 꼬리말 29 + 아래 여백 6).
- 행 높이(한 화면 7행) · 내장 공휴일 · 라이트/다크 · 61일 목록은 v1.1.2 와 같습니다.

**v1.1.2** — **무한 새로고침 루프를 고쳤습니다.**
v1.1.1 은 목록 데이터를 읽은 직후(`ShiftWidgetFactory.onDataSetChanged()`) 350ms 뒤에 `WidgetUpdater.updateAll()` 을 한 번 더 불렀는데,
그 함수가 `setRemoteAdapter` 가 담긴 `updateAppWidget()` 을 적용해서 **삼성 One UI 런처가 `onDataSetChanged()` 를 다시 실행**했고,
350ms 뒤 또 그리기 → 또 다시 읽기 → … 로 **끝없이 새로고침되는 루프**가 돌았습니다.

- `onDataSetChanged()` 는 이제 **목록 데이터를 읽기만** 합니다. 위젯을 다시 그리지도, 지연 호출을 걸지도 않습니다.
- 오늘 위치 복귀는 **`setScrollPosition` 만 담은 `RemoteViews` 의 부분 갱신**(`partiallyUpdateAppWidget`)으로 처리합니다.
  `setRemoteAdapter` 가 없으므로 목록(어댑터)은 그대로이고, 런처가 데이터를 다시 읽을 일이 없어 몇 번을 다시 잡아도 루프가 생기지 않습니다.
  예약은 위젯마다 하나만 두고(새 예약이 오면 이전 예약 취소) 스스로를 다시 예약하지 않습니다.
- 그리는 순서는 v1.1.0 과 같습니다 — `updateAppWidget`(`setRemoteAdapter` + `setScrollPosition`) → `notifyAppWidgetViewDataChanged` → 350ms 뒤 위치만 재조정.
- 행 높이(`row_height_dp`, 한 화면 7행) · 내장 공휴일 · 라이트/다크는 v1.1.1 그대로입니다.

**v1.1.1** — 네 가지를 함께 넣었습니다.
① **한 화면 7일** — 상하 패딩을 없애고 메모가 없는 날은 2행을 `GONE` 으로 감춘 뒤, 행 높이를 `(위젯 높이 − 69dp) ÷ 7` 로 계산해
`RemoteViews.setViewLayoutHeight` 로 넣어 **위젯 크기와 상관없이 7행이 화면을 꼭 채우게** 했습니다(Android 12+). v1.0.9 의 7일 표와 같은 인상입니다.
② **오늘 1번 복귀** — 처음 그릴 때·모든 갱신·`↻` 가 끝날 때 `setScrollPosition(…, 30)` 을 넣고, 목록 데이터를 읽은 직후 350ms 뒤에 위치를 한 번 더 잡아
**새로고침하면 늘 오늘이 목록 1번**으로 돌아옵니다. (이 350ms 재조정이 v1.1.1 에서 무한 루프를 일으켜 v1.1.2 에서 `setScrollPosition` 만 담은 부분 갱신으로 바뀌었습니다.)
③ **공휴일 내장** — `assets/holidays.json`(2000~2100년 2,037건, 2026-04-30 개정 반영)을 `CalendarRepo` 가 읽어, 삼성 `공휴일` 캘린더 없이도
공휴일을 빨간 날로 그리고 이름을 메모로 답니다. 구글·삼성 캘린더와 겹치면 `·`와 공백을 뺀 키로 비교해 1건만 남깁니다.
④ **라이트/다크 자동** — 색을 `res/values/colors.xml`(라이트) · `res/values-night/colors.xml`(다크)로 나누고, 레이아웃·drawable·Kotlin 이 모두 같은 `@color` 이름을 씁니다.
시스템이 다크 모드면 v1.1.0 의 `#14181D` 톤, 라이트 모드면 `#FFFFFF` 카드 · `#F3F5F7` 바탕 · `#111827` 먹색 글씨 · `#16A34A` 초록 포인트로 그립니다.

**v1.1.0** — 위젯 가운데 표를 `ListView`(`RemoteViewsService` + `RemoteViewsFactory`)로 바꿔 **오늘 기준 30일 전 ~ 30일 후(61일)** 를 위아래로 넘겨 보게 했습니다.
`CalendarRepo` 는 61일치를 한 번에 읽고(`ShiftWidgetFactory.onDataSetChanged()`), `ShiftWidgetService` 가 행마다 `item_widget_day.xml` 로 그립니다.
행 모양·색·2행 메모 규칙은 v1.0.9 와 같고, 오늘 행 하이라이트도 그대로입니다. 머리말·꼬리말은 목록 밖에 고정이며,
위젯을 새로 그릴 때 `RemoteViews.setScrollPosition(…, 30)` 으로 **오늘이 보이는 자리**로 돌아옵니다(Android 12+).
`↻` 는 회전하는 650ms 동안 목록을 건드리지 않아 보던 자리가 그대로 있고, 끝나면 오늘 위치에서 새로 읽습니다.

**v1.0.9** — 같은 기념일이 두 번 뜨던 문제를 고쳤습니다. 공휴일 캘린더의 `어린이날`과 법정기념일 캘린더의 `어린이 날`처럼
**띄어쓰기만 다른 메모**는 같은 날 한 건으로 합쳐, 먼저 읽힌 표기 하나만 보여 줍니다
(`CalendarRepo` 메모 비교를 `제목` → “공백을 모두 뺀 제목”). 2026-05-05는 이제 `· 어린이날 · 입하` 두 건입니다.

**v1.0.6 · v1.0.7 · v1.0.8** — 상·하단 줄의 좌우 여백을 7일 일정표와 같은 선에 맞추고, 2행 메모를 왼쪽 끝까지 넓혀 **가운데 정렬**했습니다
(v1.0.7은 메모 정렬만 가운데로 바꾼 판, v1.0.8은 ⚙️ 터치 영역이 잘리지 않게 푸터 줄을 넓힌 판입니다).
`12월`·`잔여 연차 9일`·`13(일)`·`11:24 기준` 의 글씨 시작선이 모두 **위젯 왼쪽 끝에서 `12dp`**
(root `padding 8dp` + 줄 `paddingStart 4dp`, 날짜 글씨는 `tline 2dp` + 날짜칸 `paddingStart 2dp` — v1.1.6 에서 `tline` 을 없애고
날짜칸 `paddingStart 4dp` 로 옮겼습니다. 시작선 `12dp` 는 그대로입니다),
오른쪽은 `잔여 연차`·메모·`⚙️` 보이는 아이콘의 오른쪽 끝이 모두 **위젯 오른쪽 끝에서 `8dp`** 로 맞습니다
(`⚙️` 는 터치 영역 `26dp`·패딩 `5dp` 를 유지한 채 푸터 줄을 `marginEnd="-5dp"` 로 5dp 넓혀 맞췄습니다 —
아이콘만 밀면 터치 영역 5dp 가 줄 밖으로 나가 눌리지 않아, 줄 전체를 넓히는 쪽으로 했습니다).
2행 메모는 `marginStart 4dp` + `gravity="center_horizontal"` 로 바꿔, 짧은 메모는 가운데에 놓이고
2~3건으로 길어지면 `13(일)` 시작선부터 오른쪽 끝까지 한 줄 전체를 씁니다(`maxLines="1"`·`ellipsize="end"` 유지).
설정 화면의 **`입사일` 카드와 `연차` 카드를 `입사일 · 연차` 한 장으로 합쳤고**(구분선 아래 한 줄 요약
`2026.09.10 ~ 2027.09.09 · 총 19일 중 10일 사용 · 잔여 9일`), 캘린더 선택 목록은 한글 라벨로 바꿨습니다 —
`구글 기본 캘린더 · me@example.com`, `공휴일 · 삼성 캘린더`(법정기념일·절기와 세시풍속 동일).
계정 이름은 기기에서 읽은 `ACCOUNT_NAME` 만 쓰고 코드에 이메일을 넣지 않습니다.

**v1.0.5** — 하단 우측 `⚙️` 를 눌러도 설정 창이 열리지 않던 문제를 고쳤습니다.
푸터의 `↻`·`⚙️` 아이콘 터치 영역을 `16dp` → `26dp`(패딩 `5dp`, 보이는 아이콘은 `16dp` 그대로)로 넓혀
위젯 우측 하단 둥근 모서리 옆에서도 손가락이 빗나가지 않게 했고, `⚙️` 와 `잔여 연차` 의 설정 열기
`PendingIntent` 요청 코드를 `101`/`102` 로 나눴습니다.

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

- **목록 기본 위치**와 **행 높이 고정**은 `RemoteViews.setScrollPosition`·`setViewLayoutHeight` 로 잡기 때문에 **Android 12(API 31) 이상**에서만 동작합니다.
  Android 11 이하에서는 `setScrollPosition` 이 없어도 **목록 첫 행이 오늘이라 그대로 오늘에서 시작**하고(v1.1.4),
  행 높이는 레이아웃의 `minHeight`·내용 높이를 따릅니다.
- **라이트/다크 자동 전환**은 `@color` 리소스를 런처가 다시 읽어 반영합니다. 일부 런처는 테마가 바뀌어도 위젯을 곧바로 다시 그리지 않을 수 있어,
  `CONFIGURATION_CHANGED` 를 받으면 다시 그리도록 해 두었습니다(안드로이드 8+ 는 이 방송을 매니페스트 리시버로 보내지 않을 수 있습니다).
- 캘린더 변경 알림(`PROVIDER_CHANGED`)은 안드로이드 버전에 따라 앱에 전달되지 않을 수 있습니다.
  그래서 30분 주기 갱신과 `↻` 수동 새로고침을 함께 둡니다.
- **세로 `2칸`(가장 낮은 크기)은 4행까지** 보입니다(v1.2.1). 카드 높이를 `36dp` 로 유지한 채 4행을 넣기 때문에
  마지막 행 아래 1dp 가 잘릴 수 있지만(내용 여유 3dp 안), 글씨가 잘리지는 않습니다.
  위젯이 그보다 더 낮아지면 목록 아래 여백이 0 이 되고 마지막 행이 일부만 보입니다 — `2×2` 를 최소로 보시면 됩니다.
- 카드 높이가 `36dp` 고정이라 **보이는 행 수는 위젯 높이로만** 정해집니다(2칸 4행 · 3칸 7행 · 4칸 10행 · 7칸 19행).
  목록은 61일(오늘 ~ 60일 후)이라 7칸에서도 42일가량이 남아 위아래로 넘겨 봅니다.
- 자정 알람은 `setAndAllowWhileIdle`이라 초 단위 정밀도를 보장하지 않고, 기기가 절전 중이면 몇 분 늦을 수 있습니다.
  그래도 하루가 바뀌는 즉시 다시 그려지고, 30분 주기 갱신이 뒤를 받칩니다.

## 파일

| 경로 | 내용 |
|---|---|
| `app/src/main/java/io/github/metapbl/shiftwidget/ShiftWidgetProvider.kt` | 위젯 리시버(갱신·새로고침·자정) |
| `app/src/main/java/io/github/metapbl/shiftwidget/MidnightScheduler.kt` | 자정 `00:00:05`·`00:01:15` 자동 갱신 알람 |
| `app/src/main/java/io/github/metapbl/shiftwidget/WidgetUpdater.kt` | 위젯 한 장 그리기(머리말·꼬리말·목록 연결), 카드 높이 `36dp` 고정·목록 아래 여백, `setScrollPosition(0)`, `↻` nonce, 연차 요약 (v1.2.1) |
| `app/src/main/java/io/github/metapbl/shiftwidget/ShiftWidgetService.kt` | 61일 목록 `RemoteViewsService`·`RemoteViewsFactory` — `onDataSetChanged()` 는 읽기만 (v1.2.1) |
| `app/src/main/java/io/github/metapbl/shiftwidget/WidgetRow.kt` | 목록 한 행의 날짜·근무(좌)·공휴일/절기와 메모 두 줄(우) 그리기 (v1.2.1 A안) |
| `app/src/main/java/io/github/metapbl/shiftwidget/CalendarRepo.kt` | `CalendarContract` 조회·파싱 · 내장 공휴일·절기 표 · 삼성 캘린더 3종 제외 (v1.2.0) |
| `app/src/main/java/io/github/metapbl/shiftwidget/LeaveCalc.kt` | 연차 계산식 |
| `app/src/main/java/io/github/metapbl/shiftwidget/ShiftCatalog.kt` | 근무 이름·색 |
| `app/src/main/java/io/github/metapbl/shiftwidget/MainActivity.kt` | 설정 화면(캘린더 선택·입사일) |
| `app/src/main/res/layout/widget_shift.xml` | 위젯 레이아웃(머리말 · `ListView`(FrameLayout 로 감쌈) · 꼬리말) |
| `app/src/main/res/layout/item_widget_day.xml` | 목록 한 행 레이아웃(v1.2.1 — A안: 왼쪽 날짜·근무 / 오른쪽 공휴일·절기와 메모 두 줄) |
| `app/src/main/res/drawable/bg_row_today.xml` | 오늘 행 둥근 바탕 — `solid` + `corners 8dp`, 테두리 없음 (v1.1.6) |
| `app/src/main/assets/holidays.json` | 내장 공휴일 표 — 2000~2100년 2,037건 (v1.1.1) |
| `app/src/main/assets/special_days.json` | 내장 24절기·기념일·세시풍속 표 — 2000~2100년 3,933건 (v1.2.0) |
| `app/src/main/res/values/colors.xml` · `values-night/colors.xml` | 라이트/다크 색 (v1.1.1) |
| `app/src/main/res/values/styles.xml` · `values-night/styles.xml` | 라이트/다크 테마 (v1.1.1) |
| `.github/workflows/build-widget-apk.yml` (저장소 루트) | APK 자동 빌드 |
