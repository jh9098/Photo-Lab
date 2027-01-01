# Photo Lab

개인용 갤럭시(Android) 사진·동영상 정리 후보 분석 앱. 기기 안에서만 사진을 분석해 **완전 중복(A) / 변형 중복(B) / 유사 사진(C) / 동영상 중복(V)** 그룹과 보존 후보를 보여준다. 분석은 읽기 전용이며, 앱이 임의로 원본을 지우거나 바꾸지 않는다. 사진·동영상 정리 후보는 **사용자 승인 기반 공식 휴지통 이동(`MediaStore.createTrashRequest`, 갤러리 휴지통에서 30일 내 복구 가능)** 으로만 옮길 수 있고, **`INTERNET` 권한은 없다.** 일반 파일 중복은 별도 `파일 정리` 도구에서 **체크박스 기본 0개 + 2단계 경고 다이얼로그**로 사용자가 직접 승인한 항목만 바로 삭제(휴지통 없음·복구 불가 안내)한다. DEV15부터 `MANAGE_EXTERNAL_STORAGE`(전체 파일 접근)로 `Download 전체`·`내장 메모리 전체`를 한 번에 검사하며, 기존 SAF 폴더 직접 선택도 옵션으로 남아 있다. DEV16에는 4개 도구 화면(B컷·스크린샷 / 용량 리포트 / AI 사진 분류 / 파일 정리)의 **전체 선택·해제**, 스크린샷 **180일+·365일+** 필터, 그리고 기기 안에서만 동작하는 **동영상 압축(Media3 Transformer, H.265 → H.264 폴백)** 이 추가되었다. 압축본은 `Movies/PhotoLabCompressed/`에 **새 파일**로 저장하며 원본은 절대 덮어쓰지 않고, 원본 휴지통 이동은 사용자가 비교 카드를 본 뒤 직접 버튼을 눌러 OS 확인창을 거쳐야만 한다(압축본이 원본보다 작을 때만 활성화).

- 최신 상태: **DEV16** (v0.1.0-dev16, versionCode 16), CI 빌드 green — **전체 선택/해제 4화면 + 스크린샷 180일+/365일+ + 동영상 압축 보관(Media3 Transformer 1.5.1)**: B컷·스크린샷(현재 필터 전체 선택/선택 해제, 칩 `흐림 의심/어두움/스크린샷 30일+/90일+/180일+/365일+`), 용량 리포트(TOP 50 전체 선택/선택 해제, 동영상 행 `압축` 칩·`동영상 압축` 버튼), AI 사진 분류(플로팅 바 `전체 선택 (N)`·`전체 해제`·`휴지통 이동`), 파일 정리(`보존 유지 · 나머지 전체 선택 (N개 · 용량)`·`선택 해제`·그룹별 `나머지 선택` — 보존 파일 절대 미체크, 기존 2단계 경고 유지). 동영상 압축 화면: 원본 정보(해상도·길이·용량), 프리셋 3종(`균형 · 1080p H.265` 추천 / `최대 절약 · 720p H.265` / `원본 해상도 · H.265`), 실시간 진행률(`XX%`)·취소, 완료 시 전후 비교 카드(`원본 → 압축본`, `-XX% · X MB 절약`)와 `원본 휴지통 이동`(`createTrashRequest`, 30일 복구). `INTERNET`·`ACCESS_NETWORK_STATE` 권한 0건 유지(최종 APK 확인), `arm64-v8a` 전용 경량 APK **61.9MB**. S25 실기기 DEV16 검증 대기
- 패키지: `com.photolab.personal` · minSdk 29 · compile/targetSdk 35 · Kotlin 2.0.21 · AGP 8.7.3 · Gradle 8.9 · JDK 17
- 원칙과 단계별 현황: `MASTER_PLAN.md`, `DEVELOPMENT_STATUS.md`, `TEST_REPORT.md`, `AGENTS.md`

## 구현 범위 요약

