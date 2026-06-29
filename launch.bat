@echo off
setlocal
cd /d "%~dp0"
echo Starting MeshPay Spring Boot...
echo Working dir: %CD%
call mvnw.cmd spring-boot:run
pause
