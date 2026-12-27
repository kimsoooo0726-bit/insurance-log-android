# 보험 영업일지 (InsuranceLog)

**고객님 약속·다시 전화를 까먹지 않기 위한 되새김질 앱** — 할일 · 캘린더 · 고객 상담 관리 ·
내 보험 · 예상 보험금 계산을 한 앱에 합친 **오프라인 안드로이드 단독 앱**입니다.
(`app.insurancelog`, v1.4, `minSdk 29`, `targetSdk 35`, `compileSdk 35`)

## v1.4 변경 사항 (귀여운 글씨체 8종)

1. **글씨체 8종 (완전 오프라인 번들, 전부 OFL)** — `⚙ 설정`의 글씨체 영역을 **2열 미리보기 카드**로 바꿨습니다.
   카드 자체가 자기 글씨체로 그려져(`나눔스퀘어라운드` / `가나다 · 둥근체`처럼) 누르기 전에도 한눈에 비교됩니다.
   - 기존 3종: `round` 나눔스퀘어라운드(기본, Regular/Bold) · `hand` Poor Story · `system` 폰 기본 글꼴
   - v1.4 추가 5종 (Google Fonts OFL 1.1, TTF→WOFF2):
     - `gowun` **고운돋움** (Gowun Dodum) — 감성·단정, WOFF2 445KB, 한글 11,172자 전체
     - `jua` **배민 주아** (Jua) — 동글통통 귀여움, WOFF2 369KB, 한글 2,367자 + 라틴
     - `gamja` **감자꽃** (Gamja Flower) — 몽글몽글 손글씨, WOFF2 908KB, 한글 11,172자 전체
     - `gaegu` **개구체** (Gaegu Regular) — 연필 다이어리 손글씨, WOFF2 291KB, 한글 2,350자 + 라틴
     - `melody` **하이멜로디** (Hi Melody) — 얇고 아기자기한 다이어리 글씨, WOFF2 879KB, 한글 11,172자 전체
   - Jua·Gaegu는 상용 한글 2,350자 남짓만 들어 있어 그 밖의 드문 글자와 `·`, `…`, `—`, `「」` 같은 일부 문장부호는
     글꼴 스택의 다음 순위인 나눔스퀘어라운드로 자연스럽게 대체됩니다(빈 네모 없음).
   - 추가 5종 WOFF2 합계 2.76MB (전체 8종 3.62MB). 라이선스 원문은 `assets/fonts/OFL-*.txt`.
   - 선택 값은 `theme_font`에 영구 저장되고 누르는 즉시 앱 전체에 적용됩니다. 알 수 없는 값이 저장돼 있으면 `round`로 복원합니다.
2. **나머지는 v1.3 그대로** — 물감 배경(`bg_pastel.jpg`), 펄 글라스 카드, 스티커 두들 아이콘 32종, 포인트 컬러 6종 + 직접 고르기, 배경 3종, 5개 탭, `ins_index` 저장 안전장치, 권한 0개(완전 오프라인).

## v1.3 변경 사항 (물감 배경 · 글라스 카드 · 글씨체 · 스티커 아이콘)

1. **물감 배경 + 펄 화이트 글라스 카드** — 누런 크림바탕(`#FFF8E7`)을 완전히 없앴습니다.
   - 기본 배경은 몽글몽글한 파스텔 물감 사진(`app/src/main/assets/bg_pastel.jpg`, 1080×1920, JPEG q86, 개인정보 0)입니다. 워터마크가 있던 모서리는 살짝 확대해 잘라냈습니다.
   - 그 위에 카드·되새김질 항목·빈 상태·상단 바·하단 탭·설정 시트를 **반투명 펄 화이트 글라스**(`rgba(255,255,255,0.82)` 근처 + `backdrop-filter: blur(14px)` + `1px solid rgba(255,255,255,0.9)`)로 올렸습니다.
   - 글씨는 쿨 슬레이트(`#273047`), 보조 글씨는 `#596582`, 카드 그림자는 푸른 회색 계열로 바꿨습니다.
   - `⚙ 설정`의 **배경 선택**: `물감 배경`(기본) / `깔끔 화이트`(쿨 화이트 `#F2F6FC`) / `다크`(슬레이트 블루 `#151C2C`·카드 `#222C42`). 시스템 다크 모드 설정과 무관하게 고른 배경을 유지합니다.
   - `theme_ver = v13`으로 한 번 올려, v1.2까지 남아 있던 밀크 핑크·따뜻한 색 설정(`theme_accent`, `theme_mode`)을 비우고 새 물감 배경 + 베이비블루 글라스 테마가 바로 적용됩니다.
