"""Upgrade the installed relay to a single dynamic VPN gateway, preserving pairing."""
import copy
import datetime
import json
import os
from pathlib import Path
import subprocess
import tempfile


def gateway_config(document, gateway):
    result = copy.deepcopy(document)
    production = result.get("destinations", {}).get("production")
    if not isinstance(production, dict):
        raise ValueError("缺少原 production 配置，请先安装原对讲版转发程序")
    ssh = production.get("ssh", {})
    if not ssh.get("enabled") or ssh.get("host") != "218.94.2.84" or ssh.get("port") != 18881:
        raise ValueError("现场生产SSH配置与本升级包不符")
    intercom = production.get("intercom")
    if not isinstance(intercom, dict) or not intercom.get("private_key_file"):
        raise ValueError("缺少现有对讲专用密钥配置")
    intercom.pop("cameras", None)
    intercom["gateway"] = copy.deepcopy(gateway)
    intercom["enabled"] = True
    result["active_target"] = "production"
    return result


def stage(path, content, mode, owner):
    descriptor, name = tempfile.mkstemp(prefix=".gateway-upgrade-", dir=str(path.parent))
    try:
        with os.fdopen(descriptor, "wb") as stream:
            os.fchmod(stream.fileno(), mode)
            os.fchown(stream.fileno(), *owner)
            stream.write(content)
            stream.flush()
            os.fsync(stream.fileno())
    except BaseException:
        os.unlink(name)
        raise
    return Path(name)


def install(directory, new_binary, gateway, validate, restart):
    config, binary = directory / "config.json", directory / "fire-relay"
    if config.is_symlink() or binary.is_symlink():
        raise ValueError("现场配置或程序是符号链接，请先核对实际安装目录")
    original, previous = config.read_bytes(), binary.read_bytes()
    metadata, executable = config.stat(), binary.stat()
    updated = gateway_config(json.loads(original.decode("utf-8-sig")), gateway)
    payload = (json.dumps(updated, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
    staged_binary = stage(binary, new_binary, 0o755, (executable.st_uid, executable.st_gid))
    staged_config = stage(config, payload, metadata.st_mode & 0o777, (metadata.st_uid, metadata.st_gid))
    try:
        validate(staged_binary, staged_config)
        if config.read_bytes() != original or binary.read_bytes() != previous:
            raise RuntimeError("检查期间原安装发生变化，未替换")
        stamp = datetime.datetime.now().strftime("%Y%m%d-%H%M%S-%f")
        backup = directory / ("before-gateway-" + stamp)
        backup.mkdir(mode=0o700)
        for name, content in (("config.json", original), ("fire-relay", previous)):
            fd = os.open(str(backup / name), os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
            with os.fdopen(fd, "wb") as stream:
                stream.write(content)
        try:
            os.replace(str(staged_binary), str(binary))
            os.replace(str(staged_config), str(config))
            restart()
        except BaseException:
            restored_binary = stage(binary, previous, executable.st_mode & 0o777, (executable.st_uid, executable.st_gid))
            restored_config = stage(config, original, metadata.st_mode & 0o777, (metadata.st_uid, metadata.st_gid))
            os.replace(str(restored_binary), str(binary))
            os.replace(str(restored_config), str(config))
            print("升级启动失败，已恢复原程序与配置，并尝试重启原服务。", flush=True)
            restart()
            raise
        return backup
    finally:
        for path in (staged_binary, staged_config):
            if path.exists():
                path.unlink()


def main():
    if os.name != "posix" or os.geteuid() != 0:
        raise SystemExit("请在麒麟上执行 sudo sh upgrade-gateway.sh")
    directory = Path("/opt/firecontrol-relay")
    package = Path(__file__).resolve().parent
    unit = "firecontrol-relay.service"
    subprocess.run(["systemctl", "is-active", "--quiet", unit], check=True)
    gateway = json.loads((package / "gateway-production.json").read_text(encoding="utf-8"))
    def validate(binary, config):
        subprocess.run(["runuser", "-u", "fire-relay", "--", str(binary), "--config", str(config),
                        "--target", "production", "--check-config"], cwd=str(directory), check=True, timeout=30)
    def restart():
        subprocess.run(["systemctl", "restart", unit], check=True, timeout=60)
        subprocess.run(["systemctl", "is-active", "--quiet", unit], check=True)
    backup = install(directory, (package / "fire-relay").read_bytes(), gateway, validate, restart)
    print("动态网关升级完成；原程序与配置备份：" + str(backup), flush=True)
    print("无需逐台填写摄像机清单；在网页保存真实摄像机IP及SDK端口即可。", flush=True)
    subprocess.run(["journalctl", "-u", unit, "-n", "45", "--no-pager"], check=False)


if __name__ == "__main__":
    main()
