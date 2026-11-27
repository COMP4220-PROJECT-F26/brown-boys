@echo off
setlocal
cd /d "%~dp0"
where javac >nul 2>nul
if errorlevel 1 (
  echo Java JDK 17 or newer is required. Make sure javac is in your PATH.
  pause
  exit /b 1
)
if not exist "out" mkdir "out"
echo Compiling Study Plan Rescue...
javac -encoding UTF-8 -sourcepath "src\main\java" -d "out" "src\main\java\ca\uwindsor\studyplanner\rescue\ui\RescueApp.java"
if errorlevel 1 (
  echo.
  echo Compilation failed. Check the error messages above.
  pause
  exit /b 1
)
echo Starting Study Plan Rescue...
java -cp "out" ca.uwindsor.studyplanner.rescue.ui.RescueApp
if errorlevel 1 (
  echo.
  echo Study Plan Rescue closed with an error.
  pause
  exit /b 1
)
endlocal
