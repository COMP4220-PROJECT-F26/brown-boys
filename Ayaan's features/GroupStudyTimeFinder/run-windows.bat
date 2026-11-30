@echo off
setlocal EnableExtensions EnableDelayedExpansion
pushd "%~dp0"
if errorlevel 1 ( echo Could not open the project folder. & pause & exit /b 1 )
where javac >nul 2>nul
if errorlevel 1 ( echo Java JDK 17 or newer is required. Try: javac -version & pause & exit /b 1 )
if not exist ".build\classes" mkdir ".build\classes"
set "SOURCES="
for /R "src\main\java" %%F in (*.java) do set "SOURCES=!SOURCES! "%%~fF""
if not defined SOURCES ( echo No Java files found. & pause & exit /b 1 )
echo Compiling Group Study Time Finder...
javac -encoding UTF-8 -d ".build\classes" %SOURCES%
if errorlevel 1 ( echo Compilation failed. Please copy the error above. & pause & exit /b 1 )
echo Starting Group Study Time Finder...
java -cp ".build\classes" ca.uwindsor.studyplanner.group.ui.GroupStudyApp
if errorlevel 1 ( echo The app exited with an error. & pause )
popd
endlocal
