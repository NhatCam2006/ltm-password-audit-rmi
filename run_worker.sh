#!/usr/bin/env bash
cd "$(dirname "$0")"
java -Dfile.encoding=UTF-8 -Dsun.rmi.transport.tcp.responseTimeout=3000 -Dsun.rmi.transport.connectionTimeout=3000 -Dsun.rmi.transport.tcp.handshakeTimeout=3000 -jar worker.jar "$@"
