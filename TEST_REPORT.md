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

## DEV12
CI 실행: GitHub Actions `Photo Lab Android build` run 52958787540 (커밋 `9a2ba49`), `workflow_dispatch`, `conclusion: success`.
- `gradle --no-daemon testDebugUnitTest assembleDebug lintDebug` 통과. lint **0 errors, 13 warnings**(기존 항목: InlinedApi, OldTargetApi, GradleDependency, allowBackup deprecated, MissingApplicationIcon 등).
- `apksigner verify` 통과, `APK_SHA256.txt` 생성, `PhotoLab-debug` artifact(`app-debug.apk` 23,322,249 bytes, sha256 `fedf94da051f65f58155ba87a40ee2f9126a52c913dc7eacb07afcb7df85d08b`) 업로드.
- 빌드된 APK AndroidManifest 권한 확인: `READ_EXTERNAL_STORAGE`(maxSdk 32), `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`(DEV12 신규), `READ_MEDIA_VISUAL_USER_SELECTED` 4종뿐. INTERNET, MANAGE_EXTERNAL_STORAGE, WRITE_EXTERNAL_STORAGE, ACCESS_NETWORK_STATE 없음. dex에 `createTrashRequest` 포함, `createDeleteRequest` 및 `ContentResolver.delete`/`File.delete` 없음. 버전 문자열 `0.1.0-dev12`.
- 참고: 첫 CI 실행 52958454009(커밋 `da10584`)은 컴파일·단위 테스트 121개 PASS·assembleDebug 성공 후 lint 1 error(`MainActivity.launchTrashBatch`의 `createTrashRequest` 호출 앞에 API 30 가드가 같은 메서드에 없음 — NewApi)로 실패. 같은 메서드 시작에 `Build.VERSION.SDK_INT < 30` 가드 추가 후 재실행에서 green.

JVM 단위 테스트 **121개 / 14개 클래스 — 121 PASS, 0 failures, 0 skipped** (CI HTML 리포트 기준): 기존 97개 + 신규 24개
- (기존) PermissionPolicy 10, SessionPolicy 7, RevisionPolicy 6, ExactCore 9, VisualCore 6, SimilarCore 7, ReviewGroupKey 6, ImageFixture 7, CollectionChangePolicy 8, FailureMessage 4, DisplayFormat 10, SnapshotBackup 9, TrashPolicy 8.
- **TrashPolicyTest +9 (총 17)**: 유사(C) 체크박스 기본 0장(그룹/탭/checkedCandidates) · 명시 체크한 ID만 후보·미체크 그룹 제외·라디오 유형(A/B/V) 동작 불변 · 전원 체크 시에도 명시 체크한 ID만(암묵 후보 없음)·2장 그룹 1장 휴지통 시 그룹 제거 · toggleTrash 추가/제거/비멤버 무시 · applyTrash 후 trashIds 필터 · 연속 배치 큐(250장 → 3배치, active/pending/completed, `1/3 배치 완료 · 다음 배치 진행 중 (남은 150장)`, `총 250장 휴지통 이동 완료`) · 취소 안내(0장/100장 완료·150장 남음) · startQueue 중복 제거·빈 입력 null·batchCount 경계 · queueNotice 100 이하 null/250장 3회 안내.
- **VideoCoreTest 5 (신규 클래스)**: 동일 크기 1차 후보 필터(양수·2개 이상만, 0바이트 제외) · 크기+SHA-256 동일만 그룹(같은 해시 다른 크기 비그룹, potentialBytes, revision 전달) · 보존 추천 우선순위(메타 완전 > DCIM/Camera > 최신 촬영일 > 안정 ID) · 재생 길이 포맷(`00:00`, `00:59`, `01:00`, `01:23`, `03:05`, `1:00:00`, `1:02:03`, `12:34:56`) · 동영상 표시 메타(길이·해상도·용량 형식, 촬영일 없으면 수정일 폴백, metaLine 길이 우선).
- **SnapshotBackupTest +4 (총 13)**: C `trashIds`·동영상(V) 그룹·길이 메타(`dur`) JSON 왕복 및 groupKey 재현 · DEV11 레거시 백업(`trash`/`dur`/`V` 없음) 안전 로드(빈 체크 세트·길이 0·기존 선택 유지, C 후보 0장) · 잘못된 `trash` 타입/원소 거절 및 비멤버·비유사 그룹 체크 무시 · 잘못된 `dur` 타입 거절·음수 0 보정.
- **DisplayFormatTest +2 (총 12)**: 동영상 유형 라벨(`동영상 중복`/`동영상`) · C 확보 가능 용량은 체크한 사진만·Hero 합계에 V 포함(대표 제외) · metaLine 동영상 길이 우선(`01:23 · 1920×1080 · 3.5 MB`, `1:02:03 · 3840×2160 · 1.20 GB`).
- **PermissionPolicyTest +4 (총 14)**: videoResolve 경계(API 33+는 READ_MEDIA_VIDEO만, 32 이하는 legacy 권한, 34에서 legacy/사진 권한 무시).

