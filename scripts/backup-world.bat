@echo off
setlocal EnableDelayedExpansion
rem Бэкап мира HaswellCore/Minecraft 1.7.10 с ротацией (Windows 10+, tar из поставки).
rem
rem   scripts\backup-world.bat [каталог-сервера] [сколько-хранить]
rem
rem По умолчанию каталог сервера - текущий, хранить 7 последних архивов.
rem ВАЖНО: сервер должен быть остановлен (или save-off/save-all/save-on в консоли).

set "SERVER_DIR=%~1"
if "%SERVER_DIR%"=="" set "SERVER_DIR=."
set "KEEP=%~2"
if "%KEEP%"=="" set "KEEP=7"
powershell -NoProfile -Command "$keep = 0; if ([int]::TryParse($env:KEEP, [ref]$keep) -and $keep -gt 0) { exit 0 } else { exit 1 }"
if errorlevel 1 (
    echo Количество сохраняемых архивов должно быть целым числом от 1 до 2147483647 1>&2
    exit /b 2
)
for %%I in ("%SERVER_DIR%") do set "SERVER_DIR=%%~fI"

if not exist "%SERVER_DIR%\world" (
    echo Мир не найден: %SERVER_DIR%\world 1>&2
    exit /b 1
)

set "STAMP="
for /f %%i in ('powershell -NoProfile -Command "Get-Date -Format yyyyMMdd-HHmmss"') do set "STAMP=%%i"
if not defined STAMP (
    echo Не удалось получить метку времени 1>&2
    exit /b 1
)

if not exist "%SERVER_DIR%\backups" mkdir "%SERVER_DIR%\backups"
set "ARCHIVE=%SERVER_DIR%\backups\backup-%STAMP%.tar.gz"
set "ARCHIVE_REL=backups/backup-%STAMP%.tar.gz"

pushd "%SERVER_DIR%"
if errorlevel 1 (
    echo Не удалось открыть каталог сервера: %SERVER_DIR% 1>&2
    exit /b 1
)
tar -czf "%ARCHIVE_REL%" world
if errorlevel 1 (
    echo tar не смог заархивировать мир 1>&2
    popd
    exit /b 1
)
popd
echo Готово: %ARCHIVE%

rem Ротация: оставляем последние KEEP архивов.
set /a COUNT=0
for /f "delims=" %%f in ('dir /b /o-n "%SERVER_DIR%\backups\backup-*.tar.gz" 2^>nul') do (
    set /a COUNT+=1
    if !COUNT! GTR %KEEP% (
        del "%SERVER_DIR%\backups\%%f"
        echo Удалён старый: %%f
    )
)
endlocal
