# DEV01
상태: SOURCE_CANDIDATE / BUILD_BLOCKED
구현: Gradle 프로젝트 설정, Compose 3탭 기반, 사진 권한 정책, Room 초기 스키마 및 DAO, 권한 단위 테스트 소스.
미완료: 실제 Gradle 빌드, 테스트 실행, 실기기 권한 검증. DB는 DEV02 연결 예정. 인덱싱/중복 분석 미구현.
환경: Java 21 확인, Android SDK/Gradle 미발견, Gradle 배포 서버 DNS 실패.
결정: AGP 8.7.3, Gradle 8.9 예정, SDK 35, Kotlin 2.0.21, JVM 17은 미검증 후보. Gradle wrapper 바이너리는 확보하지 못해 미포함.
다음: DEV02 전체 인덱싱. 원본 삭제 및 인터넷 권한 금지.

## DEV02
전체 볼륨 조회, 조건부 projection, 500행 upsert, 헤더 검사, 오류 표시, 권한 변경 중단 및 성공 시에만 미발견 행 정리 구현. 단일 트랜잭션으로 실패 시 롤백. 헤더 검사는 전체 파일 무결성을 보장하지 않음. 증분 및 재시작 복구는 DEV03. 미배포 DB 기준 스키마 변경. 실제 빌드 및 기기 시험 미실행.

## DEV03
SOURCE_CANDIDATE: Android 30+ revision fingerprint 기반 헤더 재사용, 100건 단위 영속 캐시, 재시작 시 목록 재대조 및 완료 헤더 재사용, 전체 성공 시 인덱스 원자적 갱신 및 미발견 행 제거, 볼륨 버전/세대 변경 검사, Room 1→2 migration. 부분 권한 및 API29는 헤더 재사용 제외. 전체 메타데이터 재조회 방식이며 진정한 cursor 위치 복구 및 volume_state 영속화는 미구현. 메타데이터 staging은 메모리 사용, 대량 실측 필요. APK 빌드 및 기기 시험 미실행.

## DEV04
Exact SHA-256 streaming engine, size candidate query, pre/post metadata checks, favorite/camera/stable ID recommendation, read-only results screen. Full streaming used for all candidates; partial seek optimization deferred. Results held in memory; persistence and user review selection deferred. Android compile/device unverified.

## DEV05
- pHash/dHash, RGB histogram, aspect ratio, global SSIM-like verification, BK-tree candidate search, exact representative exclusion, read-only pair results implemented.
- 104 standalone Kotlin checks passed (DEV05 시점). Android build/device not run. Compression/resizing real image fixtures not yet tested at DEV05; DEV09에서 합성 PNG 픽스처로 JPEG 재압축·리사이즈·회전·크롭·밝기 한계 검증 추가. Crop/rotation/brightness matching not implemented. Pair results not persisted; group integration pending DEV06. Feature memory scales with image count; worst-case candidate search can be quadratic; 10,000 pair display cap is explicit. Thresholds provisional.

## DEV06
시간 ±120초 및 시각 해시 후보 합집합, B/C 분리, 모든 구성원 간 연결 확인, 최대 30장 그룹, A>B>C 배타 집계 및 메타데이터 보존 추천 구현. A에 포함된 사진은 B/C 그룹 집계에서 제외하되 대표의 후보 관계는 유지. 임계값 .80/.90/.97은 실험값. 실제 사진 정확도, Android 컴파일, 대량 메모리 및 영구 결과 저장 미검증(DEV06 시점). 후보 유형별 10000쌍 제한 유지.

## DEV07
결과 유형별 탭, 썸네일/확대 미리보기, 보존 선택, 전체 권한 분석 기록 저장 및 재열람, 오류 표시, 기록 초기화 구현. 부분 권한 결과는 영구 저장하지 않음. 이전 기록은 최신 결과로 표시하지 않으며 미리보기 차단. 그룹 키는 유형과 멤버 ID 기반으로 파일 내용 변경 시 동일 ID 재사용 위험이 남아 DEV08에서 revision 기반 검증 필요(→ DEV09에서 revision+크기 기반 키로 보완).

## DEV08
Source candidate packaged. Build and device acceptance BLOCKED(DEV08 시점). Android SDK 35, Gradle 8.9 and dependency access required. No APK or release signing verification at DEV08. Real image accuracy and performance remain open. Full rescans reset saved review choices in DEV08(→ DEV09에서 키가 동일한 그룹은 선택 유지, 변경/삭제 그룹만 폐기로 변경).

## DEV09
상태: SOURCE_CANDIDATE / CI_BUILD_GREEN (실기기 미검증)
검증: GitHub Actions `Photo Lab Android build` run 52942081077 (커밋 32e5d01) `success` — `gradle --no-daemon testDebugUnitTest assembleDebug lintDebug` 통과, lint 오류 0(경고만), `apksigner verify` 통과, `PhotoLab-debug` artifact(7,926,538 bytes, 2027-03-31 만료) 업로드. APK 내부 AndroidManifest 권한은 읽기 3종뿐이며 INTERNET/쓰기/위치 관련 권한 없음(빌드된 APK 바이너리에서 확인).
구현:
- revision 기반 그룹 키: `ReviewGroup.groupKey`가 유형 + 정렬된 멤버 ID + 멤버별 revision + 크기를 SHA-256으로 묶음. 같은 미디어 ID로 파일 내용/수정일이 바뀌면 키가 달라져 저장된 보존 선택이 재사용되지 않음. `ExactItem`/`SimilarItem`에 revision 필드 추가, `ReviewStore.save`는 스냅샷의 `rev` 필드를 저장하고 키가 동일한 그룹의 선택만 유지(변경·삭제 그룹은 추천값으로 재검토).
- `SessionPolicy`로 권한 경계·재스캔 stale 규칙 분리: 범위 변경/부분 권한 복귀 시 실행 취소, FULL이 아니면 그룹·이전 기록 숨김, FULL에서만 결과 저장·선택 영속화, 이전 분석 기록은 미리보기·선택 차단. MainActivity가 이 정책을 사용.
- `PhotoIndexer`: 헤더 캐시 조회·저장을 `fullAccess && API 30+`로 제한해 부분 권한·구 API에서 불필요한 캐시 쓰기 제거. Room 스키마 변경 없음(version 2 유지, migration 변경 없음).
- JVM 단위 테스트 58개(8개 클래스) CI 실행·통과, 합성 PNG 픽스처 11개(`tools/make_fixtures.py`)와 순수 Kotlin PNG 디코더로 이미지 변형 한계 테스트 추가.
- 문서: README에 APK 다운로드·설치·S25 실기기 체크리스트, TEST_REPORT에 DEV09 결과 기록.
미완료/한계:
- S25 실기기 설치·권한(전체/부분/철회)·성능(30,000장)·중단·재개 실증 미실행.
- 회전·크롭·밝기 보정 매칭 미지원(합성 픽스처 한계 테스트로만 기록). 실제 갤러리 사진 정확도, Android ImageDecoder 경로 미검증.
- `.github/workflows/android.yml` 개선안(push 트리거, 권한/삭제 API 안전 게이트, test-results 업로드)은 현재 연결된 GitHub App 권한에 `workflows` 쓰기 권한이 없어 저장소에 반영하지 못함. 기존 워크플로(수동 `workflow_dispatch`, unit test + lint + assembleDebug + artifact)는 그대로 동작.
- 릴리스 서명 키·배포 서명 미구성(현재 debug 서명 APK).

