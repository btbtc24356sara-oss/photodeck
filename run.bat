@echo off
REM Quick run without packaging (for development)
if not exist build\classes mkdir build\classes
javac -encoding UTF-8 -d build\classes src\com\photodeck\*.java || exit /b 1
java -cp build\classes com.photodeck.Main %*
