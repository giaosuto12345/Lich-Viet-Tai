@echo off
chcp 65001 >nul
setlocal EnableDelayedExpansion
title Tao Khoa Ky Co Dinh 1 Lan Cho Lich Viet APK
echo ====================================================================
echo   TAO KHOA KY CO DINH 1 LAN (DE CAI DE APK KHONG MAT DU LIEU)
echo ====================================================================
echo.

where keytool >nul 2>nul
if %errorlevel% neq 0 (
    echo [LOI] Khong tim thay 'keytool' ^(can cai JDK 17 tro len^).
    echo Ban co the tai JDK 17 Temurin tai: https://adoptium.net/
    pause
    exit /b 1
)

set "OUT_DIR=%USERPROFILE%\LichViet-Keystore-Backup"
if not exist "%OUT_DIR%" mkdir "%OUT_DIR%"
set "JKS_PATH=%OUT_DIR%\lichviet-release.jks"
set "ALIAS=lichviet"

if exist "%JKS_PATH%" (
    echo [THONG BAO] Da co san tep khoa ky tai:
    echo   %JKS_PATH%
    echo Dang ma hoa lai sang Base64 de ban dan vao GitHub Secrets...
) else (
    echo Tep khoa ky se duoc luu an toan BEN NGOAI thu muc code tai:
    echo   %JKS_PATH%
    echo.
    set /p "KS_PASS=Nhap mat khau khoa ky (toi thieu 6 ky tu, VD: LichViet2026): "
    if "!KS_PASS!"=="" (
        echo [LOI] Mat khau khong duoc de trong!
        pause
        exit /b 1
    )
    keytool -genkeypair -v -keystore "%JKS_PATH%" -keyalg RSA -keysize 2048 -validity 10000 -alias "%ALIAS%" -storepass "!KS_PASS!" -keypass "!KS_PASS!" -dname "CN=Lich Viet, OU=Offline, O=LichViet, L=HaNoi, S=HaNoi, C=VN"
    if %errorlevel% neq 0 (
        echo [LOI] Tao khoa ky that bai!
        pause
        exit /b 1
    )
)

echo.
echo Dang copy chuoi KEYSTORE_BASE64 vao Clipboard...
powershell -NoProfile -Command "[Convert]::ToBase64String([IO.File]::ReadAllBytes('%JKS_PATH%')) | Set-Clipboard"
if %errorlevel% neq 0 (
    echo [CANH BAO] Khong copy tu dong duoc vao Clipboard. Ban co the tu ma hoa tep: %JKS_PATH%
) else (
    echo [OK] Da copy chuoi KEYSTORE_BASE64 vao Clipboard!
)

echo.
echo ====================================================================
echo   Vao GitHub -^> Settings -^> Secrets and variables -^> Actions
echo   Tao dung 4 Secrets sau:
echo     1) KEYSTORE_BASE64   : Bam Ctrl+V ^(da copy san vao Clipboard^)
echo     2) KEYSTORE_PASSWORD : Mat khau ban vua dat
echo     3) KEY_ALIAS         : %ALIAS%
echo     4) KEY_PASSWORD      : Mat khau ban vua dat
echo.
echo   * LUU Y: Hay sao luu tep "%JKS_PATH%" len Drive/USB de dung lau dai!
echo ====================================================================
echo.
set "DEFAULT_REPO=https://github.com/giaosuto12345/Lich-Viet-Tai"
set /p "REPO_WEB=Dan link kho GitHub de mo nhanh trang Secrets (Enter de dung %DEFAULT_REPO%): "
if "%REPO_WEB%"=="" set "REPO_WEB=%DEFAULT_REPO%"
if "!REPO_WEB:~-4!"==".git" set "REPO_WEB=!REPO_WEB:~0,-4!"
if "!REPO_WEB:~-1!"=="/" set "REPO_WEB=!REPO_WEB:~0,-1!"
start "" "!REPO_WEB!/settings/secrets/actions"
pause