## DEV10
상태: SOURCE_CANDIDATE / CI_BUILD_GREEN (S25 실기기 재검증 대기)
실기기 버그(DEV09, `d888d90`, S25): `수집 완료: 9000장` → `헤더 확인 9000장 · 오류 0장 · 재사용 0장` → `해시 검사 830 / 830` 완료 직후 `분석 실패: IllegalStateException`으로 전체 분석 폐기.
원인: (1) `ExactAnalyzer`/`VisualAnalyzer` 종료 시 전역 `MediaStore.getGeneration`/`getVersion` 스냅샷이 초기와 다르면 `error("사진 목록 변경: 다시 분석하세요")`로 IllegalStateException을 던져 9,000장 결과를 통째로 버림. Samsung One UI에서는 카톡 이미지·스크린샷·오디오·다운로드·갤러리 메타데이터 등 다른 앱의 MediaStore 변경만으로도 전역 세대가 올라감(해시 대상 사진이 바뀐 것이 아님). (2) `MainActivity` catch가 예외 클래스명만 표시해 원인 메시지를 숨김.
수정:
- 신규 `data/CollectionChangePolicy.kt`(순수 Kotlin): 볼륨 목록 변경(SD카드/볼륨 탈부착)만 `VOLUMES_CHANGED`로 중단, 볼륨 목록이 같고 version/generation만 바뀐 경우는 `PARTIAL_CHANGE`(경고)로 처리. 안내 문구 상수 `분석 중 사진 목록이 일부 변경됨 · 변경된 항목은 제외됨 · 필요 시 재분석`, 세 단계(index/exact/visual) 변동 플래그를 하나의 안내 문구로 합치는 `notice()`.
- `data/ExactAnalyzer.kt`: 종료 시 전역 getGeneration/getVersion 불일치로 전체 폐기하던 검사 제거. 볼륨 목록이 바뀐 경우에만 `사진 저장 볼륨이 변경됨: 다시 분석하세요`로 중단. 해시 전/후 파일별 메타데이터(`_size`, `date_modified`, `generation_modified`, `generation_added`) 비교로 변경된 개별 파일을 계속 제외(기존 유지). `ExactResult.listChanged` 추가.
- `data/VisualAnalyzer.kt`: 같은 전역 폐기 검사 제거, `VisualResult.listChanged` 추가. 이미지 1장 처리의 catch를 `CancellationException`(재던짐) → `SecurityException`(범위 재확인) → `Exception`(IOException·IllegalArgumentException·IllegalStateException·DecodeException 등)으로 넓혀 디코딩·파일 변경 실패는 개별 오류로 카운트 후 건너뛰기(전체 실패 방지).
- `data/PhotoIndexer.kt`: 커밋 시 전역 generation/version 불일치로 트랜잭션을 롤백하던 검사 제거. 볼륨 목록 변경 시에만 중단하고, 그 외 변동은 `scan()`의 Boolean 반환(경고)으로 전달하며 인덱스는 정상 커밋. 파일별 fingerprint에 version이 포함되어 다음 스캔에서 해당 항목이 재검증됨.
- `MainActivity.kt`: 단계별 상태 표시 정리 — `완전 중복 분석 중` → `해시 검사 X / Y` → `유사 분석 준비 중` → `유사 분석 X / Y` → `분석 완료`. `listNotice`를 홈·결과 탭에 표시. 실패 시 신규 `FailureMessage.describe(e)`로 `분석 실패: <e.message>`(없거나 공백이면 예외 클래스명, 줄바꿈 정리, 160자 초과 시 말줄임) 표시. 제목 `DEV10 · 읽기 전용 분석`, 버전 표기 `0.1.0-dev10`.
- `app/build.gradle.kts`: versionCode 10, versionName 0.1.0-dev10.
- 유지: 원본 삭제·수정 API 없음, INTERNET/쓰기 권한 없음, 권한 변경 시 중단(`checkScope()` → SecurityException), 인덱서 트랜잭션 직전 볼륨 목록·`checkScope()` 재확인, Room 스키마 변경 없음(version 2).
검증: GitHub Actions `Photo Lab Android build` run 52944103982 (커밋 `6ae4d67`) `success` — JVM 단위 테스트 70개/10클래스 전부 PASS(신규 CollectionChangePolicyTest 8, FailureMessageTest 4), lintDebug 0 errors 12 warnings, assembleDebug·apksigner verify 통과.
미완료/한계:
- S25 실기기 재검증(9,000장 재분석 완료, 경고 문구 표시) 미실행.
- 전역 generation 변동이 잦으면 결과가 최신 상태와 조금 다를 수 있어 경고 문구로 재분석을 안내함(개별 파일 단위 검증으로 변경된 항목은 배제).
- VisualAnalyzer는 해시 전/후 메타데이터 비교 없이 디코딩 실패만 건너뜀(기존과 동일). 실제 갤러리 정확도·30,000장 성능·릴리스 서명 미검증.
- S25 실기기 실측(DEV10 `21f4bda`, run `52944613047`): `수집 완료: 9001장` · `헤더 확인 9001장 · 오류 0장 · 재사용 0장` · 약 4분(19:11~19:15 KST) · 배터리 42%→40%. 경고 문구 정상 동작(`분석 중 사진 목록이 일부 변경됨 · 변경된 항목은 제외됨 · 필요 시 재분석`). 검출 결과: 완전 중복 **389그룹 / 778장**, 변형 중복 **82그룹 / 207장**, 유사 사진 **344그룹 / 817장** (총 **815그룹 / 1,802장**). 결과 탭에서 사진 썸네일·보존 선택 정상 노출, 단 `external_primary:19032` 등 ID만 노출되어 가독성 개선 필요 확인 → DEV11에서 해결.

## DEV11
상태: SOURCE_CANDIDATE / CI_BUILD_GREEN (S25 실기기 DEV11 검증 대기)
구현:
- **UI/UX 전면 리디자인** (Compose Material 3, 다크/라이트 시스템 테마): `ui/Theme.kt`, `ui/Components.kt`, `ui/HomeScreen.kt`, `ui/ResultsScreen.kt`, `ui/SettingsScreen.kt`로 UI 컴포넌트 분리, `MainActivity.kt`는 상태·분석 실행·SAF·휴지통 요청 담당.
  - 상단 브랜드 헤더: `Photo Lab` + `읽기 전용` 뱃지 + `v0.1.0-dev11`.
  - 홈 탭: Hero 요약 카드(확보 가능 용량 강조, 상태 배지, 수집 사진/정리 후보, A·B·C 3칸 타일 — 탭하면 해당 결과 유형으로 이동), 큰 액션 버튼(`사진 목록 분석`/`다시 분석`/`중단`), 단계별 프로그레스 바(`사진 목록 수집 중` → `해시 검사 X / Y` → `유사 분석 X / Y`), 경고·오류·정보 배너 카드(`BannerTone`), 권한 안내 카드.
  - 결과 탭: `완전`/`변형`/`유사` 세그먼트 탭(선택 강조 + 그룹 수 배지), 상단 요약 바(`N그룹 · M장`, `약 X.X GB 확보 가능 · 원본 보존 기준`), 그룹 카드(유형·폴더 뱃지, `확보 가능` 용량 + 보존 파일명, 멤버별 라운드 썸네일 72dp, 파일명, `해상도 · 용량 · 촬영일`, `보존 추천`/`보존 선택` 뱃지, 라디오 선택), 탭 시 확대 비교 다이얼로그(같은 그룹 다른 사진 전환·`이 사진 보존`).
  - 설정 탭: 권한·보호 카드(임의/영구 삭제 없음, 사용자 승인 휴지통·30일 복구, 인터넷 권한 없음), 분류 백업 & 복원 카드, 앱 정보 카드(버전 `v0.1.0-dev11 (11)`, 분석 오류, 기록 초기화).
