@echo off
chcp 65001 >nul
setlocal EnableDelayedExpansion
title Day Ma Nguon Lich Viet APK Len GitHub
echo ====================================================================
echo   DAY DU AN ANDROID LICH VIET LEN GITHUB (BUILD APK TU DONG)
echo ====================================================================
echo.

if not exist "app\build.gradle.kts" (
    echo [LOI] Khong tim thay tep du an! Hay giai nen vao 1 thu muc rieng roi chay lai.
    pause
    exit /b 1
)

for %%I in (.) do set "CUR_DIR_NAME=%%~nxI"
if /I "%CUR_DIR_NAME%"=="Downloads" (
    echo [CANH BAO AN TOAN] Ban dang giai nen truc tiep ra thu muc Downloads!
    echo Hay tao 1 thu muc rieng ^(VD: D:\LichVietAPK^) roi giai nen vao do.
    pause
    exit /b 1
)
if /I "%CUR_DIR_NAME%"=="Desktop" (
    echo [CANH BAO AN TOAN] Khong nen giai nen truc tiep ra Desktop!
    echo Hay tao 1 thu muc rieng ^(VD: D:\LichVietAPK^) roi giai nen vao do.
    pause
    exit /b 1
)

where git >nul 2>nul
if %errorlevel% neq 0 (
    echo [LOI] May tinh chua cai Git! Tai tai: https://git-scm.com/download/win
    pause
    exit /b 1
)

echo [LUU Y] Hay dung 1 kho GitHub RIENG cho app Lich Viet ^(khong dan nham kho app khac^).
set "DEFAULT_REPO=https://github.com/giaosuto12345/Lich-Viet-Tai.git"
set /p "REPO_URL=Dan link kho GitHub (Enter de dung mac dinh %DEFAULT_REPO%): "
if "%REPO_URL%"=="" set "REPO_URL=%DEFAULT_REPO%"

echo !REPO_URL! | findstr /B /I "https://github.com/ git@github.com:" >nul
if %errorlevel% neq 0 (
    echo [LOI] Link khong hop le! Phai bat dau bang https://github.com/... ^(Khong dan duong dan file .zip^)
    pause
    exit /b 1
)

echo.
echo [1/4] Khoi tao Git va gom tep du an ^(tu dong bo qua *.jks^)...
if not exist ".git" (
    git init
)

git config user.name >nul 2>nul
if %errorlevel% neq 0 git config user.name "LichViet Builder"
git config user.email >nul 2>nul
if %errorlevel% neq 0 git config user.email "builder@lichviet.local"

git add -A
git commit -m "Deploy Lich Viet Offline APK (Widget + AlarmManager + 12 Con Giap)" --allow-empty
git branch -M main

echo.
echo [2/4] Ket noi kho GitHub: !REPO_URL!
git remote remove origin >nul 2>nul
git remote add origin "!REPO_URL!"

echo.
echo [3/4] Dang day ma nguon len nhanh main...
git push -u origin main --force
if %errorlevel% neq 0 (
    echo [LOI] Khong day duoc len GitHub.
    echo Kiem tra lai: kho GitHub da duoc tao chua, da dang nhap Git chua, hoac mang internet.
    pause
    exit /b 1
)

echo.
echo [4/4] HOAN TAT! Dang mo trang GitHub Actions de theo doi va tai file APK...
set "CLEAN_URL=!REPO_URL!"
if "!CLEAN_URL:~-4!"==".git" set "CLEAN_URL=!CLEAN_URL:~0,-4!"
if "!CLEAN_URL:~-1!"=="/" set "CLEAN_URL=!CLEAN_URL:~0,-1!"
start "" "!CLEAN_URL!/actions"
echo.
echo * Neu day la lan dau build ban Release, nho chay TAO_KHOA_KY_1_LAN.bat
echo   de nap 4 GitHub Secrets ^(KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD^).
pause
