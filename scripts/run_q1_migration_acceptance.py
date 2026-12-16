"""Replay migration methods against private Linux MySQL using unchanged compiled tests.

The fixture changes only the JVM working directory and supplies its own relative
runtime/dev-mysql.json. It never redirects the real project's database state.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time
import uuid
import xml.etree.ElementTree as ET
from dev_mysql import sql, alive
from qa_isolation import validate_state

ROOT=Path(__file__).resolve().parents[1]
MYSQL=Path('D:/develop/mysql8.0/bin/mysql.exe')
MAVEN=Path('D:/develop/apache-maven-3.9.9/bin/mvn.cmd')
NS='http://maven.apache.org/POM/4.0.0'


def validate_pattern(pattern):
    if not pattern or any(not re.fullmatch(r'cn\.tcm\.platform\.(?:qa\.)?[A-Za-z0-9_]+MigrationTest#[A-Za-z0-9_]+',p) for p in pattern.split(',')):
        raise ValueError('Only explicit migration methods are permitted')
    return pattern


def report_root(value=None):
    directory=Path(value).resolve() if value is not None else ROOT/'runtime/q1-batch-two'
    if directory.parent!=(ROOT/'runtime').resolve() or not re.fullmatch(r'q1-batch-[a-z0-9-]+',directory.name):raise ValueError('Report directory must be an owned Q1 runtime batch')
    return directory


def validate_fixture(directory,project,output_directory=None):
    if not re.fullmatch(r'tcm-q1-mysql-test-[a-f0-9]{12}',project):raise ValueError('Invalid private MySQL project')
    if directory.resolve().parent!=report_root(output_directory) or directory.name!=project:raise ValueError('Fixture must stay in its owned runtime directory')


def native_fingerprint():
    state=json.loads((ROOT/'runtime/dev-mysql.json').read_text(encoding='utf-8-sig'))
    validate_state(ROOT/'runtime',state)
    if not alive(state['pid']):return None
    binary=MYSQL.parent
    if Path(sql(binary,state,'SELECT @@datadir')).resolve()!=(Path(state['scratch'])/'data').resolve():raise ValueError('Unexpected native datasource')
    tables=sql(binary,state,"SELECT table_name FROM information_schema.tables WHERE table_schema='tcm_stage_one' ORDER BY table_name").splitlines()
    values=[]
    for table in tables:
        if not re.fullmatch('[A-Za-z0-9_]+',table):raise ValueError('Unexpected table name')
        rows=sql(binary,state,f'SELECT * FROM tcm_stage_one.`{table}`').splitlines()
        values.append((table,hashlib.sha256('\n'.join(sorted(rows)).encode()).hexdigest()))
    return hashlib.sha256(json.dumps(values).encode()).hexdigest()


def private_pom(directory):
    ET.register_namespace('',NS)
    tree=ET.parse(ROOT/'backend/pom.xml');build=tree.getroot().find('{'+NS+'}build')
    def set_value(parent,key,value):
        child=parent.find('{'+NS+'}'+key)
        if child is None:child=ET.SubElement(parent,'{'+NS+'}'+key)
        child.text=str(value)
    backend=directory/'backend';backend.mkdir()
    for key,value in [('directory',backend/'target'),('outputDirectory',ROOT/'backend/target/classes'),('testOutputDirectory',ROOT/'backend/target/test-classes')]:set_value(build,key,value)
    plugins=build.find('{'+NS+'}plugins');plugin=ET.SubElement(plugins,'{'+NS+'}plugin')
    for key,value in [('groupId','org.apache.maven.plugins'),('artifactId','maven-surefire-plugin'),('version','3.5.6')]:set_value(plugin,key,value)
    config=ET.SubElement(plugin,'{'+NS+'}configuration')
    for key,value in [('workingDirectory',backend),('reportsDirectory',backend/'target/surefire-reports')]:set_value(config,key,value)
    target=backend/'pom.xml';tree.write(target,encoding='utf-8',xml_declaration=True)
    resources=backend/'src/main/resources/db/migration';resources.mkdir(parents=True)
    for source in (ROOT/'backend/src/main/resources/db/migration').glob('*.sql'):shutil.copyfile(source,resources/source.name)
    return target


def readiness_budget(value):
    if not isinstance(value,int) or isinstance(value,bool) or not 30<=value<=600:raise ValueError('Readiness timeout must be 30 to 600 seconds')
    return value


def run(pattern,output_directory=None,readiness_timeout=180):
    validate_pattern(pattern)
    readiness_budget(readiness_timeout)
    output=report_root(output_directory)
    project='tcm-q1-mysql-test-'+uuid.uuid4().hex[:12]
    directory=output/project;validate_fixture(directory,project,output);directory.mkdir(parents=True)
    report={'project':project,'workingDirectory':str(directory/'backend'),'unchangedCompiledTests':True,'cleaned':False,'exitCode':1}
    for part in pattern.split(','):
        path=ROOT/'backend/target/test-classes'/(part.split('#')[0].replace('.','/')+'.class')
        if not path.is_file():raise ValueError('Compile the actual backend tests first')
    for name in ['V35__rag_index_execution.sql','V36__rag_generation_checks.sql']:
        if (ROOT/'backend/target/classes/db/migration'/name).read_bytes()!=(ROOT/'backend/src/main/resources/db/migration'/name).read_bytes():raise ValueError('Compiled migration resources are stale')
    inspect=subprocess.run(['docker','image','inspect','mysql:8.0.42','--format','{{json .RepoDigests}}'],capture_output=True,text=True)
    if inspect.returncode:raise RuntimeError('Pull official mysql:8.0.42 before acceptance')
    image=next((d for d in json.loads(inspect.stdout) if re.fullmatch(r'mysql@sha256:[a-f0-9]{64}',d)),None)
    if image is None:raise ValueError('Official MySQL digest required')
    compose=directory/'compose.json'
    compose.write_text(json.dumps({'services':{'mysql':{'image':image,'ports':['127.0.0.1:0:3306'],'environment':{'MYSQL_ALLOW_EMPTY_PASSWORD':'yes','MYSQL_ROOT_HOST':'%'},'command':['--mysqlx=OFF','--skip-log-bin','--innodb-buffer-pool-size=128M'],'mem_limit':'768m','volumes':['private-data:/var/lib/mysql']}},'volumes':{'private-data':{}}},indent=2))
    def control(*args):
        validate_fixture(directory,project,output)
        return subprocess.run(['docker','compose','-p',project,'-f',str(compose),*args],capture_output=True,text=True)
    before=native_fingerprint();report['nativeMainBefore']=before
    try:
        report['stage']='STARTING'
        if control('up','-d').returncode:raise RuntimeError('Private MySQL startup failed')
        mapped=control('port','mysql','3306')
        if mapped.returncode:raise RuntimeError('Private MySQL port unavailable')
        port=int(mapped.stdout.strip().rsplit(':',1)[1]);report['port']=port;report['image']=image
        report['stage']='WAITING_FOR_VERSION';report['readinessTimeoutSeconds']=readiness_timeout
        deadline=time.monotonic()+readiness_timeout
        while True:
            ping=subprocess.run([str(MYSQL),'--no-defaults','--protocol=TCP','--host=127.0.0.1',f'--port={port}','--user=root','--password=','--batch','--skip-column-names','-e','SELECT VERSION()'],capture_output=True,text=True)
            if ping.returncode==0:break
            if time.monotonic()>deadline:raise RuntimeError('Private MySQL readiness timeout')
            time.sleep(.5)
        report['version']=ping.stdout.strip()
        if report['version']!='8.0.42':raise ValueError('MySQL version must match native acceptance')
        report['stage']='PREPARING_TESTS'
        runtime=directory/'runtime';runtime.mkdir();anchor=runtime/'mysql-anchor';anchor.mkdir()
        (runtime/'dev-mysql.json').write_text(json.dumps({'port':port,'scratch':str(anchor),'dockerProject':project,'memory':'PRIVATE_DOCKER_FIXTURE'}))
        pom=private_pom(directory)
        launcher=directory/'run.ps1';launcher.write_text("param([string]$Maven,[string]$Pom,[string]$Pattern)\n$env:JAVA_HOME='D:/develop/Java/jdk-17'\n& $Maven -B -f $Pom \"-Dtest=$Pattern\" surefire:test\nexit $LASTEXITCODE\n")
        report['stage']='TESTING'
        report['exitCode']=subprocess.run(['pwsh','-NoProfile','-File',str(launcher),'-Maven',str(MAVEN),'-Pom',str(pom),'-Pattern',pattern],cwd=directory/'backend').returncode
        report['stage']='FINISHED'
    except Exception as error:
        report['failureType']=type(error).__name__
        diagnostics=control('logs','--no-color','mysql')
        (directory/'mysql-diagnostics.log').write_text(diagnostics.stdout+'\n'+diagnostics.stderr,encoding='utf-8')
        raise
    finally:
        report['cleaned']=control('down','--volumes').returncode==0
        report['nativeMainAfter']=native_fingerprint();report['nativeMainUnchanged']=before==report['nativeMainAfter']
        (directory/'result.json').write_text(json.dumps(report,indent=2))
        (output/'linux-migration-result.json').write_text(json.dumps(report,indent=2))
        if not report['cleaned'] or not report['nativeMainUnchanged']:raise RuntimeError('Isolation or cleanup check failed')
    return report['exitCode']


if __name__=='__main__':
    parser=argparse.ArgumentParser();parser.add_argument('--test-pattern');parser.add_argument('--output-directory');parser.add_argument('--readiness-timeout-seconds',type=int,default=180);args=parser.parse_args()
    try:
        pattern=args.test_pattern or ','.join(c['class']+'#'+c['method'] for c in json.loads((ROOT/'runtime/q1-batch-two/full-failures.json').read_text()))
        sys.exit(run(pattern,args.output_directory,args.readiness_timeout_seconds))
    except Exception as error:
        print('Private Linux migration acceptance failed: '+type(error).__name__,file=sys.stderr);sys.exit(1)