- **사람 친화 메타데이터**: `data/MetaLookup.kt` — Room `media_asset`을 assetId로 조인(`MediaDao.byIds`, 스키마 변경 없음)하고, 없으면 MediaStore를 ID로 직접 조회. 파일명·폴더(라벨 축약)·해상도·용량·촬영일 표시. 이전 스냅샷(DEV10까지, meta 없음)도 이 조회로 표시 가능.
- **분류 백업 & 복원(재분석 방지)**: SAF `ACTION_CREATE_DOCUMENT`(`photolab-backup-YYYYMMDD-HHmm.json`, MIME `application/json`)/`ACTION_OPEN_DOCUMENT` — 추가 저장소 권한 없음. `data/SnapshotBackup.kt`(순수 Kotlin JSON 직렬화·파서): `format`/`version` 검증, 그룹·보존 선택·표시용 메타데이터 포함, 손상·타앱·미지원 버전 파일 안전 거절. `ReviewStore` 스냅샷 저장 포맷(`type`/`ids`/`keep`/`bytes`/`rev`, `groupKey` SHA-256)은 100% 그대로 유지하고 `meta` 키만 추가. 복원 시 `ReviewStore.restore`로 저장하고 결과 탭으로 이동, 즉시 미리보기·보존 선택·휴지통 이동 가능(복원 배너 표시).
- **안전한 휴지통 이동**: `data/TrashPolicy.kt`(순수 Kotlin) + `MainActivity` — API 30+ `MediaStore.createTrashRequest(contentResolver, uris, true)`로 OS 확인창을 띄우고 `ActivityResultContracts.StartIntentSenderForResult`로 `RESULT_OK`일 때만 목록에서 제거. 그룹별 `나머지 N장 휴지통 이동`, 결과 탭 `현재 탭 정리 후보 N장 휴지통 이동`(확보 예상 용량 표시). **보존 선택(keep)은 요청 URI에서 절대 제외**, 1회 최대 100장 배치와 남은 장수 안내, archived/부분 권한/분석 중/API 29는 사유와 함께 비활성화. 취소 시 변화 없음. 영구 삭제(`createDeleteRequest`·`ContentResolver.delete`·`File.delete`) API 없음, 쓰기/인터넷 권한 추가 없음.
- **표시 포맷**: `data/DisplayFormat.kt`(순수 Kotlin) — 용량 포맷(B/KB/MB/GB), 확보 가능 용량 합산(대표 제외), 폴더 라벨(`DCIM/Camera`→카메라, `KakaoTalk`→카카오톡, `Screenshots`→스크린샷, `Download`→다운로드 등), 날짜/시간, 백업 파일명.
- `AppInfo.kt`(버전 상수), `app/build.gradle.kts` versionCode 11 / versionName 0.1.0-dev11, `material-icons-core` 의존성 추가(BOM 관리). Room 스키마 version 2 유지, `AndroidManifest.xml`·`.github/workflows/android.yml` 변경 없음.
- 문서: `AGENTS.md`/`README.md`/`TEST_REPORT.md`의 삭제 금지 문구를 "앱 임의·영구 삭제 금지 · 사용자 승인 기반 공식 휴지통 이동(복구 가능)만 허용"으로 최신화.
검증: GitHub Actions `Photo Lab Android build` run 52949618776 (커밋 `4e6c845`) `success` — JVM 단위 테스트 **97개 / 13클래스 전부 PASS**(신규 DisplayFormatTest 10, SnapshotBackupTest 9, TrashPolicyTest 8), lintDebug 0 errors 12 warnings, assembleDebug·apksigner verify 통과. 빌드된 APK 매니페스트 권한은 읽기 3종뿐이며 INTERNET/쓰기 없음, `createTrashRequest` 포함·`createDeleteRequest` 없음, 버전 문자열 `0.1.0-dev11`.
미완료/한계:
- S25 실기기 DEV11 검증(새 UI, 백업 내보내기→재설치→복원, 휴지통 이동 승인/취소·보존 제외, 갤러리 휴지통 복구) 미실행.
- 휴지통 이동은 OS 확인창을 거치는 비동기 요청이라 앱이 임의로 실행 취소·영구 삭제를 제어하지 않음(의도된 안전 경계). 복원된 백업은 앱 재시작 후에는 기존과 같이 '이전 기록'으로 로드되어 미리보기·선택·휴지통이 다시 잠김(재분석 필요).
- 실제 갤러리 사진 정확도·30,000장 성능·릴리스 서명 미검증(기존과 동일).

## DEV12
상태: SOURCE_CANDIDATE / CI_BUILD_GREEN (S25 실기기 DEV12 검증 대기)
실사용 피드백(DEV11, S25): `"중복은 확실히 잘된다.그리고 100개씩이네 한번에 삭제도넣자. 변형도좋네. 유사는 지울걸 고르게해야할것같기도해. 동영상도 중복찾기잇어야할듯해. 그리고 일반파일도 중복찾기잇어야할듯"` — 완전 중복·변형 중복은 잘 동작함을 확인. 이번 DEV12 범위는 유사(C) 체크박스 + 전체 연속 일괄 휴지통 + 동영상 중복이며, 일반 파일(SAF 폴더) 중복은 다음 DEV13 범위로 보류.
구현:
- **유사 사진(C) 체크박스 모드**: `ReviewGroup.trashIds: Set<String>`(기본 빈 세트) 추가. A/B/동영상은 기존 라디오(보존 1장 → 나머지 자동 후보) 유지, C는 `TrashPolicy.isCheckboxType`으로 체크박스 모드 전환. 기본값 0장(삭제 후보 없음), 카드 행/체크박스 또는 확대 다이얼로그(이미지 탭 또는 `지울 사진으로 선택`/`선택 해제` 버튼)에서 토글. `TrashPolicy.groupCandidates`(C는 명시 체크된 ID만), `tabCandidates`, `checkedCandidates`, `toggleTrash` 추가. 그룹 내 전원을 체크해도 명시 체크한 ID만 후보가 되며 미체크 그룹은 후보 0장. 그룹 버튼 `선택한 N장 휴지통 이동`(0장이면 비활성 + `지울 사진을 체크하세요`), 탭 버튼 동일. C 탭 요약은 `선택한 N장 · 약 X 확보 가능`, Hero 확보 가능 용량도 C는 체크한 사진만 합산.
- **백업/복원·저장 호환**: `ReviewStore` 스냅샷 그룹 JSON에 optional `trash` 배열(C 그룹, 비어 있지 않을 때만 기록), `SnapshotBackup` 그룹 JSON에도 optional `trash` 키(C 그룹만). DEV11 백업(키 없음)은 빈 체크 세트로 안전 로드. 그룹 `key`(type+IDs+revision+size)는 변경 없음(기존 선택 키 100% 호환). 표시 메타에 optional `dur`(동영상 길이 ms) 추가.
- **전체 연속 일괄 휴지통 이동**: `TrashPolicy.startQueue`/`nextBatch`/`progressNotice`/`cancelNotice`/`completeNotice`/`queueNotice`/`batchCount` 순수 상태 기계 추가. 배치 상한은 기존 `MAX_PER_REQUEST = 100` 유지(Binder 안전), 사용자가 `전체 N장 한 번에 휴지통 이동`을 한 번 누르면 `MainActivity`가 큐를 시작해 OS 확인창 `RESULT_OK`마다 목록에서 제거·저장 후 남은 배치가 있으면 다음 OS 확인창을 자동으로 이어서 띄움(`1/3 배치 완료 · 다음 배치 진행 중 (남은 150장)`). 어느 배치에서든 취소하면 즉시 큐 중단(`휴지통 이동이 취소되었습니다 · 100장 완료 · 150장 남음`, 0장이면 `사진은 그대로입니다`), 완료 시 `총 N장 휴지통 이동 완료 · 갤러리 휴지통에서 30일 내 복구할 수 있습니다`. 큐는 메모리 상태(앱 강제 종료 시 남은 배치는 중단, 목록은 이미 승인한 배치만 반영).
- **동영상 중복 찾기(DEV12)**: `AndroidManifest.xml`에 `READ_MEDIA_VIDEO`만 추가(INTERNET/`MANAGE_EXTERNAL_STORAGE`/`WRITE_EXTERNAL_STORAGE` 없음). `PermissionPolicy.videoResolve`로 사진 권한과 분리(API 33+ `READ_MEDIA_VIDEO`, 이하 기존 `READ_EXTERNAL_STORAGE`). 홈 `동영상 중복 함께 분석` 카드·설정 탭에서 상태 표시와 `동영상 접근 권한 허용` 버튼 제공(별도 권한 요청, 거부해도 사진 분석은 그대로 동작·동영상 단계만 건너뜀).
  - 신규 `data/VideoCore.kt`(순수 Kotlin): `sizeCandidates`(양수 크기가 2개 이상 동일한 동영상만 1차 후보), `groups`(크기+SHA-256 동일만 그룹, 보존 추천: 메타 완전 > DCIM/Camera > 최신 촬영일 > 안정 ID), `formatDuration`(`00:00`/`01:23`/`1:02:03`), `VideoItem.toDisplayMeta`.
  - 신규 `data/VideoAnalyzer.kt`: `MediaStore.Video.Media.getContentUri(volume)` 읽기 전용 조회(`_id`, `_display_name`, `relative_path`, `_size`, `date_modified`, `datetaken`, `duration`, `width`, `height`, API 30+ `generation_modified`), `is_pending=0 AND is_trashed=0`. 1차 크기 후보를 `ExactCore.digest` 스트리밍 SHA-256으로 검증(전/후 메타데이터 `_size`/`date_modified`/`generation_modified` 비교). 권한이 중간에 철회되면 `permissionDenied` 결과로 동영상만 건너뛰고 사진 결과는 유지. 볼륨 목록 변경 시에만 중단, generation 변동은 경고(`listChanged`).
  - 결과 탭 세그먼트 `완전 / 변형 / 유사 / 동영상` 4칸(390dp 폭 넘침 없도록 컴팩트 패딩·`labelMedium`·`maxLines=1`), 그룹 유형 `V`. 동영상 썸네일은 `ContentResolver.loadThumbnail`(Video 컬렉션, API 29+) + 재생 아이콘 오버레이, 메타 한 줄은 `01:23 · 1920×1080 · 120.5 MB · 2026-10-12`(길이 우선). 보존 라디오·그룹/탭 휴지통 이동은 `createTrashRequest` 동일 안전 로직(동영상 URI는 Video 컬렉션으로 생성). 홈 Hero 확보 가능 용량·타일(4칸)에 동영상 합산. `MetaLookup`은 사진 조회 실패 시 Video 컬렉션으로 폴백(길이 포함). JSON 백업/복원에 유형 `V` 그룹·길이 메타 포함.
  - `ScanStage.VIDEO` 추가(홈 프로그레스 `동영상 중복 검사 중` / `동영상 검사 X / Y`), 설정 분석 오류에 `동영상 N` 표시.