NOT_RUN / 미검증: S25 실기기 DEV12 설치·동영상 권한 허용/거부/철회·동영상 중복 실제 검출·해시 성능, 4칸 세그먼트 실측, 유사 체크박스 토글·확대 다이얼로그 토글·백업/복원 왕복, 100장 초과 연속 배치 OS 확인창 자동 진행/중간 취소, 동영상 휴지통 이동·갤러리 복구, 30,000장 성능, 릴리스 서명. VideoCore/VideoAnalyzer의 순수 로직만 JVM으로 검증하며 Android MediaStore 영상 쿼리·`loadThumbnail`·`createTrashRequest` 실제 동작은 미검증.
- S25 실기기 DEV11 실사용 피드백: `"중복은 확실히 잘된다.그리고 100개씩이네 한번에 삭제도넣자. 변형도좋네. 유사는 지울걸 고르게해야할것같기도해. 동영상도 중복찾기잇어야할듯해. 그리고 일반파일도 중복찾기잇어야할듯"` — 완전/변형 중복 동작 확인, DEV12에서 유사 체크박스·연속 휴지통·동영상 중복 반영, 일반 파일 SAF 중복은 DEV13 예정.

## DEV13
CI 실행: GitHub Actions `Photo Lab Android build` run 52975861764 (커밋 `29de912`), `workflow_dispatch`, `conclusion: success`.
- `gradle --no-daemon testDebugUnitTest assembleDebug lintDebug` 통과. lint **0 errors, 13 warnings**(DEV12과 동일 항목: InlinedApi, OldTargetApi, GradleDependency, allowBackup deprecated, MissingApplicationIcon 등).
- `apksigner verify` 통과, `APK_SHA256.txt` 생성, `PhotoLab-debug` artifact(`app-debug.apk` 23,633,545 bytes, sha256 `c7aa7319023834479edfc65186385d8604ce952eaeccbdb00435cd215820aa93`, `downloads/PhotoLab-build-52975861764/app/build/outputs/apk/debug/app-debug.apk`) 업로드.
- 빌드된 APK AndroidManifest 권한 확인: `READ_EXTERNAL_STORAGE`(maxSdk 32), `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED` 4종뿐(DEV12과 동일). INTERNET, MANAGE_EXTERNAL_STORAGE, WRITE_EXTERNAL_STORAGE, ACCESS_NETWORK_STATE 없음. dex에 `createTrashRequest` 포함, `createDeleteRequest` 없음. 버전 문자열 `0.1.0-dev13`. 소스 정적 grep 결과 삭제 API는 `DocumentsContract.deleteDocument`(FileDupScanner, 사용자가 체크+2단계 경고 확인한 일반 파일 전용) 1곳뿐이며 `File.delete`/`ContentResolver.delete` 없음.

JVM 단위 테스트 **141개 / 17개 클래스 — 141 PASS, 0 failures, 0 skipped** (CI HTML 리포트 기준): 기존 121개 + 신규 20개
- **FileDupCoreTest 8 (신규)**: 동일 크기 1차 후보 필터(양수·2개 이상만, 0바이트 제외, 단독 크기 제외) · 크기+SHA-256 그룹화(다른 해시·다른 크기 비그룹, 0바이트/빈 해시 무시, key=`크기:해시`) · 보존 추천(`photo (1).jpg`/`복사본`/`copy` 표시가 있어도 원본 우선) · 짧은 경로 → 최신 수정일 → 안정 URI 우선순위 · `keepUri` 사용자 선택/오래된 선택 시 추천 폴백 · 삭제 후보는 명시 체크만·보존 파일은 체크해도 제외 · 확보 용량·`applyDeleted`(2장 미만 그룹 제거, 보존 소실 시 다음 추천 승계) · 확장자 뱃지 대문자·경계.
- **StorageStatsCoreTest 6 (신규)**: TOP 50 크기 내림차순·상한·0바이트/0 이하 limit 제외 · 동률 시 안정 ID 정렬 · 월별 합산·개수·최신 월 우선·날짜 없는 항목 제외 · `monthKey` 제로패딩 및 타임존 경계(UTC 12/31 23:30 → 서울 2027-01) · `totalBytes`/`maxMonthBytes`/`monthLabel`/`barFraction`(0, 최소 3%, 상한 1.0) · `StorageItem.key` 사진/동영상 분리(`i:`/`v:`).
- **QualityCoreTest 6 (신규)**: `toGray` 박스 평균 리샘플(128→64 반반 이미지 0/255, 흰색 255, 잘못된 입력 예외) · 평탄(분산 0)·저진폭 사인파(임계값 미만)=흐림 후보 vs 체커보드(분산 >1000)=선명 · 어두운(20)/밝은(200) luma 구분·임계값 경계(엄격 `<`) · 스크린샷 경로/파일명 판별(`Screenshots/`, `Screenshot_`, `스크린샷/`, 카메라 사진 제외) · 30일/90일 경과 판정(경계 30일·91일·29일, 날짜 0/미래 0일, 카메라 사진 제외) · 필터별 선택·개수 및 `blurry`/`dark`/`key`/안내 문구.

NOT_RUN / 미검증: S25 실기기 DEV13 설치·홈 `정리 도구` 3개 진입·뒤로가기, SAF 폴더 선택(`OpenDocumentTree`)·재귀 탐색·해시 진행률·중단, 체크박스 기본 0개·보존 라디오 변경 시 체크 해제·2단계 경고 다이얼로그·실제 `DocumentsContract.deleteDocument` 삭제/실패(읽기 전용 매체·클라우드 제공자), 월별 막대 차트·TOP 50 썸네일·`createTrashRequest` 연속 배치·취소, B컷 분석(`loadThumbnail` 9,000장 성능·실제 사진 오탐/정확도·임계값 보정), 390dp 폭 넘침, 30,000장 성능, 릴리스 서명. FileDupCore/StorageStatsCore/QualityCore는 순수 Kotlin JVM 로직만 검증하며 Android SAF·MediaStore·`deleteDocument`·`createTrashRequest`·`loadThumbnail` 실제 동작은 미검증.

