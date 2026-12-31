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