- `AppInfo`·`app/build.gradle.kts`: versionCode 12 / versionName 0.1.0-dev12. Room 스키마 변경 없음(version 2). `.github/workflows/android.yml` 변경 없음.
검증: GitHub Actions `Photo Lab Android build` run 52958787540 (커밋 `9a2ba49`) `success` — JVM 단위 테스트 **121개 / 14클래스 전부 PASS**(기존 97 + 신규 24: TrashPolicyTest +9, VideoCoreTest +5(신규 클래스), SnapshotBackupTest +4, DisplayFormatTest +2, PermissionPolicyTest +4), lintDebug **0 errors, 13 warnings**, assembleDebug·apksigner verify 통과, `PhotoLab-debug` artifact(app-debug.apk 23,322,249 bytes, sha256 `fedf94da051f65f58155ba87a40ee2f9126a52c913dc7eacb07afcb7df85d08b`) 업로드. 빌드된 APK 매니페스트 권한은 `READ_EXTERNAL_STORAGE`(maxSdk 32), `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`(신규), `READ_MEDIA_VISUAL_USER_SELECTED` 4종뿐(INTERNET/`MANAGE_EXTERNAL_STORAGE`/`WRITE_EXTERNAL_STORAGE`/`ACCESS_NETWORK_STATE` 없음), dex에 `createTrashRequest` 포함·`createDeleteRequest`/delete API 없음, 버전 문자열 `0.1.0-dev12`. 참고: 첫 실행 52958454009(`da10584`)는 단위 테스트 121개 PASS·APK 빌드 성공 후 lint 1 error(`launchTrashBatch`로 옮긴 `createTrashRequest` 앞 API 30 가드 부재, NewApi)로 실패 → 같은 메서드에 SDK 가드 추가 후 재실행 green.
미완료/한계:
- S25 실기기 DEV12 검증 미실행: 동영상 권한 허용/거부/철회 경계, 동영상 동일 크기 후보 해시 성능·실제 중복 검출, 4칸 세그먼트 390dp 실측, 유사 체크박스 토글·확대 다이얼로그 토글·백업 왕복, 100장 초과 연속 배치 OS 확인창 연속 승인/중간 취소, 동영상 휴지통 이동·갤러리 복구.
- 동영상은 1차 크기 필터 후보만 전체 스트리밍 해시(사진과 달리 Room 캐시 없음, 매 분석 재계산). 동영상 썸네일은 권한 거부/복원 백업 상태에서 플레이스홀더로 표시.
- 연속 휴지통 큐는 메모리 상태이므로 배치 사이에 앱이 강제 종료되면 남은 배치는 재시작 후 다시 눌러야 함(이미 승인된 배치는 목록·저장에 반영됨).
- 실제 갤러리 사진/동영상 정확도·30,000장 성능·릴리스 서명 미검증(기존 동일). 다음 DEV13: 일반 파일(SAF 폴더) 중복 찾기 예정.