## DEV14
CI 실행: GitHub Actions `Photo Lab Android build` run 52978995889 (커밋 `6cde281`), `workflow_dispatch`, `conclusion: success`.
- `gradle --no-daemon testDebugUnitTest assembleDebug lintDebug` 통과. lint **0 errors, 13 warnings**(DEV13과 동일 항목: InlinedApi 3, OldTargetApi, GradleDependency 7, DataExtractionRules, MissingApplicationIcon — 신규 경고 없음).
- `apksigner verify` 통과, `APK_SHA256.txt` 생성, `PhotoLab-debug` artifact(`app-debug.apk` 111,679,544 bytes, sha256 `de81e5ac6057d8be12ac1727c3f0dddd25da5589fe25fcdff1d25ba7df857d3d`, `downloads/PhotoLab-build-52978995889/app/build/outputs/apk/debug/app-debug.apk`) 업로드. DEV13 APK 23,633,545 bytes 대비 +88,045,999 bytes(번들 ML Kit 네이티브 라이브러리 4 ABI·번들 모델·dex 증가).
- 빌드된 APK AndroidManifest 권한 확인(`aapt dump permissions` + 바이너리 매니페스트 문자열 검사): `READ_EXTERNAL_STORAGE`(maxSdk 32), `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED` 4종 + androidx 내부 `com.photolab.personal.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`뿐. **`INTERNET` 0건, `ACCESS_NETWORK_STATE` 0건, `MANAGE_EXTERNAL_STORAGE` 0건, `WRITE_EXTERNAL_STORAGE` 0건.**(ML Kit 전이 AAR `vision-internal-vkp:18.2.3`·`transport-backend-cct:2.3.3`·`transport-runtime:2.2.6`의 매니페스트가 `INTERNET`/`ACCESS_NETWORK_STATE`를 선언하지만 `AndroidManifest.xml`의 `tools:node="remove"`로 병합 제거됨. `BIND_JOB_SERVICE`·`DUMP`는 각 컴포넌트의 `android:permission` 속성으로 요청 권한 아님.) dex에 `com/google/mlkit/vision/label/ImageLabeling`, `com/google/mlkit/vision/face/FaceDetection`, `PhotoClassifier`, `CategoryScreen`, `createTrashRequest`, 버전 문자열 `0.1.0-dev14` 포함, `createDeleteRequest` 없음. 소스 삭제 API는 `DocumentsContract.deleteDocument`(FileDupScanner, 기존 SAF 전용) 1곳뿐이며 `File.delete`/`ContentResolver.delete` 없음.
- 참고: 컴파일 전 로컬 임시 툴체인(JDK 17·Android SDK 35·Gradle 8.9)에서도 `testDebugUnitTest`(167 PASS)·`assembleDebug`·`lintDebug` 통과와 동일한 권한 목록을 확인한 뒤 푸시.

JVM 단위 테스트 **167개 / 18개 클래스 — 167 PASS, 0 failures, 0 skipped** (CI HTML 리포트 기준): 기존 141개 + 신규 26개
- **PhotoCategoryTest 26 (신규)**: 임계값 상수(라벨 0.5 / 아기 0.55 / 눈 감음 0.35) · 얼굴 검출만으로 인물·얼굴 없으면 기타 · 인물 라벨(Person/Selfie/Portrait/Crowd/People/Human/Face)·신뢰도 경계(0.49 제외, 0.5 포함) · 눈 감음은 얼굴이 있을 때만 `PEOPLE + SMILE_CLOSED_EYES`(얼굴 0이면 기타, 눈 뜨면 인물만) · 아기 후보 신뢰도 경계(0.54 미달·0.55 정확히·0.9 통과·0.49 무시) 및 Baby/Toddler/Infant/Child/Newborn/Kid 키워드 · 아기 후보는 항상 `PEOPLE` 동반·enum 순서 · 풍경 라벨 12종 · 음식 라벨·다중 단어("Fast food restaurant", "Ice cream") · 반려동물 라벨 6종 · 문서 라벨·"Business card"·"Notebook"은 book 아님(토큰 매칭) · 물건 라벨 10종 · 미인식 고신뢰 라벨은 `OBJECT` · 저신뢰·빈 라벨은 `OTHER` · 스크린샷 경로/파일명 9종 경계(대소문자·한글·screen_shot/screen-shot) · 스크린샷은 `OBJECT`로 대체되지 않고 다른 태그와 공존 · 다중 태그(얼굴+눈감음+Sky+Dog+Baby)와 선언 순서 · 카테고리별 장수 합산(멀티 태그 각각 집계·없는 카테고리 null·빈 목록) · 카테고리별 용량 합산·총 용량(멀티 태그 각각 합산·0바이트) · `summarize` 건수 내림차순→enum 순·최신 촬영일 커버·0건 카테고리 제외·빈 목록 · `filter` 전체/카테고리별·최신 촬영일→수정일→id 정렬 · `selectedBytes`(선택+없는 ID 무시+빈 세트) · `confidenceFor` 최고 신뢰도·미지원 카테고리 null·아기 0.55 미만 null · `tagText` 8종(얼굴 수·라벨%=반올림·아이 후보%·풍경%·문서%·눈 감음·스크린샷) · `percent` 반올림·0~100 클램프 · `isCandidate`는 아기 후보/눈 감음만 · 라벨·shortLabel 10종·안내 문구(`라벨 후보`, `기본 라벨…오탐`, `꼭 확인 후 선택`).

