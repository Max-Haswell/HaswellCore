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
set "BACKUP_PID="
for /f %%i in ('powershell -NoProfile -Command "$PID"') do set "BACKUP_PID=%%i"
if not defined STAMP (
    echo Не удалось получить метку времени 1>&2
    exit /b 1
)
if not defined BACKUP_PID (
    echo Не удалось получить идентификатор процесса для имени архива 1>&2
    exit /b 1
)
set "BACKUP_PID_PAD=0000000000!BACKUP_PID!"
set "BACKUP_PID_PAD=!BACKUP_PID_PAD:~-10!"
rem The PID makes same-second runs distinct; the padded suffix keeps name sorting stable.
set "STAMP=!STAMP!_!BACKUP_PID_PAD!"

set "BACKUPS=%SERVER_DIR%\backups"
if not exist "%BACKUPS%" mkdir "%BACKUPS%"
if errorlevel 1 (
    echo Не удалось создать каталог резервных копий: %BACKUPS% 1>&2
    exit /b 1
)
set "SUFFIX=0"
call :select_archive
if errorlevel 1 exit /b 1

:make_temp_name
set "TEMP_TOKEN=!BACKUP_PID_PAD!-!RANDOM!-!RANDOM!"
set "TEMP_ARCHIVE=%BACKUPS%\.backup-%STAMP%-!TEMP_TOKEN!.tmp"
set "TEMP_ARCHIVE_REL=backups/.backup-%STAMP%-!TEMP_TOKEN!.tmp"
if exist "!TEMP_ARCHIVE!" goto make_temp_name

pushd "%SERVER_DIR%"
if errorlevel 1 (
    echo Не удалось открыть каталог сервера: %SERVER_DIR% 1>&2
    exit /b 1
)
tar -czf "%TEMP_ARCHIVE_REL%" world
if errorlevel 1 (
    del /q "%TEMP_ARCHIVE%" >nul 2>&1
    echo tar не смог заархивировать мир 1>&2
    popd
    exit /b 1
)
popd

rem Publish only a complete archive. File.Move is an atomic same-volume rename and
rem refuses to overwrite an existing backup; on a collision, select a fresh suffix.
:publish_archive
powershell -NoProfile -Command "try { [IO.File]::Move($env:TEMP_ARCHIVE, $env:ARCHIVE); exit 0 } catch { [Console]::Error.WriteLine($_.Exception.Message); exit 1 }"
if errorlevel 1 (
    if exist "!ARCHIVE!" (
        set /a SUFFIX+=1
        call :select_archive
        if errorlevel 1 (
            del /q "%TEMP_ARCHIVE%" >nul 2>&1
            exit /b 1
        )
        goto publish_archive
    )
    del /q "%TEMP_ARCHIVE%" >nul 2>&1
    echo Не удалось безопасно сохранить архив: %ARCHIVE% 1>&2
    exit /b 1
)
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
goto :eof

:select_archive
if "!SUFFIX!"=="0" (
    set "ARCHIVE_REL=backups/backup-%STAMP%.tar.gz"
    set "ARCHIVE=%BACKUPS%\backup-%STAMP%.tar.gz"
) else (
    set "SUFFIX_PADDED=0000000000!SUFFIX!"
    set "SUFFIX_PADDED=!SUFFIX_PADDED:~-10!"
    set "ARCHIVE_REL=backups/backup-%STAMP%_!SUFFIX_PADDED!.tar.gz"
    set "ARCHIVE=%BACKUPS%\backup-%STAMP%_!SUFFIX_PADDED!.tar.gz"
)
if exist "!ARCHIVE!" (
    set /a SUFFIX+=1
    goto select_archive
)
exit /b 0