## DEV13
상태: SOURCE_CANDIDATE / CI_BUILD_GREEN (S25 실기기 DEV13 검증 대기)
구현 (무거운 ML 모델 없이 순수 Kotlin + Android API):
- **일반 중복 파일 정리(SAF 폴더, 민감 권한 0)**: 신규 `data/FileDupCore.kt`(순수 Kotlin) — `FileEntry(uri, name, relativePath, bytes, modifiedAt, mimeType)` + 확장자 뱃지, `sizeCandidates`(양수 크기·2개 이상 1차 후보), `groups`(크기+SHA-256 완전 중복), 보존 추천 `KEEP_ORDER`(복사 표시 `(1)`/`복사본`/`사본`/`copy`/`복제` 없는 원본 > 짧은 경로·이름 > 최신 수정일 > 안정 URI), `keepUri`(사용자 선택, 없으면 추천), `deleteCandidates`/`checkedToDelete`(명시 체크한 URI만, 보존 파일 절대 제외), `reclaimableBytes`, `applyDeleted`(삭제 후 그룹 정리, 2개 미만 그룹 제거, 보존이 사라지면 다음 추천 승계). 신규 `data/FileDupScanner.kt` — `ActivityResultContracts.OpenDocumentTree`로 사용자가 고른 폴더를 `DocumentsContract.buildChildDocumentsUriUsingTree`로 재귀 탐색(깊이 8, 최대 50,000개, 진행률 콜백, `SecurityException`/`IOException` 개별 건너뛰기), 1차 크기 후보만 `ExactCore.digest` 스트리밍 SHA-256 재사용. `DocumentsContract.deleteDocument`는 휴지통이 없는 즉시 삭제이므로 **체크박스 기본 0개 + 2단계 경고 다이얼로그**(`일반 파일은 휴지통을 거치지 않고 바로 삭제됩니다` → `정말 삭제할까요? 되돌릴 수 없습니다`)에서 사용자가 직접 승인한 체크 항목만 삭제하고, 보존(라디오)으로 바꾼 파일은 체크가 자동 해제되어 절대 삭제 대상이 되지 않음.
- **대용량 TOP 50 & 월별 용량 리포트**: 신규 `data/StorageStatsCore.kt`(순수 Kotlin) — `buildTopLarge(items, limit=50)`(크기 내림차순·안정 ID tie-break·0바이트 제외), `buildMonthlyStats(items)`(`YYYY-MM`별 개수·합계, 최신 월 위), `monthKey`(타임존 경계), `totalBytes`/`maxMonthBytes`/`monthLabel`/`barFraction`(차트 막대 비율, 최소 3% 표시). 신규 `data/StorageStatsLoader.kt` — MediaStore Images(+동영상 권한 허용 시 Video) 읽기 전용 조회(`is_pending=0 AND is_trashed=0`), `StorageItem.key`는 `i:`/`v:` 접두로 사진·동영상 ID 충돌 방지. UI `ui/StorageReportScreen.kt` — 총 용량 요약, **월별 용량 막대 차트(Compose Box 순수 구현, 외부 차트 라이브러리 0, 최근 18개월 표시)**, **대용량 TOP 50**(순위·썸네일·파일명·용량·날짜·폴더 뱃지·동영상 뱃지·체크박스 기본 0개) → `선택한 N개 휴지통 이동`은 기존 연속 배치 큐(`TrashPolicy.startQueue`/`nextBatch`, 100장 배치 자동 이어서)로 `MediaStore.createTrashRequest`를 호출(30일 내 복구).
- **흔들린/어두운 사진 · 오래된 스크린샷(B컷)**: 신규 `data/QualityCore.kt`(순수 Kotlin) — 64×64 그레이스케일 격자(`toGray` 박스 평균), **라플라시안 분산 선명도**(`sharpness`, `BLUR_THRESHOLD=25.0`), **평균 밝기**(`brightness`, `DARK_THRESHOLD=40.0`), `looksLikeScreenshot`(경로/파일명에 Screenshot·스크린샷), `isOldScreenshot`(30일/90일, `ageDays`), `QualityFilter`(흐림 의심/어두움/스크린샷 30일+/90일+)별 `filter`. 신규 `data/QualityAnalyzer.kt` — MediaStore 이미지 조회 → `ContentResolver.loadThumbnail(96×96)` → 64×64 격자 채점(진행률·취소·범위 확인, 실패 항목 건너뛰기, AI 모델 없음). UI `ui/QualityScreen.kt` — 안내 문구 `AI가 아닌 선명도·밝기 기준 후보입니다. 꼭 확인 후 선택하세요`, 필터 칩(가로 스크롤·개수 표시), **기본 0장 선택** 체크박스, `선택한 N장 휴지통 이동`은 `createTrashRequest` 안전 로직 재사용(보존/삭제 정의 없음, 사용자가 체크한 사진만).
- **진입 동선**: 홈 탭 `정리 도구` 카드(DEV13 뱃지)의 `파일 정리`, `용량 리포트`, `B컷 · 스크린샷` 3개 항목 → 각 도구 화면(상단 뒤로가기 헤더, 하단 내비 3칸 `홈/결과/설정` 유지·탭하면 도구 닫힘). `ui/Components.kt`에 `ToolHeader` 추가, `ui/HomeScreen.kt`에 `QuickToolsCard`/`ToolEntry` 추가. 390dp 폭 넘침 없음.
- `AppInfo`·`app/build.gradle.kts`: versionCode 13 / versionName 0.1.0-dev13. Room 스키마 변경 없음(version 2). `AndroidManifest.xml`·`.github/workflows/android.yml` 변경 없음(권한 4종 그대로). DEV11·DEV12 JSON 백업/복원·`ReviewStore` 스냅샷 형식 변경 없음(100% 호환).
검증: GitHub Actions `Photo Lab Android build` run 52975861764 (커밋 `29de912`) `success` — JVM 단위 테스트 **141개 / 17클래스 전부 PASS**(기존 121 + 신규 20: FileDupCoreTest 8, StorageStatsCoreTest 6, QualityCoreTest 6), lintDebug **0 errors, 13 warnings**, assembleDebug·apksigner verify 통과, `PhotoLab-debug` artifact(app-debug.apk 23,633,545 bytes, sha256 `c7aa7319023834479edfc65186385d8604ce952eaeccbdb00435cd215820aa93`) 업로드. 빌드된 APK 매니페스트 권한은 `READ_EXTERNAL_STORAGE`(maxSdk 32), `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED` 4종뿐(INTERNET/`MANAGE_EXTERNAL_STORAGE`/`WRITE_EXTERNAL_STORAGE`/`ACCESS_NETWORK_STATE` 없음), dex에 `createTrashRequest` 포함·`createDeleteRequest` 없음, 버전 문자열 `0.1.0-dev13`. 소스의 삭제 API는 SAF `DocumentsContract.deleteDocument`(일반 파일 전용, 2단계 경고 확인 후)뿐.
미완료/한계:
- S25 실기기 DEV13 검증 미실행: SAF 폴더 선택·재귀 탐색·해시 진행률·대용량 폴더 성능, 2단계 경고 다이얼로그 후 실제 `deleteDocument` 삭제(제공자별 동작 차이: 일부 파일 앱/클라우드 제공자는 삭제를 거부하거나 휴지통으로 보낼 수 있음), 월별 차트·TOP 50 렌더링, 도구 화면에서의 `createTrashRequest` 연속 배치, B컷 분석 실제 사진 오탐/정확도·9,000장 처리 시간.
- 선명도/밝기 임계값(`BLUR_THRESHOLD=25.0`, `DARK_THRESHOLD=40.0`)은 합성 격자 테스트 기준 실험값이며 실제 갤러리 사진으로 보정 필요. 라플라시안 분산·평균 luma는 AI가 아닌 후보 판정이며 야경·흐린 풍경·단색 피사체는 오탐 가능(화면에 안내 문구 표시).
- 일반 파일 삭제는 휴지통이 없어 복구 불가(2단계 경고로 보호). 파일 삭제 결과는 목록에만 반영되고 JSON 백업/리뷰 저장 대상은 아님. 용량 리포트·B컷 결과는 메모리 상태(앱 재시작 시 초기화, 재분석·새로고침 필요).
- 다음 DEV14: 온디바이스 ML Kit 자동 분류(아기/인물/풍경/물건 등) 예정.