NOT_RUN / 미검증: S25 실기기 DEV14 설치·번들 ML Kit 최초 실행·권한 경계·9,000장 실제 분류 시간/배터리/발열, 320px 썸네일 얼굴·눈 감음·아기 라벨 실제 정확도/오탐, 실시간 카운트·중단 후 부분 결과·캐시 재진입·분류 후 OS 휴지통 확인창 연속 배치/갤러리 복구, 라이트박스·플로팅 바·3열 그리드 390dp 실측, 권한 제거 상태에서 ML Kit telemetry 경로의 비정상 종료 여부(정적 바이트코드 분석상 `DefaultScheduler` catch로 무해). `PhotoCategoryRules`는 순수 Kotlin JVM 로직만 검증하며 `PhotoClassifier`(ML Kit 실행)·`CategoryCache`(org.json)·`CategoryScreen`(Compose) 실제 동작은 미검증.

## DEV15
CI 실행: GitHub Actions `Photo Lab Android build` run 53059825729 (커밋 `26bbb2f`), `workflow_dispatch`, `conclusion: success`.
- `gradle --no-daemon testDebugUnitTest assembleDebug lintDebug` 통과. lint **0 errors, 14 warnings**(InlinedApi 3, GradleDependency 7, ChromeOsAbiSupport 1 — arm64 전용 ABI 필터로 신규, DataExtractionRules, MissingApplicationIcon, OldTargetApi).
- `apksigner verify` 통과, `APK_SHA256.txt` 생성, `PhotoLab-debug` artifact(`app-debug.apk` **55,357,532 bytes**, sha256 `0a831b549b2d7748152b4d0c4842271471b5889252376a1d72274ec8a87ff283`, `downloads/PhotoLab-build-53059825729/app/build/outputs/apk/debug/app-debug.apk`) 업로드. DEV14 111,679,544 bytes 대비 **-56,322,012 bytes(-50.4%)** — `defaultConfig.ndk.abiFilters = [arm64-v8a]`로 x86/x86_64/armeabi-v7a 네이티브 제거.
- 빌드된 APK 확인(`aapt2 dump permissions`·`aapt2 dump xmltree`·`aapt2 dump badging`): versionCode `15`, versionName `0.1.0-dev15`, `native-code: 'arm64-v8a'`. `lib/`에는 `arm64-v8a`만 존재(3개 `.so`, 비압축 18.62MB). 권한은 `READ_EXTERNAL_STORAGE`(maxSdk 32), `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`, **`MANAGE_EXTERNAL_STORAGE`** + `com.photolab.personal.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`뿐 — **`INTERNET` 0건, `ACCESS_NETWORK_STATE` 0건, `WRITE_EXTERNAL_STORAGE` 0건.** dex에 `FileDupScope`·`FileDupScanner`·`createTrashRequest` 포함, `createDeleteRequest` 없음, `0.1.0-dev15` 포함. 참고: 푸시 전 로컬(JDK 17·Android SDK 35·Gradle 8.9 임시 구성)에서도 `testDebugUnitTest`(171 PASS)·`assembleDebug`·`lintDebug` 통과와 동일 권한 목록 확인.

JVM 단위 테스트 **171개 / 18개 클래스 — 171 PASS, 0 failures, 0 skipped** (CI HTML 리포트 기준): 기존 167개 + 신규 4개
- **FileDupCoreTest +4 (총 12)**:
  - `excludesSystemFoldersAndHiddenCaches`: `isExcludedDirName`이 `Android`/`android`/`ANDROID`, `.thumbnails`, `.Trash`, `.cache`, `LOST.DIR`를 제외하고 `Download`/`Documents`/`Pictures`/`DCIM`은 허용. `isExcludedPath`가 `Android/`·`Android/data/`·`Android/data/...`·`Android/obb/`·`.thumbnails/`·`DCIM/.thumbnails/...`·`.Trash/...`를 제외하고 `Download/sub/`·`DCIM/Camera/`·`Documents/android-notes/`·빈 경로는 허용.
  - `scopeFilterAcceptsOnlyDownloadOrWholeInternalStorage`: `DOWNLOAD`는 `Download/` 하위만 허용(`Documents`, 비슷한 이름 `Downloads`, 루트 자체, `.thumbnails`, `Android/data` 제외). `INTERNAL`은 루트 아래 전체 허용하되 `Android/data`·`Android/obb`·`DCIM/.thumbnails`·`.Trash`·타 볼륨(`/storage/ABCD-1234`) 제외, 루트 끝 슬래시 정규화. `SAF`는 상대 경로에서 시스템 폴더만 제외, 빈 경로 거부.
  - `fileUriPathAndConfirmedTargetsNeverIncludeKeptOrUnchecked`: `file://` URI의 `%20` 디코딩(`/storage/emulated/0/Download/a b.pdf`), `content://`는 null, `isFileUri` 구분. `confirmedTargets`가 요청 목록에 보존 파일·미체크 파일·비멤버·없는 파일이 섞여도 체크된 비보존 항목만 반환, 중복 요청 축소, 기본(체크 0개)은 요청이 있어도 빈 목록, 보존을 바꾸면 이전 보존 파일이 체크 시 삭제 대상.
  - `extensionCategoriesAndGroupFilter`: 확장자 카테고리 매핑(PDF/TXT/HWP→문서, JPG/HEIC→이미지, MP4/MKV→영상, ZIP/APK→압축, BIN/확장자 없음→기타), `filterGroups`가 그룹 구성원 중 하나라도 카테고리에 맞으면 그룹 유지(혼합 확장자 그룹 포함), `groupCategoryCounts` 6종 카운트, 빈 목록.
