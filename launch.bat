@echo off
setlocal
cd /d C:\Users\LEELAA~1\OneDrive\Projects\MeshPay\MESHPA~1
set "JAVA_HOME=C:\Users\LEELAA~1\AppData\Local\Programs\Eclipse Adoptium\jdk-17.0.10.7-hotspot"
set "MAVEN_HOME=C:\Users\LEELAA~1\.m2\wrapper\dists\apache-maven-3.9.9-bin\33b4b2b4\apache-maven-3.9.9"
set "PATH=%JAVA_HOME%\bin;%MAVEN_HOME%\bin;%PATH%"
echo Starting MeshPay Spring Boot...
echo Working dir: %CD%
mvn spring-boot:run
pause