## DEV14
상태: SOURCE_CANDIDATE / CI_BUILD_GREEN (S25 실기기 DEV14 검증 대기)
구현 (온디바이스 ML Kit 번들 모델 + 프리미엄 카테고리 UI/UX):
- **온디바이스 자동 분류 엔진**: `app/build.gradle.kts`에 번들(standalone, Play Services 런타임 모델 다운로드 없음) 모델 의존성 `com.google.mlkit:image-labeling:17.0.9`, `com.google.mlkit:face-detection:16.1.7` 추가.
  - **인터넷 권한 0 강제**: 두 의존성의 전이 매니페스트(`vision-internal-vkp:18.2.3`, `transport-backend-cct:2.3.3`, `transport-runtime:2.2.6`)가 `INTERNET`·`ACCESS_NETWORK_STATE`를 자동 병합함을 AAR 매니페스트에서 직접 확인 → `AndroidManifest.xml`에 `xmlns:tools` 선언과 `<uses-permission android:name="android.permission.INTERNET" tools:node="remove"/>`, `<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" tools:node="remove"/>` 추가. 최종 APK `aapt dump permissions`에서 두 권한 0건 확인. `MANAGE_EXTERNAL_STORAGE`/`WRITE_EXTERNAL_STORAGE` 없음 유지.
  - `data/PhotoCategory.kt`(신규, 순수 Kotlin): `PhotoCategory` enum 10종 — `PEOPLE(인물)`, `BABY_CANDIDATE(아이·아기 후보)`, `SMILE_CLOSED_EYES(눈 감은 인물)`, `LANDSCAPE(풍경)`, `FOOD(음식)`, `PET(반려동물)`, `DOCUMENT(문서·영수증)`, `OBJECT(물건·일상)`, `SCREENSHOT(스크린샷)`, `OTHER(기타)`(shortLabel: 인물/아이 후보/눈 감음/풍경/음식/반려동물/문서/물건/스크린샷/기타). `PhotoCategoryRules.classify(labels, faceCount, bothEyesClosed, isScreenshot): Set<PhotoCategory>` **다중 태그** — 얼굴 검출 → `PEOPLE`, 얼굴 + 눈 감음 → `PEOPLE + SMILE_CLOSED_EYES`, `Baby`/`Toddler`/`Infant`/`Child`/`Newborn`/`Kid` 라벨 **신뢰도 ≥ 0.55(BABY_CONFIDENCE)** 일 때만 `BABY_CANDIDATE + PEOPLE`(기본 모델에 나이 분류기 없음 — 0.55 미만은 후보 아님을 테스트로 고정), 인물/풍경/음식/반려동물/문서/물건 키워드는 신뢰도 ≥ 0.5(MIN_LABEL_CONFIDENCE)에서 매칭(정규화 후 라벨 전체·토큰·다중 단어 키워드), 특수 카테고리 미매칭 고신뢰 라벨은 `OBJECT`, 아무것도 인식 못 하면 `OTHER`, 경로/파일명 `Screenshot`·`스크린샷`·`screen_shot`·`screen-shot`·`screencap` → `SCREENSHOT`(다른 태그와 공존, 스크린샷 단독일 때 `OBJECT`로 대체하지 않음). 반환은 enum 선언 순서. 헬퍼 `countMap`/`bytesMap`/`totalBytes`/`summarize`(건수 많은 순 → enum 순, 최신 촬영일 사진을 카드 커버로)/`filter`(null=전체, 최신 촬영일 → 수정일 → id 순)/`selectedBytes`/`confidenceFor`/`tagText`/`percent`/`isCandidate`/`isScreenshot`. 안내 문구 상수 `BABY_HINT = "라벨 후보"`, `DISCLAIMER = "기본 라벨 기반 후보이며 오탐이 있을 수 있어요"`, `CANDIDATE_NOTICE = "기본 라벨·눈 확률 기반 후보입니다. 꼭 확인 후 선택하세요"`.
  - `data/PhotoClassifier.kt`(신규): MediaStore Images 읽기 전용 조회(`is_pending=0 AND is_trashed=0`, 전 볼륨) → `ContentResolver.loadThumbnail(320×320)` 저해상도 썸네일만 디코딩 → `ImageLabeling.getClient(ImageLabelerOptions confidence 0.45)` + `FaceDetection.getClient(PERFORMANCE_MODE_FAST, CLASSIFICATION_MODE_ALL, minFaceSize 0.1)` 순차 처리(개별 사진 실패 시 건너뛰기, 종료 시 `labeler.close()`/`detector.close()`, 비트맵 recycle). `kotlinx-coroutines-play-services` 의존성 없이 `Task`를 `suspendCancellableCoroutine`으로 감싼 `awaitResult()` 사용. 눈 감음 판정은 얼굴 검출 시 `leftEyeOpenProbability < 0.35 && rightEyeOpenProbability < 0.35`(확률 null은 무시). `checkScope()`로 권한 범위 변경 시 중단, 취소 시 `onPhoto`로 넘긴 부분 결과 보존, 10장마다 진행률·실시간 카테고리 카운트 콜백.
  - `data/CategoryCache.kt`(신규): 앱 내부 `filesDir/photo_category_cache.json`(버전 1, 8MB 상한)에 분류 결과(카테고리·라벨/신뢰도·얼굴 수·눈 감음) JSON 저장/로드. 전체 권한(`PhotoScope.FULL`) 분석 완료·중단 시에만 저장, 도구 진입 시 캐시가 있으면 ML Kit 재실행 없이 즉시 표시. Room 스키마·DEV11~13 백업 JSON 형식 변경 없음.
- **UI/UX (프리미엄 갤러리)**: 신규 `ui/CategoryScreen.kt`
  - 상단 헤더 `AI 사진 분류` + `🔒 오프라인 온디바이스 · 인터넷 0` 보안 뱃지, 상태별 부제.
  - 분석 전 Empty Hero(그라데이션 카드, 카테고리 범례 2열, 예상 시간 안내(100장당 약 10~20초 · 1,000장 2~4분 · 9,000장 15~30분), `분류 시작` 큰 버튼 — 권한 없으면 권한 요청 버튼과 안내).
  - 분석 중: 그라데이션 진행 카드(`사진을 분류하는 중`, determinate 진행률 바, `N / M장 · %`), **실시간 카테고리 카운트 카드 2열**(10장마다 갱신), `중단` 버튼(중단해도 그때까지 분류된 사진은 결과로 남음).
  - 분석 후 **2뷰**: ① 카테고리 개요 — 요약 헤더(`N장 · 총 용량 · K개 카테고리`, `다시 분류`, `전체 사진 그리드 보기`) + **2열 카테고리 카드**(대표 썸네일 배경+그라데이션 스크림, 카테고리 컬러 이모지 뱃지, 이름, `N장 · X MB/GB`; `아이·아기 후보` 카드에 `라벨 후보` 뱃지 + `기본 라벨 기반 후보이며 오탐이 있을 수 있어요` 문구) ② 카테고리 상세 — 가로 스크롤 필터 칩 바(`전체` + 10개 카테고리 shortLabel, 각 건수 배지), `아이 후보`/`눈 감음` 선택 시 앰버 안내 1줄(`기본 라벨·눈 확률 기반 후보입니다. 꼭 확인 후 선택하세요`), **3열 라운드 정사각형 포토 그리드**(모서리 선택 토글 뱃지, 선택 시 primary 테두리·축소 스케일 애니메이션·체크 뱃지, 멀티 태그 색 점), 타일 탭 → **라이트박스 미리보기**(1080px 썸네일, 매칭 카테고리 태그·신뢰도%·얼굴 수, 후보 안내, 파일명·촬영일·용량·폴더, `휴지통 선택`/`휴지통 선택 해제` 토글), 1장 이상 선택 시 하단 **플로팅 액션 바**(`선택한 N장 · X MB`, `전체 해제`, `휴지통 이동`).
  - 휴지통 이동은 기존 `TrashPolicy` 연속 배치 큐 + `MediaStore.createTrashRequest`(OS 확인창, 100장 배치 자동 이어서, 30일 내 복구, 기본 0장 선택, 사용자가 선택한 사진만) 그대로 사용. 승인 후 목록·카운트·캐시에서 제거. 영구 삭제 API 없음.
