@echo off
chcp 65001 > nul
cd /d "%~dp0"

if exist bin rmdir /s /q bin
if exist dist rmdir /s /q dist
mkdir bin
mkdir dist

dir /s /B src\*.java test\*.java > sources.txt
javac --release 17 -encoding UTF-8 -cp "lib/postgresql-42.7.3.jar" -d bin @sources.txt
set ERR=%ERRORLEVEL%
del sources.txt
if %ERR% NEQ 0 (
    echo Compile FAILED!
    exit /b %ERR%
)

copy /Y db.properties bin\ > nul
jar cfe dist\worker.jar worker.WorkerMain -C bin common -C bin strategy -C bin worker
if %ERRORLEVEL% NEQ 0 (
    echo Jar packaging FAILED!
    exit /b 1
)

if exist dist\worker_package rmdir /s /q dist\worker_package
mkdir dist\worker_package
copy /Y dist\worker.jar dist\worker_package\worker.jar > nul
copy /Y run_worker.sh dist\worker_package\run_worker.sh > nul
(
echo @echo off
echo chcp 65001 ^> nul
echo cd /d "%%~dp0"
echo java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -Dsun.rmi.transport.tcp.responseTimeout=3000 -Dsun.rmi.transport.connectionTimeout=3000 -Dsun.rmi.transport.tcp.handshakeTimeout=3000 -jar worker.jar %%*
) > dist\worker_package\run_worker.bat
(
echo @echo off
echo chcp 65001 ^> nul
echo cd /d "%%~dp0"
echo set /p SERVER_IP="Nhap IP Wi-Fi May chinh: "
echo start "Worker 4" cmd /c run_worker.bat --auto-connect --server-ip %%SERVER_IP%% --port 1201 --user worker4 --pass 123
echo start "Worker 5" cmd /c run_worker.bat --auto-connect --server-ip %%SERVER_IP%% --port 1202 --user worker5 --pass 123
) > dist\worker_package\run_2_workers.bat
(
echo HUONG DAN CHAY MAY PHU (WORKER^) TREN MAY KHAC
echo ==================================================
echo 1. Yeu cau: May da cai Java 17 tro len.
echo 2. Ket noi chung mang Wi-Fi / Hotspot voi May chinh.
echo 3. Giai nen thu muc nay:
echo    - Mo 1 Worker: chay run_worker.bat ^(nhap IP May chinh, chon IP Wi-Fi may nay, bam Ket noi^).
echo    - Mo nhanh 2 Worker: chay run_2_workers.bat ^(nhap IP May chinh, tu dong mo worker4 va worker5^).
echo 4. Neu khong ket noi duoc, kiem tra da mo Firewall Windows cho cong TCP 1099-1210 chua.
) > dist\worker_package\HUONG_DAN_CHAY.txt

powershell -NoProfile -Command "Compress-Archive -Path 'dist\worker_package\*' -DestinationPath 'dist\worker_package.zip' -Force"
if %ERRORLEVEL% NEQ 0 (
    echo Zip packaging FAILED!
    exit /b 1
)
rmdir /s /q dist\worker_package

echo Compile and dist\worker_package.zip packaging SUCCESS!
