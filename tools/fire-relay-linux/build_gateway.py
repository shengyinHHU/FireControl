"""Build a paired-identity-free ARM64 gateway upgrade package."""
import hashlib
import json
from pathlib import Path
import tarfile
import build


def main():
    here = Path(__file__).resolve().parent
    output = here / "dist/FireRelay-Kylin-Gateway-1.3.0"
    output.mkdir(parents=True, exist_ok=True)
    allowed = {"fire-relay", "upgrade-gateway.sh", "upgrade_gateway.py", "gateway-production.json", "README.md", "SHA256SUMS"}
    if any(p.name not in allowed or not p.is_file() for p in output.iterdir()):
        raise ValueError("Unexpected file in gateway package directory")
    go = build.toolchain()
    build.compile_go(go, "linux", "arm64", output / "fire-relay")
    elf = build.inspect_elf(output / "fire-relay", 183)
    for source, target in (("upgrade-gateway.sh", "upgrade-gateway.sh"), ("upgrade_gateway.py", "upgrade_gateway.py"),
                           ("gateway-production.json", "gateway-production.json"), ("README-gateway.md", "README.md")):
        (output / target).write_bytes((here / source).read_text(encoding="utf-8").replace("\r\n", "\n").encode("utf-8"))
    (output / "SHA256SUMS").write_bytes("".join(hashlib.sha256(p.read_bytes()).hexdigest() + "  " + p.name + "\n"
                                               for p in sorted(output.iterdir()) if p.name != "SHA256SUMS").encode("ascii"))
    archive = Path(str(output) + ".tar.gz")
    with tarfile.open(archive, "w:gz") as package:
        for path in [output, *sorted(output.iterdir())]:
            info = package.gettarinfo(str(path), output.name if path == output else output.name + "/" + path.name)
            info.uid = info.gid = 0
            info.uname = info.gname = ""
            info.mode = 0o755 if path.is_dir() or path.name == "fire-relay" or path.suffix == ".sh" else 0o644
            if path.is_file():
                with path.open("rb") as stream:
                    package.addfile(info, stream)
            else:
                package.addfile(info)
    manifest = {"release": "1.3.0-gateway", "arm64": elf, "camera_list_required": False,
                "reverse_port": 33880, "contains_credentials": False, "sha256": hashlib.sha256(archive.read_bytes()).hexdigest()}
    (here / "dist/build-gateway.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    print(str(archive))


if __name__ == "__main__":
    main()