| 영역 | 내용 |
|---|---|
| 권한(F01) | Android 10~12 `READ_EXTERNAL_STORAGE`, 13+ `READ_MEDIA_IMAGES`, 14+ 부분 접근(`READ_MEDIA_VISUAL_USER_SELECTED`). 전체/부분/거부 판별, 범위 변경 시 분석 취소·결과 숨김. 부분 권한 결과는 저장하지 않음. DEV12: 동영상 전용 `READ_MEDIA_VIDEO`(13+)를 별도 요청·분리(거부해도 사진 분석 정상) |
| 인덱싱(F01) | MediaStore 볼륨 순회, 500행 upsert, 헤더 검사, 100건 단위 영속 캐시, API 30+ revision fingerprint 재사용(전체 권한만), 트랜잭션 커밋과 미발견 행 정리, 볼륨 목록 변경 시 중단·기타 MediaStore 변동은 경고(DEV10) |
| 완전 중복(F02-A) | 크기 후보 → 스트리밍 SHA-256, 전후 메타데이터 검사, 즐겨찾기 > 카메라(추정) > 안정 ID 보존 추천 |
| 변형/유사(F02-B/C) | 32×32 샘플링 디코딩, pHash/dHash(BK-tree), RGB 히스토그램, 종횡비 게이트, 전역 SSIM 유사도. 시간 ±120초 + 시각 해시 후보 합집합, 연쇄 병합 방지, 최대 30장 그룹, A>B>C 배타 집계 |
| 동영상 중복(DEV12) | MediaStore Video 읽기 전용 조회 → 1차 동일 크기(양수, 2개 이상) 후보만 → `ExactCore.digest` 스트리밍 SHA-256 + 전후 메타데이터 검증. 보존 추천: 메타 완전 > DCIM/Camera > 최신 촬영일 > 안정 ID. 썸네일(`loadThumbnail`)+재생 아이콘, 재생 길이(`01:23`)·해상도·용량·날짜 표시, `보존 라디오 + 휴지통 이동` 동일 안전 로직, Hero 확보 가능 용량·백업에 포함 |
| 결과·검토(DEV07/09/11/12) | `완전/변형/유사/동영상` 4세그먼트 탭 + 그룹 수 배지, 상단 요약(그룹·장수·확보 가능 용량), 라운드 썸네일, 파일명·폴더 뱃지·해상도·용량·촬영일, 확대 비교 다이얼로그. A/B/V는 `보존 추천`/`보존 선택` 라디오, **유사(C)는 체크박스(`지울 사진 선택`, 기본 0장, 행·확대 다이얼로그 토글)**. revision+크기 기반 그룹 키, 이전 기록은 재분석 전까지 미리보기·선택·휴지통 잠금 |
| 휴지통 이동(DEV11/12) | A/B/V 그룹 `나머지 N장 휴지통 이동` / C 그룹 `선택한 N장 휴지통 이동`(0장이면 비활성 + `지울 사진을 체크하세요`) / 결과 탭 `전체 N장 한 번에 휴지통 이동`. 보존 선택(keep)은 절대 포함하지 않음, C는 명시 체크한 ID만. 100장 배치(`MAX_PER_REQUEST`, Binder 안전)로 나누되 **한 번 누르면 OS 확인창 승인마다 다음 배치를 자동으로 이어서 진행**(`1/3 배치 완료 · 다음 배치 진행 중 (남은 150장)`), 어느 배치에서든 취소하면 즉시 중단·완료 장수 안내. OS 확인창(`createTrashRequest`) `RESULT_OK`일 때만 목록에서 제거. 취소 시 변화 없음. API 29는 안내만 표시. 영구 삭제 API 없음 |
| 백업/복원(DEV11/12) | 설정 탭에서 SAF(`ACTION_CREATE_DOCUMENT`/`ACTION_OPEN_DOCUMENT`)로 JSON 내보내기·불러오기. 스냅샷 메타데이터 + A/B/C/V 그룹 + 보존 선택 + 유사(C) `trashIds` 체크 상태 + 표시용 메타데이터(동영상 길이 `dur` 포함)를 저장. DEV11 백업(`trash`/`dur`/`V` 없음) 100% 하위 호환. 버전 검증·손상 파일 거절 |
| UI/UX(DEV11~16) | 다크/라이트 Material 3 테마, 브랜드 헤더(`Photo Lab` + `읽기 전용` + 버전), 홈 Hero 요약 카드(확보 가능 용량 — 동영상·선택 유사 포함, 정리 후보, A·B·C·V 4타일), `동영상 중복 함께 분석` 권한 카드, 단계별 프로그레스(`해시 검사 X / Y`, `유사 분석 X / Y`, `동영상 검사 X / Y`), 앰버 경고 배너, 설정 카드, 홈 `정리 도구` 카드(DEV16 최상단 강조 `✨ AI 사진 분류` NEW · `동영상 압축` NEW · B컷 · 스크린샷 · 용량 리포트 · 파일 정리 (중복 파일) 5종)와 뒤로가기 헤더가 있는 도구 화면(하단 내비 3칸 `홈/결과/설정` 유지), DEV14 카테고리 개요 2열 카드 그리드 · 3열 라운드 포토 그리드 · 필터 칩 · 라이트박스 · 플로팅 액션 바, DEV15 파일 정리 화면의 전체 파일 접근 안내 카드 · 범위 선택 칩 · 확장자 필터 칩, DEV16 4개 도구 화면 전체 선택/해제 버튼 |
| AI 사진 분류(DEV14) | 홈 `정리 도구` → `AI 사진 분류`: 번들(오프라인) ML Kit `image-labeling`·`face-detection`으로 온디바이스 분류(MediaStore 읽기 전용, 320px 썸네일만 디코딩, `suspendCancellableCoroutine` Task 래핑, 개별 실패 건너뛰기, 10장마다 진행률·실시간 카운트, 중단 시 부분 결과 보존). 카테고리 10종 **다중 태그**: 인물(얼굴 또는 라벨) · **아이·아기 후보**(Baby/Toddler/Infant/Child 라벨 ≥0.55 후보 — 나이 분류기 없음, `라벨 후보` 뱃지·`기본 라벨 기반 후보이며 오탐이 있을 수 있어요` 안내 필수) · 눈 감은 인물(얼굴 검출 + 양눈 열림 확률 <0.35) · 풍경 · 음식 · 반려동물 · 문서·영수증 · 물건·일상(미매칭 고신뢰 라벨 포함) · 스크린샷(파일명/경로) · 기타. 화면: 상단 `오프라인 온디바이스 · 인터넷 0` 보안 뱃지 → 분석 전 Empty Hero(예상 시간·`분류 시작`) → 분석 중 진행 카드+실시간 카테고리 카운트+`중단` → 분석 후 ① 2열 카테고리 개요(대표 썸네일·이모지 뱃지·`N장 · 용량`) ② 카테고리 상세(필터 칩+건수 배지, 후보 필터 앰버 안내, 3열 포토 그리드 코너 선택 토글, 라이트박스 미리보기 — 태그·신뢰도%·촬영일·용량·폴더·`휴지통 선택` 토글, 플로팅 바 `선택한 N장 · X MB`·`전체 선택 (N)`·`전체 해제`·`휴지통 이동`(DEV16: 상세 화면에 있으면 선택 0장이어도 바가 보여 `전체 선택` 항상 가능) → `createTrashRequest` 연속 배치, 30일 복구). 결과는 앱 내부 JSON 캐시(`photo_category_cache.json`, 전체 권한만)로 저장해 재진입 시 즉시 표시. **`android.permission.INTERNET`·`ACCESS_NETWORK_STATE`는 `tools:node="remove"`로 제거하고 최종 APK에서 0건 확인** |
| 일반 중복 파일(DEV13) | 홈 `정리 도구` → `파일 정리`: SAF `OpenDocumentTree`로 사용자가 고른 폴더(예: Download, Documents)를 `DocumentsContract.buildChildDocumentsUriUsingTree`로 재귀 탐색(깊이 8·최대 50,000개·진행률 `파일 X개 스캔 · 해시 Y / Z`·중단). 1차 동일 크기(양수, 2개 이상) 후보 → `ExactCore.digest` 스트리밍 SHA-256으로 완전 중복 그룹화. 보존 추천: 복사 표시(`(1)`/`복사본`/`사본`/`copy`/`복제`) 없는 원본 > 짧은 경로·이름 > 최신 수정일 > 안정 URI. 그룹 카드(파일명·경로·용량·수정일·확장자 뱃지·보존 라디오·체크박스)에서 **체크박스 기본 0개**, 보존 파일은 체크 불가·변경 시 자동 해제 → `선택한 N개 삭제` → **2단계 경고 다이얼로그**(`일반 파일은 휴지통을 거치지 않고 바로 삭제됩니다` → `정말 삭제할까요? 되돌릴 수 없습니다`) 후 승인한 체크 항목만 `DocumentsContract.deleteDocument` 삭제. 추가 저장소 권한 없음. DEV16: 필터된 그룹 기준 `보존 유지 · 나머지 전체 선택 (N개 · 용량)` 버튼(그룹별 보존 파일은 절대 체크하지 않음, `FileDupCore.selectAllNonKeep` 순수 함수 + `MainActivity.selectFileNonKeep` 2중 가드), `선택 해제` 버튼, 그룹 카드마다 작은 `나머지 선택` 버튼. 삭제는 기존 2단계 경고 다이얼로그 그대로 |
| 전체 파일 접근 중복 검사(DEV15) | `AndroidManifest.xml`에 `MANAGE_EXTERNAL_STORAGE`(`tools:ignore="ScopedStorage"`) 추가, `INTERNET`·`ACCESS_NETWORK_STATE` `tools:node="remove"` 유지. `FileDupScanner.hasAllFilesAccess()`(API 30+ `Environment.isExternalStorageManager()`)·`openAllFilesAccessSettings()`(`ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION` → 실패 시 `ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION` 폴백), `onResume`마다 권한 상태 자동 갱신. 범위 칩 3종: **`Download 전체`**(`Environment.getExternalStoragePublicDirectory(DIRECTORY_DOWNLOADS)`) / **`내장 메모리 전체`**(`Environment.getExternalStorageDirectory()`) / **`폴더 직접 선택`(SAF, 기존 유지)**. `java.io.File` 재귀 탐색(깊이 16·최대 100,000개·canonicalPath 방문 집합으로 심볼릭 링크 순환 방지·개별 오류 건너뛰기·취소·`checkScope`로 권한 철회 시 중단), `Android/`·`.thumbnails`·`.Trash`·숨김 폴더/파일 자동 제외, `FileDupCore.isInScope`로 Download/내장 범위 필터. 동일 크기 1차 필터 → `ExactCore.digest` SHA-256 → 기존 `FileDupCore` 그룹·보존 추천 100% 재사용. 확장자 필터 칩 `전체/문서/이미지/영상/압축/기타`(그룹별 건수). 삭제는 `FileDupCore.confirmedTargets`로 체크 + 비보존 항목만 허용해 `file://`는 `File.delete()`, `content://`는 `DocumentsContract.deleteDocument` 실행. `app/build.gradle.kts` `defaultConfig.ndk.abiFilters = ["arm64-v8a"]`로 S25 전용 경량 APK(디버그 111.7MB → 55.4MB). DEV16: 결과 상단 `보존 유지 · 나머지 전체 선택 (N개 · 용량)`·`선택 해제` 버튼과 그룹별 `나머지 선택` 버튼(보존 파일 절대 미체크) |
| 용량 리포트(DEV13) | 홈 `정리 도구` → `용량 리포트`: MediaStore 읽기 전용 조회(사진 + 동영상 권한 허용 시 동영상). 총 용량·개수 요약, **월별 용량 막대 차트**(`YYYY-MM`별 개수·합계, 최신 월 위, Compose Box 순수 구현·외부 차트 라이브러리 0, 최근 18개월), **대용량 TOP 50**(순위·썸네일·파일명·용량·날짜·폴더 뱃지·체크박스 기본 0개) → `선택한 N개 휴지통 이동`은 결과 탭과 같은 연속 배치 `createTrashRequest`(100장 배치 자동 이어서, 30일 내 복구). DEV16: `전체 선택 (N)`·`선택 해제` 버튼(TOP 50만 체크, 기본 0개), 동영상 행 `압축` 칩·`동영상 압축 · 대용량 동영상 절약 보관` 버튼으로 동영상 압축 화면 진입 |
| B컷 · 스크린샷(DEV13) | 홈 `정리 도구` → `B컷 · 스크린샷`: 64×64 그레이스케일 격자(`loadThumbnail` 96×96 기반)로 **라플라시안 분산 선명도**(`BLUR_THRESHOLD=25.0`)와 **평균 밝기**(`DARK_THRESHOLD=40.0`) 채점, 경로/파일명 `Screenshot`·`스크린샷` + 30일/90일/180일/365일 경과로 오래된 스크린샷 분류. 필터 칩 `흐림 의심 / 어두움 / 스크린샷 30일+ / 90일+ / 180일+ / 365일+`(개수 표시, DEV16에서 180일+·365일+ 추가), `전체 선택 (N)`·`선택 해제` 버튼(현재 필터 기준, 기본 0장), 안내 `AI가 아닌 선명도·밝기 기준 후보입니다. 꼭 확인 후 선택하세요`, **기본 0장 선택** 체크박스 → 사용자가 체크한 사진만 `createTrashRequest` 휴지통 이동. ML 모델 없음(순수 휴리스틱) |
| 동영상 압축 보관(DEV16) | 홈 `정리 도구` → `동영상 압축`(또는 용량 리포트의 동영상 행 `압축` 칩): MediaStore 읽기 전용 대용량 동영상 TOP 50 목록 → 영상 선택 시 원본 정보(파일명·해상도·길이·비트레이트·용량)와 프리셋 3종(**`균형 · 1080p H.265`** = 긴 변 최대 1080·영상 약 5 Mbps·추천 / **`최대 절약 · 720p H.265`** = 긴 변 최대 720·영상 약 2.5 Mbps / **`원본 해상도 · H.265`** = 해상도 유지·영상 약 8 Mbps). `data/VideoCompressCore.kt`(순수 Kotlin): 긴 변 캡 스케일(업스케일 없음, 짝수 치수), 회전 90/270 표시 치수 보정, 출력 파일명 `<원본명>_compressed_<preset>.mp4`, 절감 바이트·절감률(`-XX.X%`)·안전 판정(`savedBytes > 0`일 때만 beneficial). `data/VideoCompressor.kt`(Android, `@androidx.annotation.OptIn(UnstableApi::class)`): **Media3 Transformer 1.5.1**, 하드웨어 H.265/HEVC 우선 → 실패 시 **H.264 폴백**, `DefaultEncoderFactory`+`VideoEncoderSettings` 비트레이트, `ScaleAndRotateTransformation` 균등 스케일, 오디오 AAC 재인코딩, `Transformer.getProgress` 250ms 폴링 진행률·취소 시 `transformer.cancel()`, 캐시 임시 파일 → `MediaStore.Video.Media`(`VOLUME_EXTERNAL_PRIMARY`, `RELATIVE_PATH=Movies/PhotoLabCompressed/`, `IS_PENDING` 안전 저장)에 **새 파일**로 삽입 후 캐시 삭제 — **원본은 절대 덮어쓰지 않음**. 완료 카드: `원본 X → 압축본 Y`, `-XX.X% · X MB 절약`, 저장 위치·코덱, 압축본이 더 작으면 **`원본 휴지통 이동`** 버튼(`createTrashRequest`, OS 확인창, 30일 복구) 활성화 / 더 크거나 같으면 경고 배너 + 버튼 비활성화. 전 과정 오프라인·`INTERNET` 0 |
| 미지원/한계 | 회전·크롭·밝기 보정 매칭, 의미 기반 검색, 사진·동영상 영구 삭제·휴지통 비우기, 클라우드, 위치(EXIF) 접근, B컷·분류 임계값의 실제 사진 보정, 캐시 이후 갤러리 변경 자동 반영 |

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