- **홈 진입 동선**: `ui/HomeScreen.kt`의 `정리 도구` 카드(DEV14 뱃지)를 4개 항목으로 정리 — 최상단 강조 카드 `✨ AI 사진 분류`(`NEW` 뱃지, `온디바이스 · 인물 / 아이 후보 / 풍경 / 음식 / 문서 / 물건`, primaryContainer 강조·테두리·`시작` 버튼), 이어서 `B컷 · 스크린샷`, `용량 리포트`, `파일 정리 (중복 파일)`. `MainActivity`: `ToolScreen.CATEGORY` 추가, 카테고리 상태·`startCategoryAnalysis`/`loadCategoryCache`/`toggleCategorySelected`, 권한 범위 변경 시 작업 취소·상태 초기화, `applyToolTrashed`에 CATEGORY 반영·캐시 갱신.
- `AppInfo`·`app/build.gradle.kts`: versionCode 14 / versionName 0.1.0-dev14. Room 스키마(version 2)·DEV11~13 JSON 백업/복원·하단 내비 3칸(`홈/결과/설정`) 100% 유지. `.github/workflows/android.yml` 변경 없음.
검증: GitHub Actions `Photo Lab Android build` run 52978995889 (커밋 `6cde281`) `success` — JVM 단위 테스트 **167개 / 18클래스 전부 PASS**(기존 141 + 신규 26: `PhotoCategoryTest`), lintDebug **0 errors, 13 warnings**(DEV13과 동일 항목, 신규 경고 없음), assembleDebug·apksigner verify 통과, `PhotoLab-debug` artifact(app-debug.apk **111,679,544 bytes** — DEV13 23,633,545 bytes 대비 +88.0MB(번들 ML Kit 네이티브 라이브러리 4 ABI + 번들 모델 포함), sha256 `de81e5ac6057d8be12ac1727c3f0dddd25da5589fe25fcdff1d25ba7df857d3d`) 업로드. 빌드된 APK 매니페스트 권한은 `READ_EXTERNAL_STORAGE`(maxSdk 32), `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED` 4종 + androidx 내부 `com.photolab.personal.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`뿐 — **`INTERNET`·`ACCESS_NETWORK_STATE`·`MANAGE_EXTERNAL_STORAGE`·`WRITE_EXTERNAL_STORAGE` 전부 0건**(`aapt dump permissions` + APK 바이너리 매니페스트 문자열 검사). `BIND_JOB_SERVICE`·`DUMP`는 각각 transport-runtime 서비스·프로필 설치 리시버의 `android:permission` 속성으로 요청 권한 아님. dex에 `ImageLabeling`·`FaceDetection`·`PhotoClassifier`·`CategoryScreen`·`createTrashRequest` 포함, `createDeleteRequest` 없음. 버전 문자열 `0.1.0-dev14`. 참고: 푸시 전 로컬(JDK 17·Android SDK 35·Gradle 8.9 임시 구성)에서도 `testDebugUnitTest`(167 PASS)·`assembleDebug`·`lintDebug` 통과 및 동일 권한 0건 확인.
미완료/한계:
- S25 실기기 DEV14 검증 미실행: 번들 ML Kit 최초 실행(모델 로딩)·권한 경계, 9,000장 분류 실제 시간/배터리/발열, 320px 썸네일 얼굴 검출 정확도(작은 얼굴·아기 얼굴), 눈 감음 확률 오탐, `아이·아기 후보` 정확도(나이 분류기 없음 — Baby/Toddler/Child 라벨 ≥0.55 후보일 뿐), 실시간 카운트·중단 후 부분 결과·캐시 재진입, 라이트박스/플로팅 바/3열 그리드 390dp 실측, OS 휴지통 확인창 연속 배치·갤러리 복구.
- ML Kit 전이 의존성(telemetry용 `transport-runtime`/`transport-backend-cct`, `vision-internal-vkp` allowlist)이 백그라운드에서 이벤트 전송을 시도하나, `ACCESS_NETWORK_STATE`/`INTERNET` 권한을 제거했으므로 연결 상태 조회에서 `SecurityException`이 발생. 바이트코드 확인상 `DefaultScheduler`의 `catch (Exception)` 안에서 처리되어 이벤트는 저장·예약되지 않고 전송되지 않음(로컬 logcat 경고만 남음). 실기기에서 비정상 종료가 없는지 확인 필요(예약 작업 `Uploader.isNetworkAvailable()` 경로는 이벤트가 저장되지 않아 도달하지 않음 — 정적 분석 기준).
- APK 크기 111.7MB(debug·4 ABI; arm64-v8a 라이브러리 약 19.5MB + 번들 모델 약 7MB + dex 약 28.8MB). ABI 필터·R8 축소로 줄일 수 있으나 범위 외로 유지.
- 분류 캐시는 전체 권한 분석 결과만 저장하며, 캐시 이후 갤러리에서 사진이 추가·삭제되면 재분류 전까지 반영되지 않음(썸네일 없음/개수 차이로 표시). 부분 권한에서는 캐시를 읽지 않음.
- 얼굴 검출은 `PERFORMANCE_MODE_FAST`·`CLASSIFICATION_MODE_ALL`·320px 썸네일 기준이므로 초소형·측면 얼굴은 놓칠 수 있고 `눈 감은 인물`은 눈 열림 확률 <0.35 후보(안경·어둠·측면에서 오탐 가능).
- 다음 후보: ABI 분리/release minify로 APK 축소, 분류 결과와 정리 도구 연동.

## DEV15
상태: SOURCE_CANDIDATE / CI_BUILD_GREEN (S25 실기기 DEV15 검증 대기)
배경: S25 실기기에서 SAF(`OpenDocumentTree`)로 `Download` 루트를 선택하면 `"이 폴더를 사용할 수 없음 — 개인정보 보호를 위해 다른 폴더를 선택하세요."`로 차단됨(Android 11+ 정책). 사용자 선택 카드 확정: **`1️⃣ 전체 파일 접근 권한(MANAGE_EXTERNAL_STORAGE) 추가 (추천 · 인터넷 0 유지, Download·전체 폴더 한 번에)`** + S25 전용 `arm64-v8a` ABI 필터로 디버그 APK 경량화.
구현:
- **권한·매니페스트**: `AndroidManifest.xml`에 `<uses-permission android:name="android.permission.MANAGE_EXTERNAL_STORAGE" tools:ignore="ScopedStorage"/>` 추가. 기존 `INTERNET`·`ACCESS_NETWORK_STATE` `tools:node="remove"` 그대로 유지(최종 APK에서 두 권한 0건 확인). `READ_EXTERNAL_STORAGE`(maxSdk 32)·`READ_MEDIA_IMAGES`·`READ_MEDIA_VIDEO`·`READ_MEDIA_VISUAL_USER_SELECTED` 유지. `.github/workflows/android.yml`·Room 스키마·DEV11~14 JSON 백업/복원·하단 내비 3칸·AI 사진 분류(DEV14) 변경 없음.
- **전체 파일 탐색 엔진(`data/FileDupScanner.kt`)**:
  - `hasAllFilesAccess()`: API 30+에서 `Environment.isExternalStorageManager()` 확인(이하는 false → SAF 폴백). `openAllFilesAccessSettings()`: `ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION`(package URI) 인텐트 → 시작 실패 시 `ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION` 폴백, `FLAG_ACTIVITY_NEW_TASK`.
  - `scanScope(scope, checkScope, onProgress)`: `FileDupScope.DOWNLOAD`는 `Environment.getExternalStoragePublicDirectory(DIRECTORY_DOWNLOADS)`, `INTERNAL`은 `Environment.getExternalStorageDirectory()`를 `java.io.File` 재귀로 탐색. 깊이 16(`MAX_FILE_DEPTH`), 최대 100,000개(`MAX_FILE_COUNT`), `canonicalPath` 방문 집합으로 심볼릭 링크 순환·중복 마운트 방지, `listFiles()` 실패/`SecurityException`은 개별 오류 카운트 후 계속, 폴더명이 `Android`·`LOST.DIR` 등이거나 `.`으로 시작하는 숨김 폴더(`.thumbnails`, `.Trash` 등)는 진입하지 않고 숨김 파일도 건너뜀. 파일마다 `FileDupCore.isInScope`·`isExcludedPath` 재확인, `Uri.fromFile` → `file://` URI, `relativePath`(범위 루트 기준, 끝 `/`), `MimeTypeMap` 추정 MIME. 25개마다 진행률, `checkScope()`로 권한 철회 시 `SecurityException` 중단, 코루틴 취소 지원.
  - 기존 SAF `scan(treeUri)`(깊이 8·최대 50,000개) 유지하되 시스템 폴더·숨김 파일 자동 제외 추가. 두 경로 모두 동일 크기 1차 필터 → `ExactCore.digest` 스트리밍 SHA-256(`file://`는 `File.inputStream()`, `content://`는 `ContentResolver.openInputStream`) → `FileDupCore.groups` 공유.
  - `delete(uri)`: `scheme == "file"`이면 `File(path).delete()`, 그 외(`content://`)는 기존 `DocumentsContract.deleteDocument`. 휴지통 없는 즉시 삭제이므로 UI의 체크 + 2단계 경고 다이얼로그 통과 항목만 전달됨.
