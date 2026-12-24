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
- 104 standalone Kotlin checks passed. Android build/device not run. Compression/resizing real image fixtures not yet tested; crop/rotation matching not implemented. Pair results not persisted; group integration pending DEV06. Feature memory scales with image count; worst-case candidate search can be quadratic; 10,000 pair display cap is explicit. Thresholds provisional.

## DEV06
시간 ±120초 및 시각 해시 후보 합집합, B/C 분리, 모든 구성원 간 연결 확인, 최대 30장 그룹, A>B>C 배타 집계 및 메타데이터 보존 추천 구현. A에 포함된 사진은 B/C 그룹 집계에서 제외하되 대표의 후보 관계는 유지. 임계값 .80/.90/.97은 실험값. 실제 사진 정확도, Android 컴파일, 대량 메모리 및 영구 결과 저장 미검증. 후보 유형별 10000쌍 제한 유지.

## DEV07
결과 유형별 탭, 썸네일/확대 미리보기, 보존 선택, 전체 권한 분석 기록 저장 및 재열람, 오류 표시, 기록 초기화 구현. 부분 권한 결과는 영구 저장하지 않음. 이전 기록은 최신 결과로 표시하지 않으며 미리보기 차단. 그룹 키는 유형과 멤버 ID 기반으로 파일 내용 변경 시 동일 ID 재사용 위험이 남아 DEV08에서 revision 기반 검증 필요. Android 컴파일 및 UI 실증 미실행.

## DEV08
Source candidate packaged. Build and device acceptance BLOCKED. Review choices deliberately reset on full rescan; archived review read-only. Android SDK 35, Gradle 8.9 and dependency access required. No APK or release signing verification. Real image accuracy and performance remain open.