## 테스트 현황 (DEV16)

- JVM 단위 테스트 **180개 / 19개 클래스 전부 통과** (CI run 53064679924, 커밋 159aee1): 기존 171개 + DEV16 신규 9개(`VideoCompressCoreTest` 7 신규, `QualityCoreTest` 6 → 7, `FileDupCoreTest` 12 → 13):
  - `VideoCompressCoreTest` 7 (신규): 프리셋 3종 설정(라벨·maxEdge 1080/720/null·비트레이트 범위 4~6 / 2~3 Mbps·fileKey·추천=균형·출력 경로 `Movies/PhotoLabCompressed/`·MIME·HEVC/H.264/AAC 상수) · 출력 파일명(`VID_20260101_compressed_balanced1080.mp4`, 확장자 없는 이름·다중 점·`.mkv`·불법 문자 치환·빈 이름→`video`·앞 점 제거·80자 상한) · 절감 계산(420.5MB→98.2MB = `-76.6%`·`322.3 MB`, 1바이트 절감도 beneficial, 같거나 큰 압축본은 `절감 없음`·`0 B`, 0/음수 입력 클램프) · 회전 90/270 표시 치수 스왑과 세로 targetSize · scaleFactor(4K→1080/720, 1920→0.5625, 업스케일 없음 1.0, 0 크기 방어) · targetSize 짝수 반올림(3840×2160→1080×608/720×404, 1081×1000→1080×998, 세로 UHD→608×1080, 이미 작으면 유지) · durationLabel(`-`/`0:00`/`0:42`/`3:07`/`59:59`/`1:02:03`).
  - `QualityCoreTest` +1 (총 7): `SCREENSHOT_180D`/`SCREENSHOT_365D` 경계(정확히 180일·179일 제외·364일은 180일+만·365/400일은 365일+·카메라 사진 제외·날짜 없음 제외), 필터 결과 목록, 칩 순서·라벨(`흐림 의심/어두움/스크린샷 30일+/90일+/180일+/365일+`), 상수 180/365. 기존 필터 테스트에 180/365일 빈 결과 확인 추가.
  - `FileDupCoreTest` +1 (총 13): `selectAllNonKeep`가 그룹별 보존 파일을 절대 포함하지 않음(추천 보존·사용자 지정 보존 모두), 카테고리 필터(문서/영상/이미지 빈 결과), 빈 목록, 선택 결과를 `checkedToDelete`·`confirmedTargets`에 넣어도 보존 파일 미포함·바이트 합계 확인.
