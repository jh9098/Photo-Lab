# DEV01 검수
PASS: Python XML 파싱 및 manifest 권한 허용 목록 검사(3개, 쓰기/인터넷 없음).
NOT_RUN: Gradle 컴파일, JUnit, Room 생성 코드, UI 실행, 실기기 권한.
APK 없음.

DEV02: 소스 구조 및 읽기 전용 API 정적 확인. Android SDK/Gradle 부재로 컴파일, fixture DB 대조, 기기 권한 시험 미실행. 전체 트랜잭션의 대량 처리 성능 미검증.

## DEV03
독립 Kotlin JVM RevisionCheck: 8 checks PASS (동일 revision, 버전/세대 변경, 경계 충돌, null, 오류 재시도, 캐시 누락). Android Room migration, MediaStore 동기화, 강제 종료, 권한 변경, 대량 성능은 미실행. 전체 APK 컴파일 미실행. 실제 사진 삭제 기능 없음.

DEV04: standalone Kotlin ExactCheck 9/9 PASS (known digest, different bytes, length mismatch, grouping, favorite/camera priority, potential bytes). Android integration not compiled or executed. API 29 metadata checks have limited revision precision. No deletion or network permission added.

## DEV05
Executed `kotlinc VisualCore.kt tests/VisualCheck.kt -include-runtime` and JVM jar: 104 checks PASS (synthetic RGB identical, aspect mismatch, random negative, flat rejection, 100 BK-tree brute-force comparisons). No Android SDK/Gradle compilation or actual image decoder/device tests at DEV05. Real JPEG compression, resizing, EXIF orientation, rotation and crop tests pending at DEV05 (→ DEV09 합성 픽스처 테스트 참고). No APK generated at DEV05.

## DEV06
SimilarCheck 독립 JVM 10/10 PASS: 시간별 기준, 연쇄 병합 방지, 보호 집계 제외, 그룹 크기 및 중복 방지. 실제 이미지/Android 검증 아님. 기존 Visual/Exact/Revision 독립 회귀 재실행 PASS. APK 미생성.

## DEV07
Android SDK/Gradle 부재로 컴파일, 화면 및 저장 복구 실증 미실행. 신규 코드 정적 확인만 수행. 이전 시험 결과는 DEV06 결과이며 신규 회귀 결과로 간주하지 않음.

## DEV08
Executed combined standalone Kotlin JVM regression: Revision 8, Exact 9, Visual 104, Similar 10 = 131 PASS. No Android compilation, device tests, real JPEG fixture tests or large-library performance measurements. Gradle absent; services.gradle.org DNS resolution failed. Review choices reset on successful full rescan (conservative invalidation, not content-level revision tracking); archived review controls disabled. No APK.

## DEV09
CI 실행: GitHub Actions `Photo Lab Android build` run 52942081077 (커밋 32e5d01), `workflow_dispatch`, `conclusion: success`.
- `gradle --no-daemon testDebugUnitTest assembleDebug lintDebug` 통과. lint 오류 0, 경고만 존재(InlinedApi: READ_MEDIA_IMAGES/READ_MEDIA_VISUAL_USER_SELECTED, OldTargetApi 등).
- `apksigner verify --verbose --print-certs app-debug.apk` 통과, `APK_SHA256.txt` 생성.
- artifact: `PhotoLab-debug` (7,926,538 bytes, app-debug.apk + APK_SHA256.txt, 만료 2027-03-31), `build-reports` (43,876 bytes).
- 빌드된 APK의 AndroidManifest 바이너리 확인: READ_EXTERNAL_STORAGE, READ_MEDIA_IMAGES, READ_MEDIA_VISUAL_USER_SELECTED 3종만 존재. INTERNET, WRITE_EXTERNAL_STORAGE, ACCESS_NETWORK_STATE, MANAGE_EXTERNAL_STORAGE, ACCESS_MEDIA_LOCATION 없음. 앱 소스에 삭제 API(`createDeleteRequest`, `ContentResolver.delete`, `File.delete(` 등) 없음(정적 grep).

