# Photo Lab

개인용 갤럭시(Android) 사진 정리 후보 분석 앱. 기기 안에서만 사진을 분석해 **완전 중복(A) / 변형 중복(B) / 유사 사진(C)** 그룹과 보존 후보를 보여준다. 분석은 읽기 전용이며, 앱이 임의로 원본을 지우거나 바꾸지 않는다. 정리 후보는 **사용자 승인 기반 공식 휴지통 이동(`MediaStore.createTrashRequest`, 갤러리 휴지통에서 30일 내 복구 가능)** 으로만 옮길 수 있고, **영구 삭제 기능과 `INTERNET` 권한은 없다.**

- 최신 상태: **DEV11** (v0.1.0-dev11, versionCode 11), CI 빌드 green — UI/UX 전면 리디자인, 사람 친화 메타데이터, 분류 JSON 백업/복원, 사용자 승인 기반 휴지통 이동 추가. S25 실기기 DEV11 검증 대기
- 패키지: `com.photolab.personal` · minSdk 29 · compile/targetSdk 35 · Kotlin 2.0.21 · AGP 8.7.3 · Gradle 8.9 · JDK 17
- 원칙과 단계별 현황: `MASTER_PLAN.md`, `DEVELOPMENT_STATUS.md`, `TEST_REPORT.md`, `AGENTS.md`

## 구현 범위 요약

| 영역 | 내용 |
|---|---|
| 권한(F01) | Android 10~12 `READ_EXTERNAL_STORAGE`, 13+ `READ_MEDIA_IMAGES`, 14+ 부분 접근(`READ_MEDIA_VISUAL_USER_SELECTED`). 전체/부분/거부 판별, 범위 변경 시 분석 취소·결과 숨김. 부분 권한 결과는 저장하지 않음 |
| 인덱싱(F01) | MediaStore 볼륨 순회, 500행 upsert, 헤더 검사, 100건 단위 영속 캐시, API 30+ revision fingerprint 재사용(전체 권한만), 트랜잭션 커밋과 미발견 행 정리, 볼륨 목록 변경 시 중단·기타 MediaStore 변동은 경고(DEV10) |
| 완전 중복(F02-A) | 크기 후보 → 스트리밍 SHA-256, 전후 메타데이터 검사, 즐겨찾기 > 카메라(추정) > 안정 ID 보존 추천 |
| 변형/유사(F02-B/C) | 32×32 샘플링 디코딩, pHash/dHash(BK-tree), RGB 히스토그램, 종횡비 게이트, 전역 SSIM 유사도. 시간 ±120초 + 시각 해시 후보 합집합, 연쇄 병합 방지, 최대 30장 그룹, A>B>C 배타 집계 |
| 결과·검토(DEV07/09/11) | 완전/변형/유사 세그먼트 탭 + 그룹 수 배지, 상단 요약(그룹·장수·확보 가능 용량), 라운드 썸네일, 파일명·폴더 뱃지·해상도·용량·촬영일, `보존 추천`/`보존 선택` 뱃지와 라디오, 확대 비교 다이얼로그. revision+크기 기반 그룹 키, 이전 기록은 재분석 전까지 미리보기·선택·휴지통 잠금 |
| 휴지통 이동(DEV11) | 그룹별 `나머지 N장 휴지통 이동` / 결과 탭 `현재 탭 정리 후보 N장 휴지통 이동`(확보 예상 용량 표시). **보존 선택(keep)은 절대 포함하지 않음**, 1회 최대 100장 배치(초과 시 남은 장수 안내), OS 확인창(`createTrashRequest`)에서 승인(`RESULT_OK`)한 경우에만 목록에서 제거. 취소 시 변화 없음. API 29는 안내만 표시. 영구 삭제 API 없음 |
| 백업/복원(DEV11) | 설정 탭에서 SAF(`ACTION_CREATE_DOCUMENT`/`ACTION_OPEN_DOCUMENT`)로 JSON 내보내기·불러오기. 스냅샷 메타데이터 + 그룹 + 보존 선택 + 표시용 메타데이터를 저장해 재설치 후에도 재분석 없이 결과 탭에서 이어 보기. 버전 검증·손상 파일 거절 |
| UI/UX(DEV11) | 다크/라이트 Material 3 테마, 브랜드 헤더(`Photo Lab` + `읽기 전용` + 버전), 홈 Hero 요약 카드(전체/정리 후보/확보 가능 용량/A·B·C 타일), 단계별 프로그레스(`해시 검사 X / Y`, `유사 분석 X / Y`), 앰버 경고 배너, 설정 카드 |
| 미지원/한계 | 회전·크롭·밝기 보정 매칭, 의미 기반 검색, 영구 삭제·휴지통 비우기, 클라우드, 동영상, 위치(EXIF) 접근 |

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

## 테스트 현황 (DEV11)