- DEV16 APK: `app-debug.apk` **61,872,028 bytes** (DEV15 55,357,532 bytes 대비 **+6,514,496 bytes / +11.8%** — Media3 Transformer·Effect·Common 1.5.1 추가), sha256 `a418b980d223fef88b7dfbc8a710c2cca779bdd2130ba1f3b33c5b43163139b5`, `downloads/PhotoLab-build-53064679924/app/build/outputs/apk/debug/app-debug.apk`. `lib/` ABI는 `arm64-v8a`만(3개 `.so`, 비압축 19,520,192 bytes). versionCode `16`, versionName `0.1.0-dev16`.
- DEV16 APK 권한: `READ_EXTERNAL_STORAGE`(maxSdk 32), `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`, `MANAGE_EXTERNAL_STORAGE` + `com.photolab.personal.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`뿐 — **`INTERNET` 0건, `ACCESS_NETWORK_STATE` 0건, `WRITE_EXTERNAL_STORAGE` 0건.** Media3 AAR(`media3-common`·`media3-exoplayer`)가 `ACCESS_NETWORK_STATE`만 추가하며 기존 `tools:node="remove"`로 제거됨. lint **0 errors, 17 warnings**(InlinedApi 3, GradleDependency 10 — media3 1.5.1 포함, ChromeOsAbiSupport, DataExtractionRules, MissingApplicationIcon, OldTargetApi). dex에 `createTrashRequest`·`androidx.media3.transformer.Transformer`·`ScaleAndRotateTransformation`·`VideoCompressor`·`Movies/PhotoLabCompressed/`·`0.1.0-dev16` 포함, `createDeleteRequest` 없음.
- (DEV15) JVM 단위 테스트 **171개 / 18개 클래스 전부 통과** (CI run 53059825729, 커밋 26bbb2f): 기존 167개 + DEV15 신규 4개(`FileDupCoreTest` 8 → 12):
  - `FileDupCoreTest` +4: 시스템 폴더 제외 판별(`Android`, `Android/data`, `Android/obb`, `.thumbnails`, `.Trash`, 숨김 폴더, 경로 세그먼트) · `Download`/`내장 메모리 전체`/SAF 스캔 경로 필터(Download 밖·비슷한 이름 `Downloads`·시스템 폴더·타 볼륨 제외, 루트 끝 슬래시 정규화) · `file://` URI 경로 디코딩·`content://` 구분 및 `confirmedTargets` 최종 삭제 가드(보존·미체크·비멤버·중복 요청 제외, 보존 변경 시 반영) · 확장자 카테고리 6종·그룹 필터·카테고리별 그룹 수.
