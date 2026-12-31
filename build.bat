@echo off
setlocal EnableDelayedExpansion
title Build Autonoma AI Fabric Mod 26.3
echo ======================================================
echo   AUTONOMA AI - WINDOWS 1-CLICK BUILDER (MC 26.3)
echo ======================================================
echo.

where java >nul 2>nul
if %errorlevel% neq 0 (
    echo [GAGAL] Java JDK belum terinstal atau belum ada di PATH!
    echo Silakan instal JDK Temurin sesuai java_version di gradle.properties.
    pause
    exit /b 1
)

java -version
echo.

if exist "gradle\wrapper\gradle-wrapper.jar" (
    call gradlew.bat build --no-daemon
) else (
    where gradle >nul 2>nul
    if %errorlevel%==0 (
        echo [INFO] Menginisialisasi build dengan Gradle sistem...
        call gradle build --no-daemon
    ) else (
        echo [GAGAL] gradle-wrapper.jar dan Gradle sistem tidak tersedia.
        echo Opsi tercepat: Upload folder ini ke GitHub lalu jalankan tab Actions!
        pause
        exit /b 1
    )
)

if %errorlevel% neq 0 (
    echo.
    echo [GAGAL] Build error! Periksa versi UNVERIFIED_OFFLINE di gradle.properties.
    pause
    exit /b 1
)

if not exist dist mkdir dist
del /q dist\*.jar >nul 2>nul
for %%f in (build\libs\*.jar) do (
    echo %%~nf | findstr /i /e "-sources -dev" >nul
    if errorlevel 1 (
        copy /y "%%f" "dist\" >nul
        echo [OK] File JAR siap pakai: dist\%%~nxf
    )
)
echo.
echo Selesai! Salin file .jar dari folder dist\ ke folder .minecraft\mods\
pause
