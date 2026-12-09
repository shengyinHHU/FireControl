"""Isolated MySQL + real MyBatis/DataScope + loopback SMS platform. Never reads live SMS keys."""
from pathlib import Path
import json, os, re, socket, subprocess, tempfile, time

ROOT = Path(__file__).resolve().parents[2]
BIN = Path(os.environ.get('MYSQL_BIN', r'D:\mysql-9.3.0-winx64\bin'))
work = Path(tempfile.mkdtemp(prefix='fire-sms-'))
flags = getattr(subprocess, 'CREATE_NO_WINDOW', 0)

def run(args, **kw):
    result = subprocess.run([str(x) for x in args], creationflags=flags, stdout=subprocess.PIPE, stderr=subprocess.PIPE, **kw)
    if result.returncode:
        raise RuntimeError((result.stdout + result.stderr).decode('utf-8', errors='replace')[-6000:])
    return result.stdout.decode('utf-8', errors='replace')

run([BIN/'mysqld.exe', '--no-defaults', '--initialize-insecure', '--datadir='+str(work/'data')], timeout=60)
with socket.socket() as sock:
    sock.bind(('127.0.0.1', 0)); port = sock.getsockname()[1]
log = (work/'mysql.log').open('wb')
server = subprocess.Popen([str(BIN/'mysqld.exe'), '--no-defaults', '--datadir='+str(work/'data'), '--port='+str(port), '--bind-address=127.0.0.1', '--mysqlx=OFF', '--skip-log-bin', '--console'], stdout=log, stderr=log, creationflags=flags)
client = [BIN/'mysql.exe', '--no-defaults', '--protocol=TCP', '--host=127.0.0.1', '--port='+str(port), '--user=root', '--default-character-set=utf8mb4', '--batch', '--skip-column-names']
def sql(query):
    return run(client, input=query.encode('utf-8'), timeout=20)

try:
    for _ in range(100):
        try: sql('SELECT 1;'); break
        except RuntimeError: time.sleep(.2)
    else: raise RuntimeError('Isolated MySQL startup timeout')
    sql("""CREATE DATABASE dachang CHARACTER SET utf8mb4;USE dachang;
    CREATE TABLE fire_place(place_id BIGINT PRIMARY KEY,name VARCHAR(255),address VARCHAR(500),longitude DECIMAL(15,9),latitude DECIMAL(15,9),coordinate_system VARCHAR(24),status CHAR(1),del_flag CHAR(1),dept_id BIGINT);
    CREATE TABLE fire_gateway(gateway_id BIGINT PRIMARY KEY,place_id BIGINT,dept_id BIGINT,enabled CHAR(1),del_flag CHAR(1));
    CREATE TABLE fire_event(event_id VARCHAR(160) PRIMARY KEY,gateway_id BIGINT,event_kind VARCHAR(32),name VARCHAR(500),received_at DATETIME);
    CREATE TABLE fire_119_incident(incident_id BIGINT AUTO_INCREMENT PRIMARY KEY,external_id VARCHAR(100),source_system VARCHAR(64),case_type_code VARCHAR(16),address VARCHAR(500),description TEXT,alarm_time DATETIME,first_synced_at DATETIME,geofence_status VARCHAR(20),geofence_version VARCHAR(255),source_counterfeit INT,dept_id BIGINT);
    CREATE TABLE fire_alarm_simulation(simulation_id VARCHAR(100) PRIMARY KEY);
    """)
    audit=(ROOT/'SQL/fire_sms.sql').read_text('utf-8').split('INSERT INTO sys_menu')[0]
    sql(audit)
    schema=(ROOT/'SQL/fire_alarm_sms.sql').read_text('utf-8');sql(schema);sql(schema)
    framework=(ROOT/'SQL/ry_20260417.sql').read_text('utf-8')
    sql('USE dachang;'+re.search(r'create table sys_menu\s*\([\s\S]*?;',framework,re.I).group(0))
    settings=(ROOT/'SQL/fire_alarm_sms_settings.sql').read_text('utf-8');sql(settings);sql(settings)
    # Simulate a deployed two-number configuration edited by an operator before upgrading.
    sql("USE dachang;UPDATE fire_alarm_sms_settings SET mobile1='13900000001',mobile2='13900000002',revision=7;")
    recipients=(ROOT/'SQL/fire_alarm_sms_recipients.sql').read_text('utf-8');sql(recipients);sql(recipients)
    assert json.loads(sql('USE dachang;SELECT recipients FROM fire_alarm_sms_settings;')) == ['13900000001','13900000002']
    assert sql('USE dachang;SELECT revision FROM fire_alarm_sms_settings;').strip() == '7'
    # Both old and new scripts may be rerun without restoring a deliberately emptied recipient list.
    sql("USE dachang;UPDATE fire_alarm_sms_settings SET recipients=JSON_ARRAY();")
    sql(settings);sql(recipients)
    assert json.loads(sql('USE dachang;SELECT recipients FROM fire_alarm_sms_settings;')) == []
    sql("USE dachang;UPDATE fire_alarm_sms_settings SET recipients=JSON_ARRAY('13800000001','13800000002','13800000003');")
    sql(settings);sql(recipients)
    assert json.loads(sql('USE dachang;SELECT recipients FROM fire_alarm_sms_settings;')) == ['13800000001','13800000002','13800000003']
    # Reset only this disposable fixture for the full source/dispatch integration sequence.
    sql("USE dachang;UPDATE fire_alarm_sms_settings SET mobile1='14751961702',mobile2='18118819985',recipients=JSON_ARRAY('14751961702','18118819985'),revision=1;")
    build = run([os.environ.get('MAVEN_CMD', r'D:\Downloads\apache-maven-3.9.16\bin\mvn.cmd'), '-o', '-X', '-pl', 'ruoyi-admin', '-am', '-DskipTests', 'compile'], cwd=ROOT/'RuoYi-Vue-master', timeout=120)
    paths = re.findall(r'compilePath = \[([^\r\n]+)\]', build)
    if not paths: raise RuntimeError('No compiler dependency path')
    cp = os.pathsep.join(paths[-1].split(', ')); classes = work/'classes'; classes.mkdir()
    run(['javac', '-encoding', 'UTF-8', '-cp', cp, '-d', classes, ROOT/'tools/sms/AlarmSmsIntegrationCheck.java'], timeout=30)
    (work/"logback.xml").write_text('<configuration><root level="OFF"/></configuration>', "utf-8")
    result = run(['java', '-Dlogback.configurationFile='+str(work/"logback.xml"), '-Dfile.encoding=UTF-8', '-cp', str(classes)+os.pathsep+cp, 'AlarmSmsIntegrationCheck', port, ROOT], timeout=90)
    print(result)
    output = ROOT/'docs/verification/alarm-sms-integration.json'; output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(dict(isolatedMySQL=True, stubSmsClient=True, schemaRepeatSafe=True, legacyUpgradePreservesEdits=True, rerunPreservesEmptyAndLongLists=True, businessDatabaseAccessed=False, liveSmsSent=False, result=result.strip()), ensure_ascii=False, indent=2), 'utf-8')
finally:
    try: run([BIN/'mysqladmin.exe', '--no-defaults', '--protocol=TCP', '--host=127.0.0.1', '--port='+str(port), '--user=root', 'shutdown'], timeout=10)
    finally:
        try: server.wait(timeout=10)
        except subprocess.TimeoutExpired: server.terminate(); server.wait(timeout=5)
        log.close()