- DEV15 APK: `app-debug.apk` **55,357,532 bytes** (DEV14 111,679,544 bytes 대비 **-56,322,012 bytes / -50.4%**), sha256 `0a831b549b2d7748152b4d0c4842271471b5889252376a1d72274ec8a87ff283`, `downloads/PhotoLab-build-53059825729/app/build/outputs/apk/debug/app-debug.apk`. `lib/` ABI는 `arm64-v8a`만(3개 `.so`, 비압축 18.62MB).
- DEV15 APK 권한: `READ_EXTERNAL_STORAGE`(maxSdk 32), `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`, **`MANAGE_EXTERNAL_STORAGE`(신규)** + `com.photolab.personal.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`뿐 — **`INTERNET` 0건, `ACCESS_NETWORK_STATE` 0건, `WRITE_EXTERNAL_STORAGE` 0건.**
- DEV14: JVM 단위 테스트 167개 / 18개 클래스 — CI run 52978995889, 커밋 6cde281 (상세 내역은 아래 DEV14 항목과 `TEST_REPORT.md`).
- JVM 단위 테스트 **167개 / 18개 클래스 전부 통과** (CI run 52978995889, 커밋 6cde281): 기존 141개 + DEV14 신규 26개:
  - `PhotoCategoryTest` 26 (신규): 임계값 상수(라벨 0.5·아기 0.55·눈 감음 0.35), 얼굴 검출→인물, 인물 라벨·신뢰도 경계, 얼굴+양눈 감음 다중 태그, 아기 후보 신뢰도 경계(0.54/0.55/0.49)와 Baby/Toddler/Infant/Child 키워드, 아기 후보→항상 인물 동반·enum 순서, 풍경·음식(다중 단어)·반려동물·문서(토큰 매칭: Notebook≠book)·물건 라벨, 미인식 고신뢰 라벨→물건, 저신뢰/빈 라벨→기타, 스크린샷 경로·파일명 규칙과 공존 태그, 다중 태그 조합, 카테고리별 장수·용량 합산, `summarize` 정렬·최신 커버, `filter` 최신순, `selectedBytes`, `confidenceFor`, `tagText` 8종, `percent` 반올림·클램프, `isCandidate`, 라벨·shortLabel·안내 문구.
- (DEV13) JVM 단위 테스트 141개 / 17개 클래스 — CI run 52975861764, 커밋 29de912: 기존 121개 + 신규 20개:
  - `FileDupCoreTest` 8 (신규): 동일 크기 1차 후보 필터(양수·2개 이상), 크기+SHA-256 그룹화(다른 크기/해시 비그룹), `(1)`/`복사본`/`copy` 없는 원본 우선 보존 추천, 짧은 경로 → 최신 수정일 → 안정 URI, `keepUri` 폴백, 명시 체크만·보존 제외 삭제 후보, 확보 용량·`applyDeleted`(2개 미만 그룹 제거·보존 승계), 확장자 뱃지.
  - `StorageStatsCoreTest` 6 (신규): TOP 50 정렬·상한·0바이트 제외, 동률 안정 ID, 월별 합산·개수·최신 월 우선·날짜 없음 제외, `monthKey` 타임존 경계, 합계·최대월·라벨·막대 비율(최소 3%·상한 1.0), 사진/동영상 key 분리.
  - `QualityCoreTest` 6 (신규): `toGray` 박스 평균 리샘플·잘못된 입력 예외, 평탄·저진폭 사인파(흐림 후보) vs 체커보드(선명) 선명도 구분, 어두운/밝은 luma 구분·임계값 경계, 스크린샷 경로/파일명 판별, 30일/90일 경과 판정(경계·날짜 없음·카메라 사진 제외), 필터별 선택·개수·안내 문구.