2. **포인트 컬러 6종 개편** — 물감 배경과 어울리는 맑은 색으로 바꿨습니다: 베이비블루 `#7CB3F0`(기본) · 블러시핑크 `#F2A7BE` · 라일락 `#B79CE3` · 프레시민트 `#73C99E` · 코랄 `#EE857D` · 버터 `#F2C96B` + `<input type="color">` 직접 고르기. 대비(WCAG 상대휘도)를 계산해 글자색을 자동 조정합니다.
   - 유형 색도 함께 변경: 전화=프레시그린, 약속=소프트핑크, 카톡=버터, 메모=스카이블루.
3. **글씨체 3종 (완전 오프라인 번들 폰트)** — `app/src/main/assets/fonts/`에 OFL 한글 폰트를 넣고 `⚙ 설정`에서 골라 즉시 적용합니다.
   - `둥근체`(기본) — **나눔스퀘어라운드**(NanumSquareRound Regular/Bold, NAVER, OFL 1.1, WOFF2 478KB, 한글 11,172자).
   - `손글씨` — **Poor Story**(YoonDesign, OFL 1.1, TTF→WOFF2 420KB, 한글 11,172자).
   - `시스템` — 폰 기본 글꼴.
   - 선택 값은 `theme_font`(`round`/`hand`/`system`)로 저장되고, 설정 시트의 글씨체 미리보기 상자가 즉시 바뀝니다.
4. **두꺼운 라인 스티커 아이콘으로 전면 재작화** — 얇고 흐릿한 갈색 선(`#5C5044`, 1.8px)을 없애고, **도톰한 검정 잉크 외곽선(`#1E1E22`, stroke 2.4~2.9, round cap/join) + 맑은 파스텔/팝 단색 채움**(스카이블루 `#7CB3F0`, 버터 `#F8C967`, 코랄 `#EB6361`, 프레시그린 `#6EC97F`, 소프트핑크 `#F5A6BC`, 라일락 `#BFA8EC`, 순백 `#FFFFFF`)의 스티커 두들 스타일로 32개 심볼을 모두 다시 그렸습니다.
   - 하단 탭 5개(오늘·캘린더·고객·할일·내 보험), 상단(백업·설정), 원탭 기록 유형(전화·약속·카톡·메모), 되새김질·빈 상태·통계·설정 아이콘 전부.
   - 안드로이드 런처 아이콘(`ic_launcher.xml`)도 물감 블롭 배경 + 도톰한 잉크 외곽선 수첩·분홍 하트로 새로 그렸습니다.
5. **WebView 자산 로딩 방식 개선 (여전히 완전 오프라인)** — `file:///android_asset` 대신 앱 안의 가상 주소(`https://appassets.androidplatform.net/assets/...`)를 `shouldInterceptRequest`로 직접 돌려줍니다(androidx 없이 같은 방식 구현). 같은 출처가 되어 번들 글꼴·배경 사진이 WebView의 `file://` CORS 제한에 걸리지 않습니다. `INTERNET` 권한은 여전히 0개입니다.
6. **기능·저장 구조 유지** — 탭 순서(`오늘 → 캘린더 → 고객 → 할일 → 내 보험`)와 기능, `ins_index` 이중 저장, JSON 백업/복원, `CrashLog`, `WindowInsets`, 뒤로가기 그대로.

## v1.2 변경 사항 (밀크 파스텔 · 손그림 두들 아이콘)

