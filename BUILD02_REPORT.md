# BUILD02 — 빌드 호환성 및 CI 준비
- DEV08 ZIP 28개 파일 CRC PASS. 원본 보존.
- AGP 8.7.3 / Gradle 8.9 / Java 17 / SDK 35 유지. Kotlin 및 Compose plugin 2.0.21, KSP 2.0.21-1.0.28, Room 2.6.1, BOM 2024.12.01 유지. 정적 버전 검토 PASS; 실제 의존성 해석 및 Android 컴파일 미검증.
- Manifest 읽기 권한만 선언, 인터넷/쓰기 권한 없음. 앱 ID com.photolab.personal 유지.
- CI는 wrapper JAR 없이 setup-gradle로 8.9 설치. 수동 workflow_dispatch만 사용. JDK 17 및 SDK 35 설치, 단위 테스트/assembleDebug/lintDebug, apksigner 검증, SHA256 및 artifact 업로드.
- 서명: 초기 debug APK는 테스트용이며 CI 실행마다 debug 키가 달라질 수 있음. 지속 업데이트용 독립 release 키는 별도 안전한 보관 및 사용자 승인 후 구성. JunkShort 키 재사용 금지.
- 로컬 환경 Java 21만 확인, gradle 및 Android SDK 환경 변수 없음. 실제 CI 미실행, APK 미생성. Actions 버전 및 runner 접근은 실제 실행에서 검증.
- BUILD03: 별도 private 저장소 생성, BUILD02 소스 업로드, Actions 권한 확인. 기존 저장소 변경 금지. BUILD04에서 실제 실행 및 오류 수정.
