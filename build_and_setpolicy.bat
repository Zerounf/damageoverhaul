@echo off
chcp 65001 >nul 2>&1
echo ============================================
echo  Step 1: Set PowerShell Execution Policy
echo ============================================
powershell -ExecutionPolicy Bypass -Command "Set-ExecutionPolicy -ExecutionPolicy RemoteSigned -Scope CurrentUser -Force; Write-Host 'Execution Policy set to RemoteSigned (CurrentUser)'"
echo.
echo ============================================
echo  Step 2: Set JAVA_HOME to JDK 17
echo ============================================
set "JAVA_HOME=C:\Program Files\Microsoft\jdk-17.0.7.7-hotspot"
echo JAVA_HOME=%JAVA_HOME%
echo.

echo ============================================
echo  Step 3: Run Gradle Build
echo ============================================
call gradlew.bat build
echo.
echo ============================================
echo  Build finished with exit code: %ERRORLEVEL%
echo ============================================
pause