1. **색감 전면 개편** — 칙칙한 코랄·짙은 갈색을 없애고, 재그·camrawing 색표의 맑은 밀크 파스텔로 바꿨습니다.
   - 바탕 `#FFF8E7` (뽀송한 크림버터), 카드 `#FFFDF9` + 따뜻한 1.5px 테두리 `#EFE4D1`, 본문 `#53473C` (부드러운 코코아 차콜).
   - 기본 테마 `밀크 핑크`(`#F2C6D3`). 상단 설정 프리셋 6종: 밀크 핑크 · 밀크 민트(`#B8E0D2`) · 베이비 블루(`#BFE0EE`) · 라일락(`#CFC0DC`) · 버터 레몬(`#FFF394`) · 밀크 피치(`#FFC8A8`).
   - 모든 프리셋은 **파스텔 면 + 코코아 손그림 선(`#5C5044`) + 충분한 대비의 글씨**로 처리하고, 대비 계산으로 글자색을 자동 조정합니다.
   - `theme_ver = v12`로 한 번 올려, v1.1까지 `theme_accent`에 박혀 있던 칙칙한 코랄을 비우고 새 기본 테마가 바로 보이게 했습니다.
2. **손그림 두들 아이콘으로 전면 교체** — 이모지(병아리 포함)를 모두 없애고, 코코아 선(`#5C5044`, stroke 1.8, round cap/join) + 밀크 파스텔 채움의 인라인 SVG 아이콘으로 바꿨습니다.
   - 하단 탭 5개(오늘·캘린더·고객·할일·내 보험), 상단(백업·설정), 원탭 기록 유형(전화·약속·카톡·메모), 빈 상태·되새김질·통계 아이콘 전부.
   - 안드로이드 런처 아이콘(`ic_launcher.xml`)도 크림버터 바탕 + 수첩·하트 손그림 두들로 새로 그렸습니다.
3. **기능·구조·저장 키는 v1.1 그대로** — 탭 순서, 되새김질, 원탭 기록, 고객 연결, `ins_index` 이중 저장, JSON 백업/복원, `CrashLog`, `WindowInsets`, 뒤로가기, 무권한(권한 0개).

## v1.1 변경 사항 (아기자기 개편)

1. **첫 화면 0 버그 수정** — v1.0에서 첫 실행 시 `0건 할일 / 0% · 0원 · 0건`으로 보이던 문제를 막도록 저장소 계층을 다시 짰습니다.
   - 시작할 때 저장소를 스스로 점검(쓰기→읽기 확인)하고, `AndroidStore`(SharedPreferences) → `localStorage` → 메모리 순서로 안전하게 고릅니다.
   - 모든 값을 메모리 캐시에 올려 읽고, 데이터 키 목록은 `ins_index` 인덱스에도 함께 기록해 `keys()` 열거가 막혀도 항목을 빠뜨리지 않습니다.
   - `seed_v11_done` 표시로 "명단만 있고 데이터가 비어 버린" v1.0 상태도 첫 실행 때 복구합니다.
   - 기존 v1.0 저장 키(`todo_*`, `cr_c_*`, `ins_pol_*`, `ins_log_*`, `theme_accent`, `theme_mode`)를 그대로 호환합니다.
2. **디자인 개편** — 짙은 남색 히어로 카드를 없애고, 따뜻한 크림·아이보리 바탕의 파스텔 감성(둥근 모서리 24px, 부드러운 그림자)으로 바꿨습니다. (v1.2에서 밀크 파스텔 + 손그림 두들 아이콘으로 한 번 더 다듬음)
   - 상단 설정: 프리셋 6종 + `<input type="color">` 직접 고르기 + 시스템/라이트/다크 모드.
     선택은 즉시 `theme_accent`/`theme_mode`로 저장되고, 대비(WCAG 상대휘도)를 계산해 글자색을 자동 조정합니다.
   - 하단 탭 바: 선택된 탭은 **파스텔 알약 배경 + 대비 4.5:1 이상의 진한 포인트 글씨**로 또렷하게 보입니다.
