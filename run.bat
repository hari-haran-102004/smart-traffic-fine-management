@echo off
setlocal EnableExtensions

cd /d "%~dp0"
title Vehicle Traffic Fine Management System

set "DRIVER_VERSION=8.4.0"
set "DRIVER_JAR=backend\lib\mysql-connector-j-%DRIVER_VERSION%.jar"
set "DRIVER_URL=https://repo1.maven.org/maven2/com/mysql/mysql-connector-j/%DRIVER_VERSION%/mysql-connector-j-%DRIVER_VERSION%.jar"
set "DRIVER_SHA256=D77962877D010777CFF997015DA90EE689F0F4BB76848340E1488F2B83332AF5"
set "OUT_DIR=backend\out"
set "OPEN_BROWSER=1"
set "SETUP_ONLY=0"

for %%A in (%*) do (
    if /I "%%~A"=="--no-browser" set "OPEN_BROWSER=0"
    if /I "%%~A"=="--setup-only" set "SETUP_ONLY=1"
)

echo ==========================================================
echo   Vehicle Traffic Fine Management System - Launcher
echo ==========================================================
echo.

:CHECK_JAVA
echo [1/6] Checking Java 17+...
where java >nul 2>&1
if errorlevel 1 (
    echo [ERROR] 'java' was not found on PATH. Install JDK 17 or newer and try again.
    goto RETRY_OR_EXIT
)
where javac >nul 2>&1
if errorlevel 1 (
    echo [ERROR] 'javac' was not found on PATH. Install a full JDK 17+ ^(not just JRE^).
    goto RETRY_OR_EXIT
)
powershell -NoProfile -Command "$out = (& java -version 2>&1 | Out-String); if ($out -match 'version \"(\d+)') { $v = [int]$matches[1]; if ($v -lt 17) { Write-Host '[ERROR] Java 17+ required. Found version' $v; exit 1 } Write-Host ('        Found Java ' + $v + ' (compiling with --release 17)') } else { Write-Host '[ERROR] Could not parse Java version.'; exit 1 }"
if errorlevel 1 goto RETRY_OR_EXIT

:CHECK_MYSQL
echo [2/6] Checking MySQL 8 service / port 3306...
powershell -NoProfile -Command "$svc = Get-Service -Name '*mysql*' -ErrorAction SilentlyContinue | Select-Object -First 1; if ($svc -and $svc.Status -eq 'Running') { Write-Host ('        MySQL service running: ' + $svc.Name); exit 0 }; $tcp = New-Object System.Net.Sockets.TcpClient; try { $ar = $tcp.BeginConnect('127.0.0.1', 3306, $null, $null); if ($ar.AsyncWaitHandle.WaitOne(1500)) { $tcp.EndConnect($ar); $tcp.Close(); Write-Host '        MySQL reachable on 127.0.0.1:3306'; exit 0 } } catch {}; if ($svc) { Write-Host ('[ERROR] MySQL service ' + $svc.Name + ' is ' + $svc.Status + '. Start it from Services (services.msc).') } else { Write-Host '[ERROR] MySQL service not found and port 3306 is unreachable. Start MySQL 8 and retry.' }; exit 1"
if errorlevel 1 (
    choice /C RQ /N /M "Press [R] to retry or [Q] to quit: "
    if errorlevel 2 exit /b 1
    goto CHECK_MYSQL
)

:CHECK_DRIVER
echo [3/6] Checking MySQL Connector/J %DRIVER_VERSION%...
if not exist "backend\lib" mkdir "backend\lib"
if exist "%DRIVER_JAR%" (
    powershell -NoProfile -Command "$h = (Get-FileHash -Algorithm SHA256 '%DRIVER_JAR%').Hash.ToUpper(); if ($h -eq '%DRIVER_SHA256%') { Write-Host '        JDBC driver verified (SHA-256 OK).'; exit 0 } else { Write-Host ('[WARN] Checksum mismatch for existing JAR: ' + $h); exit 1 }"
    if errorlevel 1 (
        echo         Removing corrupted driver and re-downloading...
        del /f /q "%DRIVER_JAR%" >nul 2>&1
        goto DOWNLOAD_DRIVER
    )
    goto COMPILE
)

:DOWNLOAD_DRIVER
echo         Downloading mysql-connector-j-%DRIVER_VERSION%.jar from Maven Central...
powershell -NoProfile -Command "[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12; try { Invoke-WebRequest -Uri '%DRIVER_URL%' -OutFile '%DRIVER_JAR%' -UseBasicParsing -ErrorAction Stop } catch { Write-Host ('[ERROR] Download failed: ' + $_.Exception.Message); exit 1 }; $h = (Get-FileHash -Algorithm SHA256 '%DRIVER_JAR%').Hash.ToUpper(); if ($h -ne '%DRIVER_SHA256%') { Write-Host ('[ERROR] SHA-256 verification FAILED. Expected %DRIVER_SHA256% but got ' + $h); Remove-Item -Force '%DRIVER_JAR%' -ErrorAction SilentlyContinue; exit 1 }; Write-Host '        Download complete and SHA-256 verified.'"
if errorlevel 1 (
    choice /C RQ /N /M "Press [R] to retry download or [Q] to quit: "
    if errorlevel 2 exit /b 1
    goto DOWNLOAD_DRIVER
)

