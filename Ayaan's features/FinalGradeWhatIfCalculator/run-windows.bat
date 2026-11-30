@echo off
setlocal EnableExtensions DisableDelayedExpansion
cd /d "%~dp0"
where javac >nul 2>&1
if errorlevel 1 (
  echo Java JDK 17 or newer is required. Install a JDK and try again.
  pause
  exit /b 1
)
if not exist "out" mkdir "out"
rem Compile the main class and its dependencies directly.
rem Avoid javac @argument files containing Windows backslashes.
javac -encoding UTF-8 -sourcepath "src\main\java" -d "out" "src\main\java\ca\uwindsor\studyplanner\grade\ui\GradeCalculatorApp.java"
if errorlevel 1 (
  echo Compilation failed. Check the messages above.
  pause
  exit /b 1
)
java -cp "out" ca.uwindsor.studyplanner.grade.ui.GradeCalculatorApp
if errorlevel 1 (
  echo Application closed with an error.
  pause
)
endlocal
