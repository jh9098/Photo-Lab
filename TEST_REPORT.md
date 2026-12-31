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