:COMPILE
echo [4/6] Compiling Java backend (--release 17)...
if exist "%OUT_DIR%" rmdir /s /q "%OUT_DIR%"
mkdir "%OUT_DIR%"
set "SOURCES_FILE=%TEMP%\tf_sources_%RANDOM%.txt"
dir /s /b "backend\src\*.java" > "%SOURCES_FILE%"
javac --release 17 -encoding UTF-8 -cp "%DRIVER_JAR%" -d "%OUT_DIR%" @"%SOURCES_FILE%"
set "COMPILE_ERR=%ERRORLEVEL%"
del /f /q "%SOURCES_FILE%" >nul 2>&1
if not "%COMPILE_ERR%"=="0" (
    echo [ERROR] Compilation failed. Review the compiler messages above.
    pause
    exit /b 1
)
echo         Compilation succeeded.

echo [5/7] Checking Tesseract OCR (optional, enables auto plate reading)...
powershell -NoProfile -Command "$cfgPath = 'config\db.properties'; $exe = $null; if (Test-Path $cfgPath) { $line = (Get-Content $cfgPath | Where-Object { $_ -match '^ocr\.tesseract\.path=' } | Select-Object -First 1); if ($line) { $v = ($line -split '=', 2)[1].Trim().Replace('\\','\'); if ($v -and (Test-Path $v)) { $exe = $v } } }; if (-not $exe) { foreach ($c in @('C:\Users\Admin\Downloads\tesseract.exe','C:\Program Files\Tesseract-OCR\tesseract.exe','C:\Program Files (x86)\Tesseract-OCR\tesseract.exe')) { if (Test-Path $c) { $exe = $c; break } } }; if (-not $exe) { $cmd = Get-Command tesseract -ErrorAction SilentlyContinue; if ($cmd) { $exe = $cmd.Source } }; if ($exe) { Write-Host ('        Tesseract OCR found: ' + $exe) } else { Write-Host '        [INFO] Tesseract OCR not found. Captures will still work with manual plate entry.'; Write-Host '               To enable OCR, install Tesseract (winget install UB-Mannheim.TesseractOCR) or set'; Write-Host '               ocr.tesseract.path and ocr.tessdata.path in config\db.properties.' }"

:CHECK_DB
echo [6/7] Checking database configuration...
java -cp "%OUT_DIR%;%DRIVER_JAR%" server.Main --check-db
if not errorlevel 1 goto READY_TO_START

echo.
echo   First-time database setup (or previous credentials failed).
echo   Credentials will be tested and saved to config\db.properties (gitignored).
echo.

:PROMPT_DB
set "TF_DB_HOST="
set "TF_DB_PORT="
set "TF_DB_USER="
set "TF_DB_PASS="

set /p "TF_DB_HOST=  MySQL Host [localhost]: "
if "%TF_DB_HOST%"=="" set "TF_DB_HOST=localhost"

set /p "TF_DB_PORT=  MySQL Port [3306]: "
if "%TF_DB_PORT%"=="" set "TF_DB_PORT=3306"

set /p "TF_DB_USER=  MySQL Username [root]: "
if "%TF_DB_USER%"=="" set "TF_DB_USER=root"

for /f "usebackq delims=" %%P in (`powershell -NoProfile -Command "$s = Read-Host -Prompt '  MySQL Password (hidden)' -AsSecureString; $b = [System.Runtime.InteropServices.Marshal]::SecureStringToBSTR($s); try { [System.Runtime.InteropServices.Marshal]::PtrToStringAuto($b) } finally { [System.Runtime.InteropServices.Marshal]::ZeroFreeBSTR($b) }"`) do set "TF_DB_PASS=%%P"

java -cp "%OUT_DIR%;%DRIVER_JAR%" server.Main --setup-db
if errorlevel 1 (
    echo.
    choice /C RQ /N /M "Connection failed. Press [R] to retry or [Q] to quit: "
    if errorlevel 2 exit /b 1
    echo.
    goto PROMPT_DB
)

:READY_TO_START
if "%SETUP_ONLY%"=="1" (
    echo [7/7] Setup-only mode complete. Skipping server launch.
    exit /b 0
)

echo [7/7] Starting server on http://localhost:8080 ...
start "TrafficFine Server" cmd /k "cd /d ""%CD%"" && title TrafficFine Server && java -cp ""%OUT_DIR%;%DRIVER_JAR%"" server.Main"

echo         Waiting for server health endpoint...
powershell -NoProfile -Command "$url = 'http://localhost:8080/api/health'; for ($i = 0; $i -lt 30; $i++) { try { $r = Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 2 -ErrorAction Stop; if ($r.StatusCode -eq 200) { Write-Host '        Server is UP and database is initialized!'; exit 0 } } catch {}; Start-Sleep -Seconds 1 }; Write-Host '[ERROR] Server did not respond within 30 seconds. Check the TrafficFine Server window for errors.'; exit 1"
if errorlevel 1 (
    pause
    exit /b 1
)

if "%OPEN_BROWSER%"=="1" (
    echo         Opening http://localhost:8080 in your default browser...
    start "" "http://localhost:8080"
)

echo.
echo   Application ready at http://localhost:8080
echo   Close the "TrafficFine Server" window to stop the server.
echo.
exit /b 0

:RETRY_OR_EXIT
choice /C RQ /N /M "Press [R] to retry or [Q] to quit: "
if errorlevel 2 exit /b 1
goto CHECK_JAVA
