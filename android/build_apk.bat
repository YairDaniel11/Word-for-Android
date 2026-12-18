@echo off
setlocal
set "JAVA_HOME=C:\Program Files\AdoptOpenJDK\jdk-17.0.0.20-hotspot"
set "PATH=%JAVA_HOME%\bin;%PATH%"
pushd "%~dp0"
echo RUNNING IN %CD%
java -version
echo ---
gradlew.bat -v
echo ---
gradlew.bat assembleDebug
echo BUILD_EXIT=%ERRORLEVEL%
endlocal
