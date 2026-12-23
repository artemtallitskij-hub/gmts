@echo off
cd /d %~dp0
where gradle >nul 2>nul || (echo Нет gradle. Собери через GitHub, см. README.txt & exit /b 1)
if "%ANDROID_HOME%"=="" (echo Задай ANDROID_HOME & exit /b 1)
call gradle assembleDebug || exit /b 1
copy /y app\build\outputs\apk\debug\app-debug.apk gamemaker-ts.apk
echo ГОТОВО: gamemaker-ts.apk
