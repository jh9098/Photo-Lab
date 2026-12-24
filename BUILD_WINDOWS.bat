@echo off
setlocal
cd /d "%~dp0"
if exist gradlew.bat goto build
where gradle >nul 2>&1
if errorlevel 1 (
 echo Gradle 8.9 is required. Install it or use Android Studio with Gradle 8.9.
 pause
 exit /b 1
)
call gradle wrapper --gradle-version 8.9
if errorlevel 1 goto fail
:build
call gradlew.bat testDebugUnitTest assembleDebug
if errorlevel 1 goto fail
if not exist app\build\outputs\apk\debug\app-debug.apk goto fail
explorer "%CD%\app\build\outputs\apk\debug"
pause
exit /b 0
:fail
echo Build failed. Check JDK 17, Android SDK 35 and dependency access.
pause
exit /b 1
