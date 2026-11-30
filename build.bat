@echo off
REM ============================================================
REM  PhotoDeck build script (Windows)
REM  Usage:  build.bat            -> creates dist\PhotoDeck-1.0.0.exe  (installer)
REM          build.bat portable   -> creates dist\PhotoDeck\PhotoDeck.exe (no installer, no WiX needed)
REM  Needs: JDK 17+ (javac, jar, jpackage on PATH). For the installer also WiX Toolset 3.x.
REM ============================================================
setlocal
set APP=PhotoDeck
set VER=1.0.0

where javac >nul 2>nul || (echo [ERROR] javac not found. Install a JDK 17+ and add it to PATH. & exit /b 1)
where jpackage >nul 2>nul || (echo [ERROR] jpackage not found. Use JDK 17 or newer. & exit /b 1)

if exist build rmdir /s /q build
if exist dist rmdir /s /q dist
mkdir build\classes build\input dist

echo [1/4] Compiling...
javac -encoding UTF-8 -d build\classes src\com\photodeck\*.java || goto :err

echo [2/4] Generating logo and icon...
java -cp build\classes com.photodeck.Logo resources || goto :err

echo [3/4] Creating JAR...
jar --create --file build\input\photodeck.jar --main-class com.photodeck.Main -C build\classes . || goto :err

echo [4/4] Packaging with jpackage...
if /i "%1"=="portable" (
  jpackage --type app-image --name %APP% --app-version %VER% --input build\input --main-jar photodeck.jar ^
    --icon resources\icon.ico --vendor "PhotoDeck" --dest dist || goto :err
) else (
  jpackage --type exe --name %APP% --app-version %VER% --input build\input --main-jar photodeck.jar ^
    --icon resources\icon.ico --vendor "PhotoDeck" --description "PhotoDeck - Desktop Image Viewer and Slideshow" ^
    --win-menu --win-shortcut --win-dir-chooser --win-menu-group "PhotoDeck" --dest dist || goto :err
)
echo.
echo SUCCESS. Output is in the dist folder.
exit /b 0

:err
echo.
echo [ERROR] Build failed. See the messages above.
exit /b 1
