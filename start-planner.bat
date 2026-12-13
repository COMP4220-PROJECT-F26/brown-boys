@echo off
setlocal
cd /d "%~dp0"

set "JAVA_BIN=java"
set "JAVAC_BIN=javac"
if defined JAVA_HOME (
  set "JAVA_BIN=%JAVA_HOME%\bin\java.exe"
  set "JAVAC_BIN=%JAVA_HOME%\bin\javac.exe"
)
"%JAVA_BIN%" -version >nul 2>&1
if errorlevel 1 goto java_required

if "%~1"=="--check-only" (
  call mvnw.cmd package
  exit /b
)
if exist "study-planner.jar" (
  set "APP_JAR=study-planner.jar"
  goto start_app
)
"%JAVAC_BIN%" -version >nul 2>&1
if errorlevel 1 (
  echo Building from GitHub needs the Java 21 JDK. Install the JDK or use the prebuilt app.
  goto failed
)
echo Building Study Planner. The first build downloads dependencies.
call mvnw.cmd -DskipTests package
if errorlevel 1 goto failed
set "APP_JAR=target\study-planner.jar"

:start_app
"%JAVA_BIN%" -jar "%APP_JAR%" --open-browser
if errorlevel 1 goto failed
exit /b 0

:java_required
echo Install Java 21 or newer, then open this launcher again.
:failed
echo Check the message above. Study Planner requires Java 21 or newer.
if not "%~1"=="--check-only" pause
exit /b 1