- (DEV12) JVM 단위 테스트 121개 / 14개 클래스 — CI run 52958787540, 커밋 9a2ba49: 기존 97개 + 신규 24개:
  - `TrashPolicyTest` 17 (+9): 유사(C) 체크박스 기본 0장·명시 체크한 ID만·미체크 그룹 제외·라디오 유형 불변, 전원 체크 시에도 명시 체크만, toggleTrash 추가/제거/비멤버 무시, applyTrash 후 체크 상태 필터, 연속 배치 큐(250장 → 3배치, 다음 배치 계산, 진행/완료 안내, 취소 시 중단·완료 장수), startQueue 중복 제거·빈 입력, queueNotice.
  - `VideoCoreTest` 5 (신규): 동일 크기 1차 후보 필터, 크기+SHA-256 완전 중복 그룹화(다른 크기 비그룹), 보존 추천 우선순위, 재생 길이 포맷(`01:23`, `1:02:03`), 동영상 표시 메타.
  - `SnapshotBackupTest` 13 (+4): 유사 체크 상태(`trashIds`)·동영상(V) 그룹·길이(`dur`) 왕복, DEV11 레거시 백업 하위 호환, 손상된 `trash`/`dur` 거절, 비멤버·비유사 체크 무시.
  - `DisplayFormatTest` 12 (+2): 동영상 유형 라벨, C 확보 용량은 체크한 사진만·Hero 합계에 V 포함, metaLine 길이 우선.
  - `PermissionPolicyTest` 14 (+4): `videoResolve` 경계(33+는 `READ_MEDIA_VIDEO`, 32 이하는 legacy).
  - 기존: SessionPolicy 7, RevisionPolicy 6, ExactCore 9, VisualCore 6, SimilarCore 7, ReviewGroupKey 6, ImageFixture 7, CollectionChangePolicy 8, FailureMessage 4.
