# Photo Lab

개인용 갤럭시(Android) 사진·동영상 정리 후보 분석 앱. 기기 안에서만 사진을 분석해 **완전 중복(A) / 변형 중복(B) / 유사 사진(C) / 동영상 중복(V)** 그룹과 보존 후보를 보여준다. 분석은 읽기 전용이며, 앱이 임의로 원본을 지우거나 바꾸지 않는다. 정리 후보는 **사용자 승인 기반 공식 휴지통 이동(`MediaStore.createTrashRequest`, 갤러리 휴지통에서 30일 내 복구 가능)** 으로만 옮길 수 있고, **영구 삭제 기능과 `INTERNET` 권한은 없다.**

- 최신 상태: **DEV12** (v0.1.0-dev12, versionCode 12), CI 빌드 green — 유사 사진(C) 체크박스 선택, 전체 연속 일괄 휴지통 이동(자동 이어서 진행), 동영상 중복 찾기(`READ_MEDIA_VIDEO`, 선택 권한) 추가. S25 실기기 DEV12 검증 대기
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
| UI/UX(DEV11/12) | 다크/라이트 Material 3 테마, 브랜드 헤더(`Photo Lab` + `읽기 전용` + 버전), 홈 Hero 요약 카드(확보 가능 용량 — 동영상·선택 유사 포함, 정리 후보, A·B·C·V 4타일), `동영상 중복 함께 분석` 권한 카드, 단계별 프로그레스(`해시 검사 X / Y`, `유사 분석 X / Y`, `동영상 검사 X / Y`), 앰버 경고 배너, 설정 카드 |
| 미지원/한계 | 회전·크롭·밝기 보정 매칭, 의미 기반 검색, 영구 삭제·휴지통 비우기, 클라우드, 일반 파일(SAF 폴더) 중복(DEV13 예정), 위치(EXIF) 접근 |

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

## 테스트 현황 (DEV12)

- JVM 단위 테스트 **121개 / 14개 클래스 전부 통과** (CI run 52958787540, 커밋 9a2ba49): 기존 97개 + 신규 24개:
  - `TrashPolicyTest` 17 (+9): 유사(C) 체크박스 기본 0장·명시 체크한 ID만·미체크 그룹 제외·라디오 유형 불변, 전원 체크 시에도 명시 체크만, toggleTrash 추가/제거/비멤버 무시, applyTrash 후 체크 상태 필터, 연속 배치 큐(250장 → 3배치, 다음 배치 계산, 진행/완료 안내, 취소 시 중단·완료 장수), startQueue 중복 제거·빈 입력, queueNotice.
  - `VideoCoreTest` 5 (신규): 동일 크기 1차 후보 필터, 크기+SHA-256 완전 중복 그룹화(다른 크기 비그룹), 보존 추천 우선순위, 재생 길이 포맷(`01:23`, `1:02:03`), 동영상 표시 메타.
  - `SnapshotBackupTest` 13 (+4): 유사 체크 상태(`trashIds`)·동영상(V) 그룹·길이(`dur`) 왕복, DEV11 레거시 백업 하위 호환, 손상된 `trash`/`dur` 거절, 비멤버·비유사 체크 무시.
  - `DisplayFormatTest` 12 (+2): 동영상 유형 라벨, C 확보 용량은 체크한 사진만·Hero 합계에 V 포함, metaLine 길이 우선.
  - `PermissionPolicyTest` 14 (+4): `videoResolve` 경계(33+는 `READ_MEDIA_VIDEO`, 32 이하는 legacy).
  - 기존: SessionPolicy 7, RevisionPolicy 6, ExactCore 9, VisualCore 6, SimilarCore 7, ReviewGroupKey 6, ImageFixture 7, CollectionChangePolicy 8, FailureMessage 4.
- 합성 픽스처로 확인한 범위: JPEG 재압축(q85/q50)·1/2·1/4 리사이즈 → 변형 중복(B) 검출. 90° 회전·20% 크롭·밝기 +15% → 미검출(현재 미지원, 5% 테두리 크롭은 0.97 미만).
- S25 실기기 DEV11 실사용 피드백: 완전 중복·변형 중복 정상 동작 확인, 100장씩 제한 불편(전체 한 번에 이동 요청), 유사는 지울 사진을 직접 고르고 싶음, 동영상·일반 파일 중복 요청 → DEV12에서 유사 체크박스·연속 휴지통·동영상 중복 반영, 일반 파일(SAF) 중복은 DEV13.
- S25 실기기(DEV10, `21f4bda`): 9,001장 수집·헤더 오류 0·약 4분·완전 389그룹/778장·변형 82그룹/207장·유사 344그룹/817장, 경고 문구 정상 표시 확인. 자세한 내용은 `TEST_REPORT.md`.
- **미검증**: DEV12 S25 실기기(동영상 권한·연속 배치·체크박스·4칸 세그먼트·백업 왕복), 30,000장 성능, 릴리스 서명. 자세한 내용은 `TEST_REPORT.md`.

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
