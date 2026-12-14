@echo off
chcp 65001 > nul
cd /d "%~dp0"
set SERVER_IP=127.0.0.1
if not "%1"=="" set SERVER_IP=%1

start "Worker 1" cmd /c run_worker.bat --auto-connect --server-ip %SERVER_IP% --self-ip %SERVER_IP% --port 1201 --user worker1 --pass 123
start "Worker 2" cmd /c run_worker.bat --auto-connect --server-ip %SERVER_IP% --self-ip %SERVER_IP% --port 1202 --user worker2 --pass 123
start "Worker 3" cmd /c run_worker.bat --auto-connect --server-ip %SERVER_IP% --self-ip %SERVER_IP% --port 1203 --user worker3 --pass 123
start "Worker 4" cmd /c run_worker.bat --auto-connect --server-ip %SERVER_IP% --self-ip %SERVER_IP% --port 1204 --user worker4 --pass 123
start "Worker 5" cmd /c run_worker.bat --auto-connect --server-ip %SERVER_IP% --self-ip %SERVER_IP% --port 1205 --user worker5 --pass 123
