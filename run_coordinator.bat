@echo off
chcp 65001 > nul
cd /d "%~dp0"
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -Dsun.rmi.transport.tcp.responseTimeout=3000 -Dsun.rmi.transport.connectionTimeout=3000 -Dsun.rmi.transport.tcp.handshakeTimeout=3000 -cp "bin;lib/postgresql-42.7.3.jar" coordinator.CoordinatorGUI
