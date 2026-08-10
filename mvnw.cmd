@echo off
setlocal
set "BASE_DIR=%~dp0"
set "MAVEN_VERSION=3.9.9"
set "MAVEN_HOME=%BASE_DIR%.mvn\wrapper\dists\apache-maven-%MAVEN_VERSION%"
set "MAVEN_CMD=%MAVEN_HOME%\bin\mvn.cmd"
if exist "%MAVEN_CMD%" goto run
powershell -NoProfile -ExecutionPolicy Bypass -Command "$ErrorActionPreference='Stop'; $base='%BASE_DIR%'; $version='%MAVEN_VERSION%'; $dist=Join-Path $base '.mvn\wrapper\dists'; $zip=Join-Path $dist 'apache-maven.zip'; New-Item -ItemType Directory -Force -Path $dist | Out-Null; Invoke-WebRequest -Uri 'https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/3.9.9/apache-maven-3.9.9-bin.zip' -OutFile $zip; Expand-Archive -Force $zip $dist; $src=Join-Path $dist 'apache-maven-3.9.9'; $dst=Join-Path $dist 'apache-maven-3.9.9'; if (!(Test-Path $dst)) { throw 'Maven distribution was not expanded as expected' }"
:run
call "%MAVEN_CMD%" %*