- **순수 Kotlin(`data/FileDupCore.kt`)**: `FileDupScope`(DOWNLOAD/INTERNAL/SAF 라벨·설명), `DupFileCategory`(전체/문서/이미지/영상/압축/기타), `isExcludedDirName`(Android 등 시스템 폴더 + 숨김 폴더), `isExcludedPath`(경로 세그먼트 검사: `Android/data`, `Android/obb`, `.thumbnails`, `.Trash`), `isInScope(scope, path, storageRoot, downloadRoot)`(Download 밖·비슷한 이름 `Downloads`·타 볼륨·시스템 폴더 제외, 루트 끝 슬래시 정규화, SAF는 상대 경로), `filePathOf`/`isFileUri`(`file://` URI 디코딩, `content://`는 null), `confirmedTargets(groups, keepOf, checked, requested)`(최종 삭제 가드: 체크 + 비보존 항목만, 비멤버·중복 요청·보존 파일 제외), `categoryOfExtension`/`categoryOf`/`filterGroups`(구성원 중 하나라도 해당 카테고리면 그룹 유지)/`groupCategoryCounts`. 기존 보존 추천(`KEEP_ORDER`)·그룹화·`applyDeleted` 100% 재사용.
- **UI(`ui/FileDupScreen.kt`)**:
  - 권한 없을 때: `모든 파일 접근 권한` 안내 카드(Android 11+ SAF 차단 설명, `Android`·`.thumbnails`·`.Trash` 자동 제외, 인터넷 권한 0 유지 안내) + **`모든 파일 접근 허용하기`** 큰 버튼 + `대신 폴더 직접 선택 (SAF)` 보조 버튼. 스캔 중에는 같은 카드에 진행 바·`파일 X개 스캔 · 해시 Y / Z`·`탐색 중단`.
  - 권한 있을 때: `검사 범위` 카드의 가로 스크롤 칩 **`Download 전체` / `내장 메모리 전체` / `폴더 직접 선택`** + 선택 범위 설명 + 큰 **`중복 검사 시작`**(SAF 칩은 기존 `폴더 선택해 중복 찾기`). 스캔 중 진행률·중단.
  - 결과: 요약 카드(그룹·파일 수·확보 가능 용량) + **확장자 필터 칩 `전체 / 문서 / 이미지 / 영상 / 압축 / 기타`(그룹 수 표시)**, 필터된 그룹만 표시, 그룹 카드(보존 라디오·체크박스 기본 0개·보존 파일 체크 불가), 2단계 경고 다이얼로그(`일반 파일은 휴지통을 거치지 않고 바로 삭제됩니다` → `정말 삭제할까요?`)는 그대로 유지. 삭제 버튼·확인은 현재 필터에 보이는 체크 항목 기준.
- **`MainActivity`**: `fileAllAccess`·`fileScope` 상태 추가, `onResume`마다 `FileDupScanner.hasAllFilesAccess()`로 권한 상태 자동 갱신(설정에서 돌아오면 즉시 범위 칩 UI로 전환). `startFileRootScan(scope)`(권한 재확인 후 `scanScope`, `checkScope = { scanner.hasAllFilesAccess() }`)·`startFileScan(treeUri)`(SAF) 공통 `runFileScan`, 권한 철회 시 `SecurityException` → 안내 배너. `deleteConfirmedFiles`는 `FileDupCore.confirmedTargets`로 최종 필터 후 `FileDupScanner.delete` 실행.
- **홈(`ui/HomeScreen.kt`)**: `정리 도구` 뱃지 `DEV15`, `파일 정리 (중복 파일)` 부제 `Download·내장 메모리 전체 중복 파일 한 번에 검사`.
- **S25 경량 APK**: `app/build.gradle.kts` `defaultConfig.ndk { abiFilters += listOf("arm64-v8a") }` — x86/x86_64/armeabi-v7a 네이티브 제외. JVM 테스트에는 영향 없음.
- **버전**: `AppInfo`·`app/build.gradle.kts` versionCode 15 / versionName 0.1.0-dev15.
검증: GitHub Actions `Photo Lab Android build` run 53059825729 (커밋 `26bbb2f`) `success` — JVM 단위 테스트 **171개 / 18클래스 전부 PASS**(기존 167 + 신규 4: `FileDupCoreTest` 8→12), lintDebug **0 errors, 14 warnings**(InlinedApi 3, GradleDependency 7, ChromeOsAbiSupport 1 — arm64 전용 ABI 필터로 신규, DataExtractionRules, MissingApplicationIcon, OldTargetApi), assembleDebug·apksigner verify 통과, `PhotoLab-debug` artifact(`app-debug.apk` **55,357,532 bytes** — DEV14 111,679,544 bytes 대비 **-56,322,012 bytes / -50.4%**, sha256 `0a831b549b2d7748152b4d0c4842271471b5889252376a1d72274ec8a87ff283`, `downloads/PhotoLab-build-53059825729/app/build/outputs/apk/debug/app-debug.apk`) 업로드. APK `aapt2 dump permissions`/`xmltree` 확인: `READ_EXTERNAL_STORAGE`(maxSdk 32), `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`, **`MANAGE_EXTERNAL_STORAGE`** + androidx 내부 `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`뿐 — **`INTERNET` 0건, `ACCESS_NETWORK_STATE` 0건, `WRITE_EXTERNAL_STORAGE` 0건**. `lib/` ABI는 `arm64-v8a`만(3개 `.so`, 비압축 18.62MB), `native-code: 'arm64-v8a'`. dex에 `FileDupScope`·`FileDupScanner`·`createTrashRequest` 포함, `createDeleteRequest` 없음, `0.1.0-dev15` 포함. 푸시 전 로컬(JDK 17·Android SDK 35·Gradle 8.9 임시 구성)에서도 `testDebugUnitTest`(171 PASS)·`assembleDebug`·`lintDebug` 통과.
미완료/한계:
- S25 실기기 DEV15 검증 미실행: `모든 파일 접근 허용하기` 설정 화면 이동·복귀 시 `onResume` 갱신, `Download 전체`/`내장 메모리 전체` 실제 탐색 시간(수만 파일)·진행률·중단, 시스템 폴더(`Android/data`·`.thumbnails`·`.Trash`) 미노출, `File.delete()` 삭제 후 파일 앱·MediaStore 반영(휴지통 없음·복구 불가), SAF 옵션 하위 호환, 확장자 칩 390dp, 55.4MB APK 설치.
- Android 10(API 29)은 `MANAGE_EXTERNAL_STORAGE`가 없어 `hasAllFilesAccess()`가 항상 false → 기존 SAF 폴더 선택만 사용 가능(Download 루트는 Android 11+ 정책 차단이므로 API 29에서는 SAF 동작).
- `Android/data`·`Android/obb` 등 시스템 보호 폴더는 탐색 단계에서 자동 제외되며, 숨김 파일(`.`으로 시작)도 검사 대상에서 제외된다. 내장 메모리 전체 검사는 최대 100,000개·깊이 16에서 잘리며 초과 시 `일부 폴더 생략` 안내.
- `File.delete()`는 MANAGE_EXTERNAL_STORAGE로 공유 저장소에서 즉시 삭제(복구 불가). 삭제 후 MediaStore 썸네일 캐시 갱신은 OS/미디어 스캐너에 맡기며 앱이 별도 스캔 요청을 하지 않는다. 파일 삭제 결과는 메모리 목록에만 반영(JSON 백업 대상 아님, DEV13과 동일).
- ABI 필터로 x86_64/x86/armeabi-v7a 기기·에뮬레이터에는 설치되지 않는다(대상 S25 `arm64-v8a` 전용). lint `ChromeOsAbiSupport` 경고 1건은 이 필터 때문이며 오류 아님.
- 다음 후보: release minify(R8)로 추가 축소, 분류 결과와 파일 정리 연동.