- (기존) PermissionPolicy 14, SessionPolicy 7, RevisionPolicy 6, ExactCore 9, VisualCore 6, SimilarCore 7, ReviewGroupKey 6, ImageFixture 7, CollectionChangePolicy 8, FailureMessage 4, DisplayFormat 12, SnapshotBackup 13, TrashPolicy 17, VideoCore 5, FileDupCore(DEV13 8), StorageStatsCore 6, QualityCore 6, PhotoCategory 26.

NOT_RUN / 미검증: S25 실기기 DEV15 설치(55.4MB APK)·`모든 파일 접근 허용하기` 설정 이동/복귀 후 `ON_RESUME` 상태 갱신·`Download 전체`/`내장 메모리 전체` 실제 탐색 시간과 진행률·`탐색 중단`·시스템 폴더(`Android/data`·`.thumbnails`·`.Trash`) 자동 제외 실동작·`File.delete()` 삭제/실패(권한 철회·읽기 전용)와 MediaStore 반영·SAF 옵션 하위 호환·확장자 필터 칩 390dp·100,000개/깊이 16 한도·`일부 폴더 생략` 안내. `FileDupCore`/`FileDupScanner`의 순수 로직만 JVM으로 검증하며 Android `Environment.isExternalStorageManager()`·설정 인텐트·`java.io.File` 실제 파일 시스템·`File.delete()`·`DocumentsContract.deleteDocument` 동작은 미검증.

## DEV16
CI 실행: GitHub Actions `Photo Lab Android build` run 53064679924 (커밋 `159aee1`), `workflow_dispatch`, `conclusion: success`.
- `gradle --no-daemon testDebugUnitTest assembleDebug lintDebug` 통과. lint **0 errors, 17 warnings**(InlinedApi 3, GradleDependency 10 — `androidx.media3:media3-transformer/effect/common:1.5.1` 3건 포함, ChromeOsAbiSupport 1, DataExtractionRules 1, MissingApplicationIcon 1, OldTargetApi 1). Media3 `@UnstableApi` 사용부는 `VideoCompressor` 클래스의 `@androidx.annotation.OptIn(UnstableApi::class)`로 해소(초기 lint 오류 54건 → 0건).
- `apksigner verify` 통과(APK Signature Scheme v2), `APK_SHA256.txt` 생성, `PhotoLab-debug` artifact(`app-debug.apk` **61,872,028 bytes**, sha256 `a418b980d223fef88b7dfbc8a710c2cca779bdd2130ba1f3b33c5b43163139b5`, `downloads/PhotoLab-build-53064679924/app/build/outputs/apk/debug/app-debug.apk`) 업로드. DEV15 55,357,532 bytes 대비 **+6,514,496 bytes(+11.8%)** — Media3 Transformer/Effect/Common 1.5.1 및 의존성 추가.
- 빌드된 APK 확인(`aapt2 dump permissions`·`aapt2 dump badging`·dex 문자열 검사): versionCode `16`, versionName `0.1.0-dev16`, `native-code: 'arm64-v8a'`, `lib/`에는 `arm64-v8a`만 존재(3개 `.so`, 비압축 19,520,192 bytes). 권한은 `READ_EXTERNAL_STORAGE`(maxSdk 32), `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`, `MANAGE_EXTERNAL_STORAGE` + `com.photolab.personal.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`뿐 — **`INTERNET` 0건, `ACCESS_NETWORK_STATE` 0건, `WRITE_EXTERNAL_STORAGE` 0건.**(Media3 AAR 매니페스트가 추가하는 `ACCESS_NETWORK_STATE`는 기존 `tools:node="remove"`로 제거됨. `INTERNET`을 추가하는 Media3 의존성 없음.) dex에 `createTrashRequest`·`androidx/media3/transformer/Transformer`·`ScaleAndRotateTransformation`·`VideoCompressor`·`Movies/PhotoLabCompressed/`·`0.1.0-dev16` 포함, `createDeleteRequest` 없음. 소스 삭제 API는 `DocumentsContract.deleteDocument`(FileDupScanner, 체크 + 2단계 경고 후 항목만)뿐이며 신규 삭제 API 없음.
- 참고: 컴파일 전 로컬 임시 툴체인(JDK 17·Android SDK 35·Gradle 8.9)에서도 `testDebugUnitTest`(180 PASS)·`assembleDebug`·`lintDebug`(0 errors)·로컬 APK 권한 확인 후 푸시.