3. **탭 순서·정보 구조 재설계** — 고객 약속·전화 되새김질이 1순위.
   1. **오늘(홈)** — 내 보험 숫자·버튼 없음. `오늘 약속 N건 · 다시 전화 N명 · 다가오는 일정 N건` 요약,
      원탭 기록(전화 / 약속 / 카톡 / 메모 + 오늘·내일 퀵 버튼 + 한 줄 메모),
      **되새김질**(놓친 약속·전화 / 오늘 전화를 맨 위에 크게, 원탭 완료), 다가오는 일정(3일 내).
   2. **캘린더** — 월간 달력 + 유형별 색 점(전화·약속·카톡·메모), 날짜 탭 시 목록·빠른 추가.
   3. **고객** — 단계 칩 원탭 순환, 검색, 추가·수정·삭제, 마지막 연락일,
      카드에서 바로 **전화 할일 추가(원탭)** · **약속 잡기(시트)**.
   4. **할일** — 전체 / 미완료 / 완료 / 유형별 필터.
   5. **내 보험(맨 마지막)** — `요약`(정액 보장·월 보험료·주의 기간 + 담보 요약) / `보험별` / `보험금`(계산기·지급 기록) / `백업` 서브 탭.

## 구성

- `app/src/main/java/app/insurancelog/MainActivity.kt` — WebView 한 장을 띄우고 상태바·내비게이션 바·키보드 여백(WindowInsets)을 잡아 주는 Activity. `onCreate` 전체를 `runCatching`으로 보호하고, 실패하면 오류 내용을 텍스트로 보여 줍니다. v1.3부터 asset을 가상 https 주소로 직접 돌려줍니다.
- `app/src/main/java/app/insurancelog/AndroidStore.kt` — `@JavascriptInterface` 브리지. `SharedPreferences("ins_log_store")`에 할일·고객·보험·지급기록·테마 설정을 저장합니다. (`ping`, `getAllJson`, `keys`, `setItem` 성공 여부 반환)
- `app/src/main/java/app/insurancelog/CrashLog.kt` — 마지막 크래시 기록.
- `app/src/main/assets/index.html` — 모든 HTML/CSS/JS·SVG 아이콘 스프라이트가 인라인으로 들어 있는 화면 (외부 CDN·스크립트 없음).
- `app/src/main/assets/bg_pastel.jpg` — 물감 배경 사진(1080×1920, q86, 195KB).
- `app/src/main/assets/fonts/` — 번들 글씨체: `NanumSquareRoundR.woff2`, `NanumSquareRoundB.woff2`, `PoorStory-Regular.woff2`, `GowunDodum-Regular.woff2`, `Jua-Regular.woff2`, `GamjaFlower-Regular.woff2`, `Gaegu-Regular.woff2`, `HiMelody-Regular.woff2` + 라이선스 `OFL-NanumSquareRound.txt`, `OFL-PoorStory.txt`, `OFL-GowunDodum.txt`, `OFL-Jua.txt`, `OFL-GamjaFlower.txt`, `OFL-Gaegu.txt`, `OFL-HiMelody.txt`.
- `MainActivity`는 `https://appassets.androidplatform.net/assets/...` 요청을 `shouldInterceptRequest`로 assets 파일로 직접 응답합니다(네트워크 연결 없음).

## 첫 실행 예시 데이터

첫 실행 시 할일 6건(오늘 약속·오늘 전화·어제 놓친 전화·모레 약속 등) · 고객 2명 · 예시 보험 3건이
**일반 예시 문구**(예: `예시 고객`, `예시 · 실손의료보험`)로 들어갑니다. 실제 고객 정보는 들어 있지 않으며,
오늘 탭 아래 **「예시 지우기」** 또는 내 보험 탭의 **「예시 비우기」**로 한 번에 지울 수 있습니다.

## 권한 · 개인정보

- **권한 없음** — `INTERNET` 권한이 없어 완전 오프라인으로 동작합니다. 고객 이름·상담 메모·보험 정보는 기기 안 `SharedPreferences`에만 저장됩니다.
- `android:allowBackup="false"` — 클라우드 백업으로 데이터가 나가지 않습니다.
- 기기 이전 전에는 `내 보험 → 백업` 탭의 **JSON 내보내기**로 백업해 두세요.

## 빌드

GitHub Actions에서 빌드합니다. (`.github/workflows/build.yml` — `main` 푸시 시 자동 실행)

- JDK 17 (temurin), Gradle 8.9, `gradle assembleDebug --no-daemon --stacktrace`
- 아티팩트: `InsuranceLog-debug-apk` (`app/build/outputs/apk/debug/app-debug.apk`, 보관 30일)

> Actions는 실행마다 새 디버그 키스토어로 서명하므로, 새 버전을 설치할 때는 기존 앱을 먼저 삭제해야 할 수 있습니다.
