@echo off
rem Starts the game. Builds it first if it has not been built yet.
rem Options are passed on, for example:  run.cmd --jade-gui
setlocal
cd /d "%~dp0"
if not exist "target\diplomacy-game-1.0.0.jar" (
    echo Building the game for the first time. This downloads Maven and the libraries once.
    call mvnw.cmd -q -B -DskipTests package
    if errorlevel 1 (
        echo The build failed.
        exit /b 1
    )
)
java -jar "target\diplomacy-game-1.0.0.jar" %*
