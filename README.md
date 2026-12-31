# Photo Lab

개인용 갤럭시(Android) 사진 정리 후보 분석 앱. 기기 안에서만 읽기 전용으로 사진을 분석해 **완전 중복(A) / 변형 중복(B) / 유사 사진(C)** 그룹과 보존 후보를 보여준다. **원본 삭제·수정 기능은 없고, `INTERNET` 권한도 없다.**

- 최신 상태: **DEV10** (v0.1.0-dev10, versionCode 10), CI 빌드 green — S25 실기기 DEV09 `IllegalStateException` 버그 수정 반영, **실기기 재검증 대기**
- 패키지: `com.photolab.personal` · minSdk 29 · compile/targetSdk 35 · Kotlin 2.0.21 · AGP 8.7.3 · Gradle 8.9 · JDK 17
- 원칙과 단계별 현황: `MASTER_PLAN.md`, `DEVELOPMENT_STATUS.md`, `TEST_REPORT.md`, `AGENTS.md`

## 구현 범위 요약

| 영역 | 내용 |
|---|---|
| 권한(F01) | Android 10~12 `READ_EXTERNAL_STORAGE`, 13+ `READ_MEDIA_IMAGES`, 14+ 부분 접근(`READ_MEDIA_VISUAL_USER_SELECTED`). 전체/부분/거부 판별, 범위 변경 시 분석 취소·결과 숨김. 부분 권한 결과는 저장하지 않음 |
| 인덱싱(F01) | MediaStore 볼륨 순회, 500행 upsert, 헤더 검사, 100건 단위 영속 캐시, API 30+ revision fingerprint 재사용(전체 권한만), 트랜잭션 커밋과 미발견 행 정리, 볼륨 목록 변경 시 중단·기타 MediaStore 변동은 경고(DEV10) |
| 완전 중복(F02-A) | 크기 후보 → 스트리밍 SHA-256, 전후 메타데이터 검사, 즐겨찾기 > 카메라(추정) > 안정 ID 보존 추천 |
| 변형/유사(F02-B/C) | 32×32 샘플링 디코딩, pHash/dHash(BK-tree), RGB 히스토그램, 종횡비 게이트, 전역 SSIM 유사도. 시간 ±120초 + 시각 해시 후보 합집합, 연쇄 병합 방지, 최대 30장 그룹, A>B>C 배타 집계 |
| 결과·검토(DEV07/09) | 유형별 탭, 썸네일/확대, 보존 선택 저장, revision+크기 기반 그룹 키(파일이 바뀌면 선택 재사용 안 함), 이전 기록은 재분석 전까지 미리보기·선택 차단 |
| 미지원/한계 | 회전·크롭·밝기 보정 매칭, 의미 기반 검색, 삭제/휴지통 이동, 클라우드, 동영상, 위치(EXIF) 접근 |

## 빌드·테스트

### GitHub Actions (권장)
`.github/workflows/android.yml`은 **수동 실행(`workflow_dispatch`)**만 지원한다. Actions 탭에서 `Photo Lab Android build` → *Run workflow* 또는:

```bash
gh workflow run "Photo Lab Android build" -R jh9098/Photo-Lab --ref main
gh run list -R jh9098/Photo-Lab --limit 3
gh run watch <RUN_ID> -R jh9098/Photo-Lab --exit-status
```

워크플로가 하는 일: `gradle --no-daemon testDebugUnitTest assembleDebug lintDebug` → `apksigner verify` + `sha256sum` → 아티팩트 업로드.
성공한 실행의 **Artifacts**에서 내려받는다.

- `PhotoLab-debug` — `app/build/outputs/apk/debug/app-debug.apk`, `APK_SHA256.txt`
- `build-reports` — 단위 테스트 HTML 리포트, lint 결과

CLI 예시:

```bash
gh run download <RUN_ID> -R jh9098/Photo-Lab -n PhotoLab-debug -D downloads/PhotoLab-debug
```

