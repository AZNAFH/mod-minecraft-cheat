@echo off
setlocal
set "APP_HOME=%~dp0"
if exist "%APP_HOME%gradle\wrapper\gradle-wrapper.jar" (
    java -classpath "%APP_HOME%gradle\wrapper\gradle-wrapper.jar" org.gradle.wrapper.GradleWrapperMain %*
) else (
    where gradle >nul 2>nul
    if %errorlevel%==0 (
        gradle %*
    ) else (
        echo ERROR: gradle-wrapper.jar tidak ditemukan dan Gradle sistem tidak terinstal.
        echo Instal Gradle atau jalankan di GitHub Actions (.github/workflows/build.yml).
        exit /b 1
    )
)
