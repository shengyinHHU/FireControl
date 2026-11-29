#!/bin/sh
set -eu
APP_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd -P)
[ "$(id -u)" -eq 0 ] || { printf '%s\n' '请执行 sudo sh upgrade-gateway.sh'; exit 1; }
case "$(uname -s):$(uname -m)" in Linux:aarch64|Linux:arm64) ;; *) printf '%s\n' '此升级包用于麒麟Linux ARM64。'; exit 1 ;; esac
command -v python3 >/dev/null 2>&1 || { printf '%s\n' '需要系统python3；尚未修改安装。'; exit 1; }
cd "$APP_DIR"
sha256sum -c SHA256SUMS
exec python3 "$APP_DIR/upgrade_gateway.py"