JVM 단위 테스트 58개 / 8개 클래스 — 58 PASS, 0 failures, 0 skipped (CI HTML 리포트 기준):
- PermissionPolicyTest 10: API 29/32/33/34/35 권한 조합, 부분/전체/거부 경계.
- SessionPolicyTest 7: 범위 변경·부분 권한 복귀 시 실행 취소, 결과 숨김, 저장·선택·미리보기 경계.
- RevisionPolicyTest 6: fingerprint 안정성, 버전/세대 변화 감지, 필드 경계 충돌, null vs "", 재사용 규칙.
- ExactCoreTest 9: 알려진 SHA-256, 다른 바이트, 길이 불일치 null, 빈 스트림, 128KiB 버퍼 경계, 취소 콜백, 보존 추천 우선순위, 다른 해시/크기 비그룹, revision 전달.
- VisualCoreTest 6: 동일 이미지(>0.999), 종횡비 게이트 0.0, 다른 랜덤 이미지(<0.97), 평탄 이미지 거부, 해밍 거리, BK-tree 100건 brute-force 대조.
- SimilarCoreTest 7: 임계값 .80/.90/.97, 연쇄 병합 방지, 차단 ID, 40장 완전 그래프 30+10 분할, 삼각형 병합, maxSize<2 거부, revision 필드.
- ReviewGroupKeyTest 6: 키 순서 독립, 유형 민감, revision 변경 시 키 변경, 크기 변경 시 키 변경, 누락 revision 구분, 멤버 집합 변경 시 키 변경, 64자 hex.
- ImageFixtureTest 7: 합성 PNG 픽스처 11개(192x144 기준, `tools/make_fixtures.py` 생성)와 테스트 내 순수 Kotlin PNG 디코더·32x32 빌리니어 축소 사용.
  - JPEG q85/q50 재압축 → score ≥ 0.97, B 판정.
  - 1/2·1/4 리사이즈 → score ≥ 0.97, B 판정.
  - 다른 장면 2개 → score < 0.90, 후보 아님.
  - 90° 회전 → score 0.0 (종횡비 게이트), B/C 아님 — 회전 매칭 미지원 확인.
  - 5% 테두리 크롭 → score 약 0.87 (< 0.97, B 아님), 20% 크롭 → 0.0 (< 0.90) — 크롭 한계 확인.
  - 밝기 +15% → 0.0 (< 0.97) — 노출 보정 미지원 확인.

NOT_RUN / 미검증: S25 실기기 설치·전체/부분/철회 권한·UI·성능(30,000장)·중단·재개·강제 종료 복구, 실제 갤러리 사진 정확도, Android ImageDecoder 디코딩 경로, EXIF 회전 처리, 대량 메모리 실측, 릴리스 서명. 테스트 픽스처는 합성 이미지이며 위 항목의 통과를 의미하지 않음. standalone `tests/*.kt`(131 checks, DEV08)는 CI에서 실행되지 않으므로 위 JVM 테스트 수에 포함하지 않음.