- 합성 픽스처로 확인한 범위: JPEG 재압축(q85/q50)·1/2·1/4 리사이즈 → 변형 중복(B) 검출. 90° 회전·20% 크롭·밝기 +15% → 미검출(현재 미지원, 5% 테두리 크롭은 0.97 미만).
- S25 실기기 DEV11 실사용 피드백: 완전 중복·변형 중복 정상 동작 확인, 100장씩 제한 불편(전체 한 번에 이동 요청), 유사는 지울 사진을 직접 고르고 싶음, 동영상·일반 파일 중복 요청 → DEV12에서 유사 체크박스·연속 휴지통·동영상 중복 반영, 일반 파일(SAF) 중복은 DEV13.
- S25 실기기(DEV10, `21f4bda`): 9,001장 수집·헤더 오류 0·약 4분·완전 389그룹/778장·변형 82그룹/207장·유사 344그룹/817장, 경고 문구 정상 표시 확인. 자세한 내용은 `TEST_REPORT.md`.
- **미검증**: DEV16 S25 실기기(4개 화면 전체 선택/해제 390dp·보존 유지 나머지 전체 선택 후 2단계 삭제, 스크린샷 180일+/365일+ 칩과 개수, 동영상 압축 3종 프리셋 실제 변환 시간·발열·H.265/H.264 폴백·진행률·취소, `Movies/PhotoLabCompressed/` 저장 파일 갤러리 표시·용량 비교 정확도·압축 후 원본 휴지통 이동/복구, `Transformer` 1.5.1의 content:// 입력·회전 영상 처리), DEV15 S25 실기기(전체 파일 접근 설정 이동·복귀 `ON_RESUME` 갱신, `Download 전체`/`내장 메모리 전체` 실제 탐색 시간·`File.delete()` 삭제·MediaStore 반영, 시스템 폴더 제외·심볼릭 링크·대용량 100,000개 한도, 확장자 칩 390dp, 55.4MB APK 설치), DEV14 S25 실기기(번들 ML Kit 최초 실행·9,000장 실제 분류 시간/배터리, 얼굴·눈 감음·아기 후보 정확도/오탐, 실시간 카운트·중단 부분 결과·캐시 재진입, 라이트박스·플로팅 바 390dp, 분류 후 휴지통 연속 배치, 권한 제거 상태 비정상 종료 여부), DEV13 S25 실기기(SAF 폴더 선택·재귀 탐색·해시 진행률, 2단계 경고 다이얼로그 후 실제 `deleteDocument` 삭제·실패, 월별 차트·TOP 50·도구 화면 휴지통 이동, B컷 실제 사진 오탐/정확도·9,000장 처리 시간), DEV12 S25 실기기(동영상 권한·연속 배치·체크박스·4칸 세그먼트·백업 왕복), 30,000장 성능, 릴리스 서명. 자세한 내용은 `TEST_REPORT.md`.

## S25 실기기 설치·권한·성능 테스트 체크리스트

1. **설치**: Actions에서 `PhotoLab-debug`의 `app-debug.apk`를 내려받아 S25에 복사 → 파일 앱에서 열어 "출처를 알 수 없는 앱 설치" 허용 후 설치. 이전 빌드가 있으면 제거 후 설치.
2. **권한(전체)**: 첫 실행 → "사진 접근 권한 요청" → **모두 허용**. 홈 Hero 카드에 상태 배지가 "대기 중"으로 표시되는지 확인.
3. **부분 권한 경계**: 설정에서 사진 권한을 "선택한 사진만 허용"으로 바꾸고 복귀 → "선택한 사진만 접근 가능"으로 바뀌고 이전 결과·이전 기록이 사라지는지 확인. 다시 전체 허용 후 재분석.
4. **분석·성능**: "사진 목록 분석" 시작 → 단계별 프로그레스(사진 목록 수집 중 → 해시 검사 X / Y → 유사 분석 X / Y)와 "분석 완료"까지 완주 확인. 도중 다른 앱 사진이 추가돼도 전체 실패 없이 완료되고, 변동이 있었으면 앰버 배너 "분석 중 사진 목록이 일부 변경됨 · 변경된 항목은 제외됨 · 필요 시 재분석"이 표시되는지 확인.
5. **결과 UI(DEV12)**: 결과 탭에서 `완전/변형/유사/동영상` 4세그먼트(그룹 수 배지)가 390dp 폭에서 넘침 없이 보이는지 확인. A/B/V 그룹 카드의 라디오·`보존 추천`/`보존 선택` 뱃지, **유사(C) 그룹의 체크박스(기본 전부 미체크 = 0장 선택, 카드 행·확대 다이얼로그에서 토글, `선택한 N장 휴지통 이동` / 0장이면 `지울 사진을 체크하세요` 비활성)** 확인.
6. **동영상 중복**: 홈 `동영상 중복 함께 분석` 카드 또는 설정 탭에서 `동영상 접근 권한 허용` → 분석 시 `동영상 검사 X / Y` 단계가 추가되고 `동영상` 탭에 같은 동영상 중복 그룹(재생 길이 `01:23`·해상도·용량·날짜·재생 아이콘 썸네일·보존 라디오·휴지통 이동)이 표시되는지 확인. 권한을 거부해도 사진 분석은 그대로 완료되는지 확인.
7. **백업/복원**: 설정 → "결과·선택 내보내기 (JSON)" → 다운로드 폴더에 `photolab-backup-YYYYMMDD-HHmm.json` 저장 확인 → 앱 제거 후 새 APK 설치(권한 모두 허용) → 설정 → "백업 불러오기 (JSON)" → 재분석 없이 결과 탭에 이전 그룹·보존 선택·유사 체크 상태·동영상 그룹·파일명 정보가 복원되는지 확인. DEV11 백업 파일도 그대로 불러와지는지 확인. 깨진 JSON 파일은 오류 배너와 함께 거절되는지 확인.
8. **휴지통 이동(연속 배치 포함)**: 그룹 카드에서 보존할 사진을 라디오로 고른 뒤 "나머지 N장 휴지통 이동" → OS 확인창 → 승인하면 해당 사진만 목록에서 사라지고 보존 선택 사진은 남는지, 취소하면 아무것도 바뀌지 않는지 확인. 유사(C)는 체크한 사진만 이동하고 보존 추천은 체크하지 않으면 남는지 확인. 결과 탭의 "전체 N장 한 번에 휴지통 이동"이 100장을 넘으면 OS 확인창에서 승인할 때마다 `1/N 배치 완료 · 다음 배치 진행 중 (남은 M장)` 안내와 함께 다음 확인창이 자동으로 뜨는지, 중간에 취소하면 그 즉시 멈추고 완료 장수·남은 장수를 안내하는지, 끝까지 가면 `총 N장 휴지통 이동 완료`가 뜨는지 확인. 갤러리 휴지통에서 30일 내 복구 가능한지, 사진/동영상 앱에서 영구 삭제되지 않았는지 확인.
9. **알려진 한계 확인**: 90° 회전본, 큰 크롭본, 밝기 보정본은 검출되지 않는 것이 현재 사양이다(오탐으로 잡히지 않는지 확인). Android 10(API 29)에서는 휴지통 버튼이 "휴지통 이동은 Android 11 이상에서 지원됩니다" 사유와 함께 비활성화된다.
10. **파일 정리(DEV13)**: 홈 → `정리 도구` → `파일 정리` → `폴더 선택해 중복 찾기` → 파일 앱에서 폴더(예: Download) 선택 → `파일 X개 스캔 · 해시 Y / Z` 진행 후 중복 그룹 카드(파일명·경로·용량·수정일·확장자 뱃지·보존 라디오) 표시 확인. 보존 라디오를 바꾸면 그 파일의 체크가 자동 해제되는지, 체크박스 기본값이 전부 미선택(0개)인지, 보존 파일 체크박스가 비활성인지 확인. 1개 이상 체크 → `선택한 N개 삭제` → 1차 경고(`일반 파일은 휴지통을 거치지 않고 바로 삭제됩니다`) → `계속` → 2차 확인(`정말 삭제할까요? 되돌릴 수 없습니다`) → `삭제 실행` 후 해당 파일만 사라지고 보존 파일·다른 파일은 남는지 파일 앱에서 확인. 취소 시 아무것도 삭제되지 않는지 확인.
11. **용량 리포트(DEV13)**: 홈 → `정리 도구` → `용량 리포트` → 총 용량·사진/동영상 개수, 월별 막대 차트(최신 월 위, 최근 18개월) 표시 확인. `대용량 TOP 50`에서 체크박스(기본 0개)로 1개 이상 선택 → `선택한 N개 휴지통 이동` → OS 확인창 승인 → 목록에서 사라지고 갤러리 휴지통에서 30일 내 복구 가능한지 확인. 동영상 권한 허용 시 동영상도 함께 집계·`동영상` 뱃지가 보이는지 확인.
12. **B컷 · 스크린샷(DEV13)**: 홈 → `정리 도구` → `B컷 · 스크린샷` → 안내 문구(`AI가 아닌 선명도·밝기 기준 후보입니다. 꼭 확인 후 선택하세요`) 확인 → `B컷 분석 시작` → `사진 분석 X / Y` 진행·중단 동작 확인 → 필터 칩 `흐림 의심 / 어두움 / 스크린샷 30일+ / 90일+`(개수) 전환 확인. 기본 0장 선택, 흔들린/어두운 사진이 후보로 뜨는지, 실제로는 선명한 사진이 오탐되지 않는지 표본 확인 → 체크한 사진만 `선택한 N장 휴지통 이동`으로 이동하고 취소 시 변화 없음 확인.
13. **도구 화면 경계**: 각 도구 화면에서 상단 뒤로가기 → 홈 복귀, 하단 내비 `홈/결과/설정` 탭 시 도구가 닫히는지, 390dp 폭에서 카드·칩·버튼이 넘치지 않는지 확인.
14. **AI 사진 분류(DEV14)**: 홈 → `정리 도구` 최상단 `✨ AI 사진 분류` → 헤더 `오프라인 온디바이스 · 인터넷 0` 뱃지 확인 → (재진입 시 이전 결과가 캐시로 바로 뜨는지) → `분류 시작` → 진행률 바·`N / M장 · %`·실시간 카테고리 카운트 카드 확인 → `중단` 시 그때까지 분류된 결과가 남는지 확인 → 완료 후 2열 카테고리 카드(대표 썸네일·`N장 · 용량`, `아이·아기 후보` 카드 `라벨 후보` 뱃지·`기본 라벨 기반 후보이며 오탐이 있을 수 있어요` 문구) 확인 → 카테고리 탭 → 필터 칩(전체 + 10종 건수 배지), `아이 후보`/`눈 감음` 선택 시 앰버 안내 1줄 확인 → 3열 그리드에서 타일 탭 → 라이트박스(태그·신뢰도%·촬영일·용량·폴더·`휴지통 선택` 토글) 확인 → 코너 토글로 1장 이상 선택 → 플로팅 바(`선택한 N장 · X MB`·`전체 해제`·`휴지통 이동`) → OS 확인창 승인 시 목록·카운트 감소, 갤러리 휴지통 30일 복구 확인. 분류 정확도 표본 점검(인물/풍경/음식/문서/아기 후보 오탐 여부) 및 기기 설정에서 Photo Lab 권한에 인터넷 관련 항목이 없는지 확인.
15. **파일 정리 전체 파일 접근(DEV15)**: 홈 → `정리 도구` → `파일 정리` → 권한 없을 때 안내 카드의 `모든 파일 접근 허용하기` → 시스템 설정(특수 권한 → 모든 파일 접근)에서 Photo Lab 허용 → 뒤로가기 → `ON_RESUME`으로 화면이 바로 `검사 범위` 칩(기본 `Download 전체`)으로 바뀌는지 확인. `Download 전체` 선택 → `중복 검사 시작` → `파일 X개 스캔 · 해시 Y / Z` 진행·`탐색 중단` 확인 → 중복 그룹 카드·확장자 필터 칩(`전체/문서/이미지/영상/압축/기타`) 전환 확인. `내장 메모리 전체` 검사 시 `Android/`·`.thumbnails`·`.Trash` 안의 파일이 목록에 나오지 않는지, `폴더 직접 선택`(SAF)이 기존처럼 동작하는지 확인. 체크박스 기본 0개·보존 라디오 변경 시 체크 해제·2단계 경고 다이얼로그 후 `삭제 실행` 시 체크한 `file://` 파일만 삭제되고 보존 파일·다른 파일은 남는지 파일 앱에서 확인. 취소 시 아무것도 삭제되지 않는지, 설정 → 앱 권한에 인터넷 관련 항목이 없는지 확인.
16. **DEV16 전체 선택·스크린샷 180/365일·동영상 압축**: ① B컷·스크린샷: 필터 칩 `스크린샷 180일+ / 365일+`(개수) 확인, `전체 선택 (N)`으로 현재 필터 후보만 체크되고 `선택 해제`로 0장 → 휴지통 이동은 OS 확인창 후 체크한 사진만. ② 용량 리포트: `전체 선택 (50)`·`선택 해제`, 동영상 행의 `압축` 칩·`동영상 압축 · 대용량 동영상 절약 보관` 버튼으로 압축 화면 진입. ③ AI 사진 분류: 카테고리 상세 플로팅 바의 `전체 선택 (N)`·`전체 해제`·`휴지통 이동`, 선택 0장일 때도 바가 보이고 전체 선택 가능. ④ 파일 정리: `보존 유지 · 나머지 전체 선택 (N개 · 용량)`을 눌러도 보존 파일은 체크되지 않는지, `선택 해제`, 그룹별 `나머지 선택` 후 기존 2단계 경고 다이얼로그로 삭제. ⑤ 동영상 압축: 큰 동영상 선택 → 원본 정보(해상도·길이·비트레이트·용량)와 프리셋 3종(균형 1080p 추천 / 최대 절약 720p / 원본 해상도 H.265) → `압축 시작` → `변환 XX%` 진행 바·`압축 취소`(취소 시 원본 그대로) → 완료 후 전후 비교 카드(`원본 → 압축본`, `-XX.X% · X MB 절약`)와 `Movies/PhotoLabCompressed/` 저장 파일을 파일 앱·갤러리에서 확인 → `원본 휴지통 이동`은 압축본이 더 작을 때만 활성화, OS 확인창 승인 후 갤러리 휴지통 30일 복구 확인. 압축본이 원본보다 큰 경우 경고 배너와 버튼 비활성 확인.
