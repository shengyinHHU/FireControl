"""Start a private Redis process; never reads project credentials or modifies the running Redis."""
from pathlib import Path
import json, os, re, socket, subprocess, tempfile, time
ROOT=Path(__file__).resolve().parents[2]
work=Path(tempfile.mkdtemp(prefix='alarm-maintenance-'))
flags=getattr(subprocess,'CREATE_NO_WINDOW',0)
def run(args,**kwargs):
    result=subprocess.run([str(arg) for arg in args],creationflags=flags,stdout=subprocess.PIPE,stderr=subprocess.PIPE,**kwargs)
    if result.returncode:raise RuntimeError((result.stdout+result.stderr).decode('utf-8',errors='replace')[-6500:])
    return result.stdout.decode('utf-8',errors='replace')
with socket.socket() as probe:probe.bind(('127.0.0.1',0));port=probe.getsockname()[1]
config=work/'redis.conf';config.write_text(f'bind 127.0.0.1\nport {port}\nprotected-mode yes\nsave ""\nappendonly no\ndir "{work.as_posix()}"\n','utf-8')
log=(work/'redis.log').open('wb')
server=subprocess.Popen([r'E:\software\Redis-x64-5.0.14.1\redis-server.exe',str(config)],stdout=log,stderr=log,creationflags=flags)
try:
    for _ in range(80):
        if server.poll() is not None:raise RuntimeError('Isolated Redis exited: '+(work/'redis.log').read_text(errors='replace')[-1200:])
        try:
            with socket.create_connection(('127.0.0.1',port),timeout=.2):break
        except OSError:time.sleep(.1)
    else:raise RuntimeError('Redis startup timeout')
    build=run([r'D:\env\apache-maven-3.9.9\bin\mvn.cmd','-o','-X','-pl','ruoyi-admin','-am','-DskipTests','compile'],cwd=ROOT/'RuoYi-Vue-master',timeout=120)
    paths=re.findall(r'compilePath = \[([^\r\n]+)\]',build)
    if not paths:raise RuntimeError('Missing compiler path')
    cp=os.pathsep.join(paths[-1].split(', '));classes=work/'classes';classes.mkdir()
    run(['javac','-encoding','UTF-8','-cp',cp,'-d',classes,ROOT/'tools/alarm-maintenance/MaintenanceIntegrationCheck.java'],timeout=30)
    (work/'logback.xml').write_text('<configuration><root level="OFF"/></configuration>','utf-8')
    result=run(['java','-Dlogback.configurationFile='+str(work/'logback.xml'),'-Dfile.encoding=UTF-8','-cp',str(classes)+os.pathsep+cp,'MaintenanceIntegrationCheck',port],timeout=60)
    print(result)
    out=ROOT/'outputs/alarm-maintenance';out.mkdir(parents=True,exist_ok=True)
    (out/'integration.json').write_text(json.dumps(dict(isolatedRedis=True,realLuaCAS=True,actualMethodPermissions=True,businessDatabaseAccessed=False,productionRedisAccessed=False,result=result.strip()),ensure_ascii=False,indent=2),'utf-8')
finally:
    server.terminate();server.wait(timeout=10);log.close()