## DEV10
실기기 재현(DEV09 `d888d90`, S25): `수집 완료: 9000장` → `헤더 확인 9000장 · 오류 0장` → `해시 검사 830 / 830` 직후 `분석 실패: IllegalStateException`으로 전체 분석 폐기. 원인은 ExactAnalyzer/VisualAnalyzer 종료 시 전역 `MediaStore.getGeneration` 불일치 검사(`error(...)` → IllegalStateException)와 MainActivity가 예외 클래스명만 표시한 것. DEV10에서 전역 generation/version 변동은 경고로 완화하고 볼륨 목록 변경 시에만 중단, 실패 메시지에 `e.message` 표시, 이미지별 디코딩 예외는 개별 건너뛰기로 수정.
CI 실행: GitHub Actions `Photo Lab Android build` run 52944103982 (커밋 `6ae4d67`), `workflow_dispatch`, `conclusion: success`.
- `gradle --no-daemon testDebugUnitTest assembleDebug lintDebug` 통과. lint 0 errors, 12 warnings(InlinedApi 2, OldTargetApi 등 기존 항목).
- `apksigner verify` 통과, `APK_SHA256.txt` 생성, `PhotoLab-debug` artifact(`app-debug.apk` 22,928,955 bytes + `APK_SHA256.txt`, sha256 `4ad9a6daa10c0329e10bf67439ade4a7288be0e6da05335a1ef619a694c7dd45`) 업로드.
- 빌드된 APK AndroidManifest 확인: `<uses-permission>`은 READ_EXTERNAL_STORAGE, READ_MEDIA_IMAGES, READ_MEDIA_VISUAL_USER_SELECTED 3종뿐(INTERNET/쓰기/위치/오디오·비디오 없음). `android.permission.DUMP` 문자열은 `androidx.profileinstaller.ProfileInstallReceiver`의 `android:permission` 속성이며 요청 권한이 아님. 버전 문자열 `0.1.0-dev10`.
JVM 단위 테스트 70개 / 10개 클래스 — 70 PASS, 0 failures, 0 skipped (CI HTML 리포트 기준):
- 기존 58개(DEV09: PermissionPolicy 10, SessionPolicy 7, RevisionPolicy 6, ExactCore 9, VisualCore 6, SimilarCore 7, ReviewGroupKey 6, ImageFixture 7) + 신규 12개:
  - CollectionChangePolicyTest 8: 변화 없음 → UNCHANGED(중단·경고 없음), generation만 변동 → PARTIAL_CHANGE(중단 아님), version만 변동 → PARTIAL_CHANGE(중단 아님), 볼륨 추가 → VOLUMES_CHANGED(중단), 볼륨 제거 → VOLUMES_CHANGED(중단), 볼륨 순서만 다름 → UNCHANGED, 단계별 변동 플래그 → 안내 문구 조합(모두 false면 null), 안내 문구 원문 일치.
  - FailureMessageTest 4: 예외 메시지 포함(`분석 실패: …`), 메시지 없음/공백 → 예외 클래스명, 줄바꿈 공백 처리, 160자(`MAX_LENGTH`) 초과 시 말줄임.
NOT_RUN / 미검증: S25 실기기 재검증(9,000장 분석 완료·경고 문구·재분석), 실제 MediaStore getGeneration/getVersion 동작과 볼륨 탈부착, Android ImageDecoder 예외 경로, 30,000장 성능, 릴리스 서명.
- S25 실기기 실측(DEV10 `21f4bda`, run `52944613047`): `수집 완료: 9001장` · `헤더 확인 9001장 · 오류 0장 · 재사용 0장` · 약 4분(19:11~19:15 KST) · 배터리 42%→40%. 경고 문구 정상 동작(`분석 중 사진 목록이 일부 변경됨 · 변경된 항목은 제외됨 · 필요 시 재분석`). 검출 결과: 완전 중복 389그룹 / 778장, 변형 중복 82그룹 / 207장, 유사 사진 344그룹 / 817장 (총 815그룹 / 1,802장). 결과 탭 UI 실측: 사진 썸네일·보존 선택 정상 노출, 단 `external_primary:19032` 등 ID만 노출되어 가독성 개선 필요 확인(→ DEV11).

