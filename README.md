# 보험 영업일지 (InsuranceLog)

할일 · 캘린더 · 고객 상담 관리 · 내 보험 · 예상 보험금 계산을 한 앱에 합친 **오프라인 안드로이드 단독 앱**입니다.
(`app.insurancelog`, v1.0, `minSdk 29`, `targetSdk 35`, `compileSdk 35`)

## 구성

- `app/src/main/java/app/insurancelog/MainActivity.kt` — WebView 한 장을 띄우고 상태바·내비게이션 바·키보드 여백(WindowInsets)을 잡아 주는 Activity. `onCreate` 전체를 `runCatching`으로 보호하고, 실패하면 오류 내용을 텍스트로 보여 줍니다.
- `app/src/main/java/app/insurancelog/AndroidStore.kt` — `@JavascriptInterface` 브리지. `SharedPreferences("ins_log_store")`에 할일·고객·보험·지급기록·테마 설정을 저장합니다.
- `app/src/main/java/app/insurancelog/CrashLog.kt` — 마지막 크래시 기록.
- `app/src/main/assets/index.html` — 모든 HTML/CSS/JS가 인라인으로 들어 있는 화면 (외부 CDN·폰트·스크립트 없음).

## 화면

1. **할일** — 추가·체크·삭제·구분 필터(진행 중/연락/약속/메모/완료), 히어로 요약
2. **캘린더** — 월간 그리드 + 점 표시, 날짜를 누르면 그날 일정 보기·추가
3. **고객관리** — 검색, 상태 칩 원탭 순환(상담 예정 → 설계 진행 → 보완 필요 → 계약 완료), 추가·수정·삭제
4. **내 보험** — 담보 요약 / 보험별 보기, 보험·담보 추가·수정·삭제
5. **보험금** — 간편 예상 보험금 계산기, 지급 기록 저장, JSON 백업·복원

상단 헤더의 **설정**에서 포인트 컬러(프리셋 6종 + 직접 고르기)와 화면 모드(시스템/라이트/다크)를 바꿀 수 있고,
선택은 즉시 저장되어 앱을 껐다 켜도 유지됩니다. 버튼 글씨는 색 대비를 계산해 흰색/어두운색으로 자동 선택됩니다.

## 첫 실행 예시 데이터

첫 실행 시 할일 4건 · 고객 2명 · 예시 보험 3건이 **일반 예시 문구**(예: `예시 고객`, `예시 · 실손의료보험`)로 들어갑니다. 실제 고객 정보는 들어 있지 않으며, 언제든 수정·삭제하고 내 내용으로 바꿔 쓰면 됩니다.

## 권한 · 개인정보

- **권한 없음** — `INTERNET` 권한이 없어 완전 오프라인으로 동작합니다. 고객 이름·상담 메모·보험 정보는 기기 안 `SharedPreferences`에만 저장됩니다.
- `android:allowBackup="false"` — 클라우드 백업으로 데이터가 나가지 않습니다.
- 기기 이전 전에는 `보험금` 탭의 **JSON 내보내기**로 백업해 두세요.

## 빌드

GitHub Actions에서 빌드합니다. `.github/workflows/build.yml`은 GitHub 웹에서 직접 커밋해야 하며(토큰에 workflows 권한 없음),
붙여넣을 내용은 `insurance-log-build-workflow.yml`과 같습니다.

- JDK 17 (temurin), Gradle 8.9, `gradle assembleDebug --no-daemon --stacktrace`
- 아티팩트: `InsuranceLog-debug-apk` (`app/build/outputs/apk/debug/app-debug.apk`, 보관 30일)

> Actions는 실행마다 새 디버그 키스토어로 서명하므로, 새 버전을 설치할 때는 기존 앱을 먼저 삭제해야 할 수 있습니다.
