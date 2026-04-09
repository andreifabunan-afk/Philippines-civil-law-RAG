@echo off
title Civil Law RAG
echo === Starting Civil Law RAG ===
echo.

echo Freeing port 8081...
for /f "tokens=5" %%a in ('netstat -aon ^| findstr ":8081 "') do (
    taskkill /PID %%a /F >nul 2>&1
)
timeout /t 2 /nobreak >nul

echo Starting database...
docker start civil-law-db
if errorlevel 1 (
    echo ERROR: Could not start database. Make sure Docker Desktop is running.
    pause
    exit /b 1
)

echo Waiting for database...
timeout /t 4 /nobreak >nul

echo Starting app...
echo Open http://localhost:8081 when you see "Started RagApplication"
echo.

start /b cmd /c "timeout /t 20 /nobreak >nul && start http://localhost:8081"

cd /d "D:\Phrax\Coding shit\2nd proj\rag-civil-law"
set "JAVA_HOME=C:\Program Files\Java\jdk-26"
set "PATH=%JAVA_HOME%\bin;C:\maven\apache-maven-3.9.14\bin;%PATH%"
mvn spring-boot:run

pause