## DEV11
CI 실행: GitHub Actions `Photo Lab Android build` run 52949618776 (커밋 `4e6c845`), `workflow_dispatch`, `conclusion: success`.
- `gradle --no-daemon testDebugUnitTest assembleDebug lintDebug` 통과. lint **0 errors, 12 warnings**(기존 항목: InlinedApi 2, OldTargetApi, GradleDependency 7, allowBackup deprecated, MissingApplicationIcon).
- `apksigner verify` 통과, `APK_SHA256.txt` 생성, `PhotoLab-debug` artifact(`app-debug.apk` 23,223,925 bytes, sha256 `4333218a9f68352dbe8384b9bae802ab71dbc52fa1e053621e5540c3b694d43e`) 업로드.
- 빌드된 APK AndroidManifest 확인: `<uses-permission>`은 READ_EXTERNAL_STORAGE, READ_MEDIA_IMAGES, READ_MEDIA_VISUAL_USER_SELECTED 3종뿐(INTERNET/쓰기/네트워크/전체 파일 없음). 버전 문자열 `0.1.0-dev11`. APK 내 `createTrashRequest` 포함, `createDeleteRequest` 없음. 소스에 `ContentResolver.delete`·`File.delete` 등 영구 삭제 API 없음(정적 grep).
- 참고: 첫 CI 실행(52949077450, `4776190`)은 컴파일 오류 1건(`ResultsScreen` 확대 다이얼로그 콜백 파라미터), 두 번째(52949295435, `53a359a`)는 신규 테스트 기대값 3건 불일치로 실패 → 수정 후 세 번째에서 green.

JVM 단위 테스트 97개 / 13개 클래스 — 97 PASS, 0 failures, 0 skipped (CI HTML 리포트 기준): 기존 70개 + 신규 27개
- `DisplayFormatTest` 10: 용량 포맷(B/KB/MB/GB 경계, 0·음수), 확보 가능 용량 합산(대표 제외·유형 필터), 선택 보존 기준 용량, ID별 용량 합(중복 제거·누락 무시), 폴더 라벨 19종(카메라/카카오톡/스크린샷/다운로드/왓츠앱/인스타그램/스냅챗/텔레그램/밴드/사진/문서/동영상/DCIM/기타/긴 이름 말줄임), 날짜·시간 포맷(타임존 일자 경계), 백업 파일명 스탬프, 메타 한 줄·파일명 표기.
- `SnapshotBackupTest` 9: JSON 왕복(그룹 키·rev·선택·메타 보존), rev/메타 없는 레거시 그룹 수용과 groupKey 재현, 빈 파일·비JSON·배열·타 앱 파일·그룹 없음 거절, 버전 누락/문자열/미지원 거절, 손상 그룹(keep 불일치·중복 ID·단일 멤버·bytes 누락/음수·알 수 없는 유형·비문자열 ID·잘못된 rev) 거절, 알 수 없는/멤버 아닌 선택 무시, 잘못된 타입의 선택·메타·takenAt 거절, 제어문자·따옴표·역슬래시 이스케이프 왕복, 깊은 중첩 거절.
- `TrashPolicyTest` 8: 그룹 후보에서 보존(keep) 절대 제외, 탭 후보(선택 보존 기준·유형 필터), 중복 ID 제거, 100장 배치 상한·남은 장수·커스텀 한도, 배치 안내 문구(100 이하 null, 250장 안내), canRequest 조건(API 30+·전체 권한·비이력·비실행·후보>0), lockedReason 문구(API 29/부분 권한/이전 기록/분석 중), applyTrash(요청 ID만 제거·bytes/rev 정리·2장 미만 그룹 제거·보존이 제거되면 다음 멤버 승계·모두 제거 시 빈 목록).

NOT_RUN / 미검증: S25 실기기 DEV11 설치·새 UI(홈/결과/설정·확대 다이얼로그)·백업 내보내기/재설치 후 복원·휴지통 이동 OS 확인창 승인/취소·보존 제외·갤러리 휴지통 복구·부분 권한 경계·30,000장 성능·릴리스 서명. `TrashPolicy`·`SnapshotBackup`·`DisplayFormat`은 JVM 순수 로직만 검증하며 Android SAF·MediaStore `createTrashRequest` 실제 동작은 미검증.