- JVM 단위 테스트 **97개 / 13개 클래스 전부 통과** (CI run 52949618776, 커밋 4e6c845): 기존 70개(권한 10, 세션 7, revision 6, 완전 중복 9, 시각 6, 유사 그룹 7, 리뷰 그룹 키 6, 합성 이미지 픽스처 7, 수집 변동 8, 실패 메시지 4) + 신규 27개:
  - `DisplayFormatTest` 10: 용량 포맷(B/KB/MB/GB), 확보 가능 용량 합산(대표 제외), 선택 보존 기준 용량, ID별 용량 합, 폴더 라벨(카메라/카카오톡/스크린샷/다운로드/왓츠앱 등), 날짜·시간 포맷(타임존 경계), 백업 파일명, 메타 한 줄 표기.
  - `SnapshotBackupTest` 9: JSON 왕복(그룹 키·선택·메타 보존), rev/메타 없는 레거시 그룹 수용, 빈 파일·비JSON·타 앱 파일 거절, 버전 검증, 손상 그룹(keep 불일치·중복 ID·단일 멤버·bytes 누락/음수·알 수 없는 유형·잘못된 rev) 거절, 알 수 없는/잘못된 선택 무시, 잘못된 타입 거절, 특수문자 이스케이프, 깊은 중첩 거절.
  - `TrashPolicyTest` 8: 그룹 후보에서 보존(keep) 절대 제외, 탭 후보(선택 보존 기준·유형 필터), 중복 ID 제거, 100장 배치 상한과 남은 장수, 배치 안내 문구, API 30+/전체 권한/활성/후보 조건 판정, 잠금 사유 문구, 승인 후 그룹 정리(요청 ID만 제거·2장 미만 그룹 제거·보존 유지).
- 합성 픽스처로 확인한 범위: JPEG 재압축(q85/q50)·1/2·1/4 리사이즈 → 변형 중복(B) 검출. 90° 회전·20% 크롭·밝기 +15% → 미검출(현재 미지원, 5% 테두리 크롭은 0.97 미만).
- S25 실기기(DEV10, `21f4bda`): 9,001장 수집·헤더 오류 0·약 4분·완전 389그룹/778장·변형 82그룹/207장·유사 344그룹/817장, 경고 문구 정상 표시 확인. 자세한 내용은 `TEST_REPORT.md`.
- **미검증**: DEV11 S25 실기기 UI·백업/복원·휴지통 이동, 30,000장 성능, 릴리스 서명. 자세한 내용은 `TEST_REPORT.md`.

## S25 실기기 설치·권한·성능 테스트 체크리스트

1. **설치**: Actions에서 `PhotoLab-debug`의 `app-debug.apk`를 내려받아 S25에 복사 → 파일 앱에서 열어 "출처를 알 수 없는 앱 설치" 허용 후 설치. 이전 빌드가 있으면 제거 후 설치.
2. **권한(전체)**: 첫 실행 → "사진 접근 권한 요청" → **모두 허용**. 홈 Hero 카드에 상태 배지가 "대기 중"으로 표시되는지 확인.
3. **부분 권한 경계**: 설정에서 사진 권한을 "선택한 사진만 허용"으로 바꾸고 복귀 → "선택한 사진만 접근 가능"으로 바뀌고 이전 결과·이전 기록이 사라지는지 확인. 다시 전체 허용 후 재분석.
4. **분석·성능**: "사진 목록 분석" 시작 → 단계별 프로그레스(사진 목록 수집 중 → 해시 검사 X / Y → 유사 분석 X / Y)와 "분석 완료"까지 완주 확인. 도중 다른 앱 사진이 추가돼도 전체 실패 없이 완료되고, 변동이 있었으면 앰버 배너 "분석 중 사진 목록이 일부 변경됨 · 변경된 항목은 제외됨 · 필요 시 재분석"이 표시되는지 확인.
5. **결과 UI**: 결과 탭에서 `완전/변형/유사` 세그먼트(그룹 수 배지)와 상단 "N그룹 · 약 X GB 확보 가능 · 원본 보존 기준" 확인. 그룹 카드에 폴더 뱃지(카메라/카카오톡 등), 파일명, `4032×3024 · 3.5 MB · 2026-10-12` 형식 정보, `보존 추천`/`보존 선택` 뱃지·라디오가 보이는지 확인. 썸네일을 탭하면 확대 비교 다이얼로그(같은 그룹 다른 사진 전환·"이 사진 보존")가 뜨는지 확인.
6. **백업/복원**: 설정 → "결과·선택 내보내기 (JSON)" → 다운로드 폴더에 `photolab-backup-YYYYMMDD-HHmm.json` 저장 확인 → 앱 제거 후 새 APK 설치(권한 모두 허용) → 설정 → "백업 불러오기 (JSON)" → 재분석 없이 결과 탭에 이전 그룹·보존 선택·파일명 정보가 복원되는지 확인. 깨진 JSON 파일은 오류 배너와 함께 거절되는지 확인.
7. **휴지통 이동**: 그룹 카드에서 보존할 사진을 라디오로 고른 뒤 "나머지 N장 휴지통 이동" → OS 확인창 → 승인하면 해당 사진만 목록에서 사라지고 보존 선택 사진은 남는지, 취소하면 아무것도 바뀌지 않는지 확인. 결과 탭의 "현재 탭 정리 후보 N장 휴지통 이동"은 100장 초과 시 "상위 100장 먼저 이동 (남은 N장)" 안내가 뜨는지 확인. 갤러리 휴지통에서 30일 내 복구 가능한지, 사진 앱에서 영구 삭제되지 않았는지 확인.
8. **알려진 한계 확인**: 90° 회전본, 큰 크롭본, 밝기 보정본은 검출되지 않는 것이 현재 사양이다(오탐으로 잡히지 않는지 확인). Android 10(API 29)에서는 휴지통 버튼이 "휴지통 이동은 Android 11 이상에서 지원됩니다" 사유와 함께 비활성화된다.