> debug 서명 APK다. CI 실행마다 debug 키가 달라질 수 있어 이전 빌드 위에 업데이트 설치가 되지 않으면 기존 앱을 지우고 설치한다. 지속 업데이트용 release 키는 별도 보관·승인 후 구성한다.

### 로컬
JDK 17, Android SDK 35, Gradle 8.9가 필요하다.

```bash
gradle testDebugUnitTest assembleDebug   # 테스트 + debug APK
```

Windows는 `BUILD_WINDOWS.bat`(Gradle wrapper 생성 후 동일 명령 실행). Android Studio로 열어도 된다.
단위 테스트 픽스처는 `tools/make_fixtures.py`로 생성한 합성 PNG(`app/src/test/resources/fixtures/`)이며, 테스트는 순수 Kotlin PNG 디코더를 사용해 Android 단위 테스트에서 `java.awt` 없이 돈다.

## 테스트 현황 (DEV10)

- JVM 단위 테스트 **70개 / 10개 클래스 전부 통과** (CI run 52944103982, 커밋 6ae4d67): 권한 정책 10, 세션/권한 경계 7, revision 정책 6, 완전 중복 코어 9, 시각 코어 6, 유사 그룹 7, 리뷰 그룹 키 6, 합성 이미지 픽스처 7, 수집 변동 정책 8(DEV10), 실패 메시지 4(DEV10).
- 합성 픽스처로 확인한 범위: JPEG 재압축(q85/q50)·1/2·1/4 리사이즈 → 변형 중복(B) 검출. 90° 회전·20% 크롭·밝기 +15% → 미검출(현재 미지원, 5% 테두리 크롭은 0.97 미만).
- **미검증**: S25 실기기 설치·권한(전체/부분/철회)·UI·30,000장 성능·중단·재개·강제 종료 복구, 실제 갤러리 사진 정확도, Android ImageDecoder 경로, EXIF 회전. 자세한 내용은 `TEST_REPORT.md`.

## S25 실기기 설치·권한·성능 테스트 체크리스트

1. **설치**: Actions에서 `PhotoLab-debug`의 `app-debug.apk`를 내려받아 S25에 복사 → 파일 앱에서 열어 "출처를 알 수 없는 앱 설치" 허용 후 설치. 이전 빌드가 있으면 제거 후 설치.
2. **권한(전체)**: 첫 실행 → "사진 접근 권한 요청" → **모두 허용**. 홈에 "전체 사진 접근 허용"이 표시되는지 확인.
3. **부분 권한 경계**: 설정에서 사진 권한을 "선택한 사진만 허용"으로 바꾸고 복귀 → "선택한 사진만 접근 가능"으로 바뀌고 이전 결과·이전 기록이 사라지는지 확인. 다시 전체 허용 후 재분석.
4. **분석·성능**: "사진 목록 분석" 시작 → 수집 진행/헤더 오류 수 확인 → 해시 검사 → 유사 분석 X / Y → "분석 완료"까지 완주하고 결과 탭 A/B/C 그룹 수 확인. 분석 도중 다른 앱 사진이 추가돼도 전체 실패 없이 완료되고, 변동이 있었으면 "분석 중 사진 목록이 일부 변경됨 · 변경된 항목은 제외됨 · 필요 시 재분석" 문구가 표시되는지 확인. 실제 사진 30,000장 규모에서 전체 소요 시간, 발열, 메모리(설정 > 앱 > 메모리)를 기록하고, 도중 "중단" 후 재실행 시 이어지는지 확인.
5. **결과·영속성**: 그룹 하나에서 보존 선택 변경 → 앱 강제 종료 후 재실행 → "이전 분석 기록" 배너와 미리보기 차단 확인 → 같은 사진으로 재분석 → 그룹 키가 같은 항목의 선택 유지/변경된 항목 재검토 확인. 사진 앱에서 원본이 그대로인지(삭제·수정 없음) 확인. 비행기 모드에서도 전체 흐름이 동작하는지 확인.
6. **알려진 한계 확인**: 90° 회전본, 큰 크롭본, 밝기 보정본은 검출되지 않는 것이 현재 사양이다(오탐으로 잡히지 않는지 확인).
