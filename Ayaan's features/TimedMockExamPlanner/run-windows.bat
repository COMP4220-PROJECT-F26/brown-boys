@echo off
setlocal EnableExtensions
pushd "%~dp0"

where javac >nul 2>&1
if errorlevel 1 (
    echo Java compiler not found. Install JDK 17 or newer.
    pause
    popd
    exit /b 1
)
if not exist "out" mkdir "out"
echo Compiling Timed Mock Exam Planner...
javac --release 17 -encoding UTF-8 -sourcepath "src\main\java" -d "out" "src\main\java\ca\uwindsor\studyplanner\mockexam\ui\MockExamApp.java"
if errorlevel 1 (
    echo Compilation failed. The error is shown above.
    pause
    popd
    exit /b 1
)
echo Opening the application...
java -cp "out" ca.uwindsor.studyplanner.mockexam.ui.MockExamApp
if errorlevel 1 (
    echo The application could not start.
    pause
)
popd
