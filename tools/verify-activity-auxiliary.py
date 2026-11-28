"""Freeze-product activity auxiliary schema migration, restart and damaged-copy checks."""
from pathlib import Path
import argparse,hashlib,json,os,shutil,sqlite3,subprocess,xml.etree.ElementTree as ET
ROOT=Path(__file__).resolve().parents[1]
def digest(path):
    with path.open('rb') as stream:return hashlib.file_digest(stream,'sha256').hexdigest()
def main():
    parser=argparse.ArgumentParser(description=__doc__)
    for key in ('old-jar','new-jar','java-home','test-xml','output'):parser.add_argument('--'+key,type=Path,required=True)
    args=parser.parse_args();out=args.output.resolve();out.mkdir(parents=True,exist_ok=False)
    old,new=args.old_jar.resolve(),args.new_jar.resolve();java=args.java_home/'bin/java.exe';javac=args.java_home/'bin/javac.exe'
    props=ET.parse(args.test_xml).getroot().find('properties');captured=next(p.get('value') for p in props if p.get('name')=='surefire.test.class.path')
    deps=[Path(p) for p in captured.split(os.pathsep) if p.endswith('.jar')];assert all(p.is_file() for p in deps)
    agent=next(p for p in deps if p.name.startswith('mockito-core-'));source=ROOT/'tools/SocialActivityAuxiliaryProbe.java'
    result={'status':'RUNNING','server_started':False,'old_jar_sha256':digest(old),'new_jar_sha256':digest(new),'probe_sha256':digest(source),'runs':[],'checks':[]}
    def argfile(name,values):
        p=out/(name+'.args');p.write_text('\n'.join('"'+str(v).replace('\\','/')+'"' for v in values)+'\n',encoding='utf-8');return p
    def cp(product):return os.pathsep.join(str(p) for p in [product,out,*deps])
    def run(case,phase,product=new):
        label=f'{len(result["runs"])+1}-{case}-{phase}'
        values=['-Xms8m','-Xmx96m','-XX:MaxMetaspaceSize=128m','-Xss512k','-XX:+UseSerialGC','-XX:ActiveProcessorCount=1','-XX:TieredStopAtLevel=1','-Dfile.encoding=UTF-8','-javaagent:'+str(agent),'-cp',cp(product),'dev.starcore.starcore.social.simulation.SocialActivityAuxiliaryProbe',phase,out/case]
        p=subprocess.run([str(java),'@'+str(argfile(label,values))],capture_output=True,timeout=90)
        (out/(label+'.log')).write_bytes(p.stdout+p.stderr);result['runs'].append({'case':case,'phase':phase,'jar':str(product),'exit_code':p.returncode})
        assert p.returncode==0,(label,'See preserved log')
        lines=[line for line in p.stdout.decode('utf-8').splitlines() if line.startswith('{')];assert len(lines)==1 and json.loads(lines[0])['verified'],label
    def rows(folder):
        with sqlite3.connect((folder/'activities.db').as_uri()+'?mode=ro',uri=True) as db:
            return {table:db.execute('SELECT * FROM '+table+' ORDER BY id').fetchall() for table in ('social_activities','social_activity_participants')}
    try:
        p=subprocess.run([str(javac),'-J-Xmx96m','-J-XX:ActiveProcessorCount=1','@'+str(argfile('compile',['-encoding','UTF-8','-proc:none','--release','21','-cp',cp(new),'-d',out,source]))],capture_output=True,timeout=90)
        (out/'compile.log').write_bytes(p.stdout+p.stderr);assert p.returncode==0,'Probe compile failed'
        run('migration','old-write',old);folder=out/'migration';before=rows(folder)
        (out/'original-rows.json').write_text(json.dumps(before,indent=2)+'\n')
        run('migration','upgrade');after=rows(folder)
        for table,records in before.items():assert all(row in after[table] for row in records)
        run('migration','reopen');run('migration','reopen');assert rows(folder)==after
        result['checks'].append('Actual old JAR could not persist invitation history; original rows remain intact, current invitations/applications survive separate JVM reopens, and legacy provenance stays unrecorded while new activity provenance is complete.')
        run('migration','cancel');run('migration','terminal');terminal=rows(folder)
        assert terminal['social_activity_participants']==after['social_activity_participants']
        legacy=(folder/'legacy-id.txt').read_text();actual={r[0]:r for r in terminal['social_activities']}
        for row in after['social_activities']:
            expected=list(row)
            if row[0]==legacy:expected[7]='CANCELLED'
            assert actual[row[0]]==tuple(expected)
        result['checks'].append('Cancellation persists terminal status without deleting original activity/member evidence or unrelated pending applications.')
        for case,statements in [
            ('missing-gate',['DELETE FROM starcore_activity_write_gate']),
            ('missing-row',['DELETE FROM starcore_activity_auxiliary']),
            ('future-schema',['UPDATE starcore_activity_auxiliary SET schema_version=999']),
            ('duplicate-invite',['UPDATE starcore_activity_auxiliary SET invited_json=\'["00000000-0000-0000-0000-000000000002","00000000-0000-0000-0000-000000000002"]\'']),
            ('bad-application',["UPDATE starcore_activity_auxiliary SET applicants_json='[null]'"]),
            ('missing-aux',['DROP TABLE starcore_activity_auxiliary']),
            ('lost-originals',['DROP TABLE social_activity_participants','DROP TABLE social_activities'])]:
            replica=out/case;shutil.copytree(folder,replica)
            with sqlite3.connect(replica/'activities.db') as db:
                for sql in statements:db.execute(sql)
            original=digest(replica/'activities.db');run(case,'reject');assert digest(replica/'activities.db')==original
        result['checks'].append('Missing marker/row/table, future schema, duplicate invitation, invalid application and loss of both original tables with retained auxiliary authority are rejected byte-for-byte.')
        result['status']='VERIFIED'
    except Exception as failure:result.update(status='FAILED',error=repr(failure));raise
    finally:(out/'result.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(json.dumps({'status':result['status'],'jvms':len(result['runs']),'checks':len(result['checks']),'server_started':False}))
if __name__=='__main__':main()