JVM 단위 테스트 **180개 / 19개 클래스 — 180 PASS, 0 failures, 0 skipped** (CI HTML 리포트 기준): 기존 171개 + 신규 9개
- **VideoCompressCoreTest 7 (신규 클래스)**:
  - `presetsMatchTheDeviceSettings`: 프리셋 3종 라벨(`균형 · 1080p H.265`/`최대 절약 · 720p H.265`/`원본 해상도 · H.265`)·fileKey(`balanced1080`/`small720`/`archive`), BALANCED maxEdge 1080·비트레이트 4~6 Mbps, SMALL maxEdge 720·2~3 Mbps, ARCHIVE maxEdge null·비트레이트 >0, 추천은 BALANCED만, 출력 경로 `Movies/PhotoLabCompressed/`·MIME `video/mp4`·HEVC `video/hevc`/H.264 `video/avc`/AAC `audio/mp4a-latm` 상수.
  - `outputFileNameKeepsBaseAndAddsPresetSuffix`: `VID_20260101.mp4`→`VID_20260101_compressed_balanced1080.mp4`, 확장자 없는 `clip`→`clip_compressed_small720.mp4`, 다중 점 `a.b.c.MOV`→`a.b.c_compressed_archive.mp4`, `/`·`?` 치환(`my_vid_eo_compressed_balanced1080.mp4`), `.mkv`→`movie_compressed_archive.mp4`, 공백 이름→`video_compressed_small720.mp4`, 앞 점 제거(`hidden_compressed_balanced1080.mp4`), 120자 이름→80자 base + 접미사.
  - `savingsMathFormatsAndBenefitJudgment`: 420.5MB→98.2MB에서 savedBytes·savedPercent≈76.6·`-76.6%`·`322.3 MB`·beneficial=true, 1바이트 절감도 beneficial, 같은 크기/더 큰 압축본은 beneficial=false·`절감 없음`·`0 B`(음수 절감률), 0/음수 입력 클램프·비beneficial.
  - `rotationSwapsDisplayOrientation`: `isRotatedQuarterTurn`(90·270·-90·450=true, 0·180·360=false), 회전 90에서 표시 가로/세로 스왑, 같은 긴 변(1920) 스케일 0.5625, targetSize 세로 608×1080 vs 가로 1080×608.
  - `scaleFactorCapsLongEdgeAndNeverUpscales`: 3840×2160→1080/3840·720/3840·ARCHIVE 1.0, 1920×1080→0.5625, 960×540→BALANCED 1.0·SMALL 0.75, 720×404 SMALL 1.0, 0×0 방어 1.0.
  - `targetSizeRoundsToEvenAndNeverUpscales`: 3840×2160→1080×608/720×404/3840×2160, 1920×1080→1080×608/720×404, 1280×720 ARCHIVE 유지, 960×540 BALANCED 유지(업스케일 없음), 640×480 SMALL 유지, 1081×1000→1080×998(짝수 내림), 세로 UHD 2160×3840→608×1080, 0 크기→0×0.
  - `durationLabelFormatsMinutesAndHours`: 0·음수→`-`, 999ms→`0:00`, 42초→`0:42`, 187초→`3:07`, 3599초→`59:59`, 3723초→`1:02:03`.
- **QualityCoreTest +1 (총 7)**: `screenshot180And365DayFiltersUseExactBoundaries` — 정확히 180일은 180일+·179일 제외·180일은 365일+ 아님·364일은 180일+만·365일/400일은 365일+·카메라 사진 제외·날짜 0 제외, 필터 목록(180일+: s180/s364/s365, 365일+: s365, 90일+: s179 포함 4장), 칩 순서·라벨 6종, 상수 180/365. 기존 `filterSelectsMatchingItemsAndCounts`에 180/365일 빈 결과 확인 추가.
- **FileDupCoreTest +1 (총 13)**: `selectAllNonKeepNeverIncludesKeptFiles` — 기본 보존(추천) 기준 PDF 3개·영상 2개 그룹에서 보존 URI 제외 전부 선택, 카테고리 필터(문서/영상/이미지 빈 결과), 빈 목록, 사용자 지정 보존(a2) 시 이전 보존(a1)이 선택되고 a2는 미포함, 선택 결과를 `checkedToDelete`·`confirmedTargets`에 넣어도 보존 파일 미포함·요청 목록에 보존이 섞여도 제외·바이트 합계(1000+1000+5000).
- (기존) PermissionPolicy 14, SessionPolicy 7, RevisionPolicy 6, ExactCore 9, VisualCore 6, SimilarCore 7, ReviewGroupKey 6, ImageFixture 7, CollectionChangePolicy 8, FailureMessage 4, DisplayFormat 12, SnapshotBackup 13, TrashPolicy 17, VideoCore 5, FileDupCore(DEV15 12), StorageStatsCore 6, QualityCore(DEV15 6), PhotoCategory 26.

NOT_RUN / 미검증: S25 실기기 DEV16 설치(61.9MB APK)·4개 화면 `전체 선택/해제` 390dp 배치·`보존 유지 · 나머지 전체 선택` 후 보존 파일 미체크·2단계 경고 삭제·스크린샷 `180일+`/`365일+` 개수·동영상 압축 3종 프리셋 실제 변환 시간/발열/배터리/H.265 지원·H.264 폴백·`content://` 입력·회전 영상 처리·`Transformer.getProgress` 진행률·`압축 취소` 후 임시 파일 정리·`Movies/PhotoLabCompressed/` 저장 파일 갤러리 표시·전후 용량 비교/절감률 정확도·`원본 휴지통 이동` 후 30일 복구·압축본이 더 클 때 경고/버튼 비활성, S25 실기기 DEV15~11 기존 항목.

