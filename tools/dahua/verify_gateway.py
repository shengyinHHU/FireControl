"""Run the real Go SOCKS gateway against the Java SDK bridge, entirely on loopback."""
import json
import os
from pathlib import Path
import subprocess
import tempfile
import time
import zipfile

ROOT = Path(__file__).resolve().parents[2]
GO_ROOT = ROOT / "tools/fire-relay-linux"
JAVA = Path(r"C:/Program Files/Java/jdk-17/bin")


def main():
    binary = GO_ROOT / ".build/gateway-tests.exe"
    with tempfile.TemporaryDirectory(prefix="firecontrol-gateway-test-") as directory:
        work = Path(directory)
        libraries = work / "libs"
        libraries.mkdir()
        with zipfile.ZipFile(ROOT / "RuoYi-Vue-master/ruoyi-admin/target/ruoyi-admin.jar") as package:
            for name in package.namelist():
                if name.startswith("BOOT-INF/lib/") and name.endswith(".jar"):
                    (libraries / Path(name).name).write_bytes(package.read(name))
        classpath = os.pathsep.join((str(ROOT / "RuoYi-Vue-master/ruoyi-admin/target/classes"),
                                    str(ROOT / "RuoYi-Vue-master/ruoyi-system/target/classes"), str(libraries / "*")))
        source = ROOT / "tools/dahua/DahuaGatewayTest.java"
        config_test = ROOT / "tools/dahua/DahuaGatewayConfigTest.java"
        subprocess.run([str(JAVA / "javac.exe"), "-encoding", "UTF-8", "-cp", classpath, "-d", str(work), str(source), str(config_test)], check=True)
        subprocess.run([str(JAVA / "java.exe"), "-cp", str(work) + os.pathsep + classpath, "DahuaGatewayConfigTest"], check=True, cwd=str(work), timeout=15)
        fixture = work / "fixture.json"
        environment = dict(os.environ, FIRE_DAHUA_GATEWAY_FIXTURE_FILE=str(fixture))
        with (work / "go-fixture.log").open("wb") as log:
            child = subprocess.Popen([str(binary), "-test.run", "^TestDynamicGatewayJavaFixture$", "-test.timeout", "55s"], env=environment, stdout=log, stderr=subprocess.STDOUT, creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
            try:
                until = time.monotonic() + 10
                while not fixture.exists():
                    if child.poll() is not None or time.monotonic() > until:
                        raise RuntimeError("Go fixture failed to start")
                    time.sleep(0.05)
                port = json.loads(fixture.read_text())["port"]
                subprocess.run([str(JAVA / "java.exe"), "-cp", str(work) + os.pathsep + classpath, "DahuaGatewayTest", str(port)], check=True, timeout=35)
            finally:
                Path(str(fixture) + ".stop").touch()
                try:
                    code = child.wait(timeout=5)
                except subprocess.TimeoutExpired:
                    child.kill()
                    child.wait()
                    raise
            if code:
                raise RuntimeError((work / "go-fixture.log").read_text())


if __name__ == "__main__":
    main()
