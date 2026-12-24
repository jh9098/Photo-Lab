# Photo Lab DEV01
Android Studio에서 프로젝트를 열고 SDK 35 및 Gradle 8.9, JDK 17을 준비한다. Gradle 설치 환경에서 `gradle wrapper --gradle-version 8.9` 실행 후 `./gradlew test assembleDebug` (Windows: gradlew.bat test assembleDebug). 실제 빌드 미검증 상태이며 APK는 포함하지 않는다.

DEV06: 변형 중복 후보 분석 추가. 실제 APK 빌드 미실행.

DEV08: Windows users with JDK 17, SDK 35 and Gradle 8.9 installed can run BUILD_WINDOWS.bat. It builds a debug-signed APK only if Gradle tests and assembly succeed. Keep the same debug keystore for updates. No APK included. Full rescans reset saved review choices to avoid reusing stale decisions.