## DEV17
CI 실행: GitHub Actions `Photo Lab Android build` run 53084830542 (커밋 `7f76678`), `workflow_dispatch`, `conclusion: success` (https://github.com/jh9098/Photo-Lab/actions/runs/53084830542).
- `gradle --no-daemon testDebugUnitTest assembleDebug lintDebug` 통과. lint **0 errors, 17 warnings**(InlinedApi 3 — `READ_MEDIA_IMAGES`/`READ_MEDIA_VISUAL_USER_SELECTED`/`READ_MEDIA_VIDEO` 기존 3건, GradleDependency 10 — `org.tensorflow:tensorflow-lite:2.16.1` 최신 2.17.0 안내 포함, OldTargetApi 1, ChromeOsAbiSupport 1, DataExtractionRules 1, MissingApplicationIcon 1) + Information 15(`AutoboxingStateCreation`).
- `apksigner verify` 통과(APK Signature Scheme v2, CI는 기본 debug 키 — `Signer #1 certificate DN: C=US, O=Android, CN=Android Debug`), `APK_SHA256.txt` 생성, `PhotoLab-debug` artifact(`app-debug.apk` **70,107,126 bytes**, sha256 `f3c4453cab1072adc8b9c939ff7b795fa765a4f5eb4f8df11f95a70d6143123c`, `downloads/PhotoLab-build-53084830542/app/build/outputs/apk/debug/app-debug.apk`) 업로드. DEV16 61,872,028 bytes 대비 **+8,235,098 bytes(+13.3%)** — 얼굴 임베딩 모델 4,500,984 bytes(비압축 저장) + `lib/arm64-v8a/libtensorflowlite_jni.so` 3,401,672 bytes(비압축) + 코드·dex.
- 빌드된 APK 확인(`aapt2 dump badging/permissions`, `.so`·에셋·dex 문자열 검사): versionCode `17`, versionName `0.1.0-dev17`, `native-code: 'arm64-v8a'`, `lib/arm64-v8a` 4개 `.so`(`libandroidx.graphics.path.so` 10,096 · `libface_detector_v2_jni.so` 8,520,960 · `libmlkitcommonpipeline.so` 10,989,136 · `libtensorflowlite_jni.so` 3,401,672). 권한은 `READ_EXTERNAL_STORAGE`(maxSdk 32), `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`, `MANAGE_EXTERNAL_STORAGE` + `com.photolab.personal.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`뿐 — **`INTERNET` 0건, `ACCESS_NETWORK_STATE` 0건, `WRITE_EXTERNAL_STORAGE` 0건.** APK 안 `assets/face/intel0095_float32.tflite` 4,500,984 bytes, SHA-256 `0dd1addf3b165e61b1f1a1a957eeeaf1b9ce0c33472d48faa52b92a4fc9a83a0`(배포 릴리스와 동일). dex에 `createTrashRequest`·`org/tensorflow/lite/Interpreter`·`FaceClusterCore`·`FaceGrouper`·`FaceGroupScreen`·`FaceClusterCache`·`intel0095_float32.tflite`·`0.1.0-dev17` 포함, `createDeleteRequest` 0건(신규 삭제 API 없음).
- 로컬 검증(임시 툴체인 JDK 17 + Android SDK 35 + Gradle 8.9): `testDebugUnitTest`(204 PASS)·`assembleDebug`·`lintDebug`(0 errors) 통과. 고정 서명 설정 빌드 확인: `PHOTOLAB_KEYSTORE_*` 환경변수 제공 시 로그 `PhotoLab signing: fixed key (alias=photolab, file=photolab-release.p12)`, `apksigner` 인증서 `CN=Photo Lab, OU=Personal, O=PhotoLab, C=KR` SHA-256 `7780b35757f4db0054bdf6d448e4e5d1e15df9eed1453aa0149974fd4d232590`(생성한 `photolab-release.p12`와 일치). 환경변수가 없으면 `PhotoLab signing: default debug key (...)`)로 폴백.
- 고정 서명 키: `downloads/photolab-signing/photolab-release.p12`(PKCS12, alias `photolab`, RSA 2048, ~2054-05-19까지), `signing.properties`(0600), `photolab-release.p12.b64`, `setup-github-secrets.sh`, `keystore.sha256`(`cbdcec7b...af9b4`), 고정 키로 로컬 서명한 `PhotoLab-0.1.0-dev17-fixedsigned.apk`(70,158,333 bytes, sha256 `509a03cc1ad9974edad188b06d8cf8d91e27286bd1cc9cf70a0a66b52789d6b5`, versionCode 17, 권한 동일, `apksigner` 인증서 `CN=Photo Lab...`). 저장소에 키·비밀번호 파일 없음(`.gitignore`: `*.jks`, `*.keystore`, `*.p12`, `signing.properties`). GitHub App 토큰은 `GET /actions/secrets/public-key` 403, 워크플로 파일 push는 `without workflows permission`으로 거부 → `.github/workflows/android.yml` 미변경, `downloads/PhotoLab-workflow-android-dev17.proposed.yml`와 사용자 절차 문서 제출.

