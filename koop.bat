@echo off
setlocal EnableExtensions

set "KOOP_VERSION=0c83db560f2fae3bf8849210744b31e14d9704e4"
set "KOOP_URL=https://github.com/varlanv/koop"
set "JDK=zulu27.30.201-ca-jdk27.0.1.1"
set "JDK_URL=https://cdn.azul.com/zulu/bin/"
set "JDK_SHA256_win_x64=f5424ea36f832aa28a0441a57ffb1dfe2cd3d903802c0a36d22576b1acc430ec"
set "JDK_SHA256_win_aarch64=699459a58243a296af0d6beb03e03a58e4a3706f27ac5abd96256f0858a704b2"

set "HOME_DIR=%USERPROFILE%\.koop"
set "DIR=%HOME_DIR%\versions\%KOOP_VERSION%"
if not defined KOOP_VERSION goto unset
if exist "%DIR%\ready" goto run
if not defined KOOP_URL goto unset
call :install
if errorlevel 1 exit /b 1

:run
"%DIR%\bin\koop.bat" %*

:unset
echo koop: KOOP_VERSION or KOOP_URL is not set in %~f0 1>&2
exit /b 2

:install
set "ARCH="
if /i "%PROCESSOR_ARCHITECTURE%"=="AMD64" set "ARCH=x64"
if /i "%PROCESSOR_ARCHITECTURE%"=="ARM64" set "ARCH=aarch64"
if not defined ARCH (
    echo koop: CPU %PROCESSOR_ARCHITECTURE% is not supported 1>&2
    exit /b 1
)
set "JDK_DIR=%HOME_DIR%\jdks\%JDK%"
set "JAVA=%JDK_DIR%\bin\java.exe"
set "WORK=%HOME_DIR%\work.%RANDOM%%RANDOM%"
if exist "%WORK%" rmdir /s /q "%WORK%"
mkdir "%WORK%\jdk"
if not exist "%HOME_DIR%\jdks" mkdir "%HOME_DIR%\jdks"

if exist "%JAVA%" goto bootstrap
call set "EXPECTED=%%JDK_SHA256_win_%ARCH%%%"
echo koop: downloading %JDK% 1>&2
curl.exe -fsSL --connect-timeout 60 --speed-limit 1 --speed-time 60 -o "%WORK%\jdk.zip" "%JDK_URL%%JDK%-win_%ARCH%.zip"
if errorlevel 1 goto failed
call :check "%WORK%\jdk.zip" "%EXPECTED%"
if errorlevel 1 goto failed
tar.exe -xf "%WORK%\jdk.zip" -C "%WORK%\jdk" --strip-components=1
if errorlevel 1 goto failed
if exist "%JAVA%" goto bootstrap
if exist "%JDK_DIR%" rmdir /s /q "%JDK_DIR%"
move "%WORK%\jdk" "%JDK_DIR%" >nul
if errorlevel 1 goto failed

:bootstrap
curl.exe -fsSL --connect-timeout 60 --speed-limit 1 --speed-time 60 -o "%WORK%\Bootstrap.java" "%KOOP_URL%/raw/%KOOP_VERSION%/Bootstrap.java"
if errorlevel 1 goto failed
"%JAVA%" "-Dkoop.home=%HOME_DIR%" "%WORK%\Bootstrap.java" "%KOOP_VERSION%" "%KOOP_URL%"
if errorlevel 1 goto failed
rmdir /s /q "%WORK%"
exit /b 0

:failed
rmdir /s /q "%WORK%"
exit /b 1

:check
set "ACTUAL="
for /f "skip=1 tokens=*" %%h in ('certutil -hashfile "%~1" SHA256') do if not defined ACTUAL set "ACTUAL=%%h"
set "ACTUAL=%ACTUAL: =%"
if /i "%ACTUAL%"=="%~2" exit /b 0
echo koop: wrong checksum of %~nx1 1>&2
exit /b 1
