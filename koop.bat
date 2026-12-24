@echo off
setlocal EnableExtensions

set "KOOP_VERSION="
set "KOOP_URL="
set "BOOTSTRAP_SHA256="
set "SOURCES_SHA256="
set "JDK=jdk-27+35"
set "JDK_URL=https://github.com/adoptium/temurin27-binaries/releases/download/jdk-27%%2B35/OpenJDK27U-jdk_"
set "JDK_TAIL=_hotspot_27_35"
set "JDK_SHA256_x64_windows=2031c9c5c624737ed29a0624caaf5bcc25e74235834c28b4bfa88f7ba7a40e4a"

set "HOME_DIR=%USERPROFILE%\.koop"
set "DIR=%HOME_DIR%\versions\%KOOP_VERSION%"
if not defined KOOP_VERSION goto unset
if exist "%DIR%\ready" goto run
if not defined KOOP_URL goto unset
call :install
if errorlevel 1 exit /b 1

:run
call "%DIR%\bin\koop.bat" %*
exit /b %ERRORLEVEL%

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
call set "EXPECTED=%%JDK_SHA256_%ARCH%_windows%%"
if not defined EXPECTED (
    echo koop: no JDK for %ARCH% windows 1>&2
    goto failed
)
echo koop: downloading %JDK% 1>&2
curl.exe -fsSL --connect-timeout 60 --speed-limit 1 --speed-time 60 -o "%WORK%\jdk.zip" "%JDK_URL%%ARCH%_windows%JDK_TAIL%.zip"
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
curl.exe -fsSL --connect-timeout 60 --speed-limit 1 --speed-time 60 -o "%WORK%\Bootstrap.java" "%KOOP_URL%/%KOOP_VERSION%/Bootstrap.java"
if errorlevel 1 goto failed
call :check "%WORK%\Bootstrap.java" "%BOOTSTRAP_SHA256%"
if errorlevel 1 goto failed
"%JAVA%" "%WORK%\Bootstrap.java" "%KOOP_VERSION%" "%KOOP_URL%" "%SOURCES_SHA256%" "%HOME_DIR%"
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