JVM 단위 테스트 **204개 / 21개 클래스 — 204 PASS, 0 failures, 0 skipped** (CI HTML 리포트 기준): 기존 180개 + 신규 24개
- **FaceClusterCoreTest 22 (신규 클래스)**:
  - `l2NormalizeProducesUnitVectorAndKeepsDirection`: 3-4-5 벡터 → 단위 벡터(0.6, 0.8), 0벡터는 0 유지(NaN 없음).
  - `cosineMatchesKnownAnglesAndIsSafeOnDegenerateInput`: 동일 1·직교 0·반대 -1·0.6/0.8=0.6, 빈 벡터·차원 불일치·0벡터 0, 비정규화 입력도 실제 코사인.
  - `isUsableFaceRejectsTinyBackgroundFaces`: 1024px에서 60px 제외·62px 허용(6% 경계), 작은 썸네일 32px 절대 하한, 0/음수 방어.
  - `thresholdPresetsKeepDocumentedDefault`: `DEFAULT 0.58`, `LOOSE < DEFAULT < STRICT`, `fromName` 폴백, 라벨 `넓게/기본/엄격`.
  - `emptyInputYieldsNoClusters`: 빈 목록·얼굴 없는 사진 → 클러스터 0.
  - `singleFaceStartsOneClusterWithUnitCentroid`: 1명 → id 1, 단위 centroid, 키 `p1#0`, faceIndex 0, 박스 면적 0.04.
  - `similarFacesMergeDistantFacesSplitByThreshold`: 코사인 0.80 두 얼굴 → 0.58에서 1명 병합, 0.85에서 2명 분리.
  - `differentPeopleAreSeparatedAtDefaultThreshold`: 직교 4명(각 ±noise 0.75) → 0.58에서 4클러스터, 교차 병합 0.
  - `greedyCentroidKeepsGrowingWithEachMemberAndComparesToCentroid`: 3얼굴 1클러스터, centroid = 정규화 평균, 다중 얼굴 사진 faceIndex 보존(`p1#0`,`p1#1`,`p2#0`).
  - `multiFacePhotoContributesToSeveralPeopleButCountsOnce`: 단체 사진 1장이 두 인물에 각각 포함, 클러스터별 photoCount는 중복 제거.
  - `invalidVectorsAreSkipped`: 차원 불일치·0벡터는 건너뛰고 원래 faceIndex(2) 키 유지.
  - `representativePrefersLargestFaceBox`: 대표 얼굴 = 가장 큰 박스.
  - `displayNamesUsesSavedNameOrUnnamedOrdinal`: `이름 없음 1..3`, 이름 지정 시 미지정 번호만 다시 1,2.
  - `labelClusterAssignsRenamesAndClearsEveryMember`: 이름 저장(공백 제거)·다른 인물 라벨 유지·빈 이름으로 해제.
  - `nameForClusterUsesMajorityVote`: 2:1 다수결, 동률은 먼저 나온 이름.
  - `namesFollowThePersonAfterReclusteringAndNewPhotos`: 새 사진 합류 시 이름 승계, 삭제(휴지통) 후에도 남은 사진이 이름 유지, 사진이 모두 사라지면 라벨 정리.
  - `pruneLabelsAndWithoutPhotosDropStaleEntries`: 사라진 얼굴·인덱스 초과·없는 사진·공백 키 제거, `withoutPhotos`가 사진·라벨 동시 정리.
  - `reusablePhotoRequiresMatchingRevision`: revision 일치만 캐시 재사용, 파일 변경·새 사진은 미사용, null 캐시.
  - `int8QuantizationRoundTripsWithHighCosineSimilarity`: 256차원 int8 왕복 코사인 > 0.999, 재정규화 단위 노름.
  - `cacheRoundTripPreservesPhotosFacesLabelsAndMetadata`: 형식/버전/저장시각, 사진 3장(얼굴 0·1·2개), revision, 박스 좌표, 임베딩 코사인 > 0.998, 한글·따옴표·백슬래시·줄바꿈 라벨 왕복.
  - `decodeCacheRejectsForeignOrCorruptedData`: null/빈 문자열/비JSON/배열/다른 형식/버전 99/필드 누락/중복 ID/짧은 벡터(128바이트)/잘못된 base64/박스 3개/뒤에 붙은 문자 거절, 빈 사진 목록은 허용.
  - `labelsSurviveCacheRoundTripAfterReclusterAndRename`: 클러스터→이름→캐시 왕복→재클러스터 후 `하은` 유지·미지정은 `이름 없음 1`, 엄격 임계값에서도 이름 유지.
- **FaceModelAssetTest 2 (신규 클래스)**: 번들 에셋 `assets/face/intel0095_float32.tflite` 존재·크기 4,500,984·SHA-256 `0dd1addf...9a83a0`·`TFL3` 매직 확인 / `MODEL_LICENSE.md`에 같은 해시·`Apache License 2.0`·`face-reidentification-retail-0095` 기록 확인.
- (기존) PermissionPolicy 14, SessionPolicy 7, RevisionPolicy 6, ExactCore 9, VisualCore 6, SimilarCore 7, ReviewGroupKey 6, ImageFixture 7, CollectionChangePolicy 8, FailureMessage 4, DisplayFormat 12, SnapshotBackup 13, TrashPolicy 17, VideoCore 5, FileDupCore 13, StorageStatsCore 6, QualityCore 7, PhotoCategory 26, VideoCompressCore 7.
- 모델·임계값 외부 실측(개발 환경, JVM 테스트 아님): Wikimedia Commons 인물 사진 21장(4명) → YuNet 얼굴 검출 + 앱과 같은 눈 정렬(ArcFace 112→128) + intel0095 임베딩. 같은 사람 45쌍 코사인 최소 0.329·중앙값 0.767·최대 0.985(0.6 이상 39/45), 다른 사람 165쌍 최대 0.209·평균 0.031. 임계값 0.58에서 Greedy Centroid 5클러스터(정답 4명)·순도 1.000(오병합 0), 0.45→5클러스터, 0.68→같은 사람 병합률 82%. → 기본 0.58 근거.

NOT_RUN / 미검증: S25 실기기 DEV17 설치(70.1MB APK)·`인물 묶기` 첫 스캔 시간/발열/배터리(수천 장에서 ML Kit 정확 모드+얼굴당 TFLite 추론)·실제 가족 사진에서 묶기 정확도(성장·측면·마스크·선글라스 오병합/분리)·원형 아바타 crop 품질·`이름 없음 N` 번호·이름 수정 즉시 반영·임계값 `넓게/기본/엄격` 재묶기·3열 그리드/라이트박스/전체 선택/휴지통 이동 후 30일 복구·재스캔 시 revision 캐시 재사용·취소 후 부분 결과 저장, S25 실기기 DEV16~11 기존 항목, CI 고정 서명(Secrets 등록·워크플로 교체 후 `CN=Photo Lab` 서명 APK 덮어설치).
