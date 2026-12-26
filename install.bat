@echo off
setlocal
title Wallpaper Studio APK Installer

set "ROOT=%~dp0"
set "TOOLS=%ROOT%.tools\platform-tools"
set "ADB=%TOOLS%\adb.exe"
set "APK=%USERPROFILE%\Downloads\app-debug.apk"

echo.
echo ==========================================
echo       Wallpaper Studio APK Installer
echo ==========================================
echo.

if not exist "%ADB%" (
  echo ADB tools not found. Downloading official Android Platform-Tools...
  if not exist "%ROOT%.tools" mkdir "%ROOT%.tools"
  powershell -NoProfile -ExecutionPolicy Bypass -Command "try { Invoke-WebRequest -Uri 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip' -OutFile '%ROOT%.tools\platform-tools.zip' } catch { exit 1 }"
  if errorlevel 1 (
    echo Download failed. Check your internet connection and try again.
    pause
    exit /b 1
  )
  powershell -NoProfile -ExecutionPolicy Bypass -Command "Expand-Archive -LiteralPath '%ROOT%.tools\platform-tools.zip' -DestinationPath '%ROOT%.tools' -Force"
  if errorlevel 1 (
    echo Could not extract Platform-Tools.
    pause
    exit /b 1
  )
)

if not exist "%ADB%" (
  echo adb.exe was not found after extraction.
  pause
  exit /b 1
)

if not exist "%APK%" if exist "%ROOT%app-debug.apk" set "APK=%ROOT%app-debug.apk"
if not exist "%APK%" if exist "%ROOT%app\build\outputs\apk\debug\app-debug.apk" set "APK=%ROOT%app\build\outputs\apk\debug\app-debug.apk"

if not exist "%APK%" (
  echo APK not found.
  echo Put app-debug.apk in your Downloads folder, then run this file again.
  pause
  exit /b 1
)

echo Checking connected Android phone...
echo Make sure USB debugging is ON and the phone is connected by USB.
"%ADB%" start-server
"%ADB%" devices
echo.
echo If your phone shows "unauthorized", unlock it and tap Allow on the USB debugging prompt.
echo.
pause

"%ADB%" install -r "%APK%"
if errorlevel 1 (
  echo.
  echo Installation failed. Check the phone connection and USB debugging permission.
  pause
  exit /b 1
)

echo.
echo APK installation command completed.
pause
