"""Verify original activity SQL evidence and strict recovery in frozen offline JARs."""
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
    agent=next(p for p in deps if p.name.startswith('mockito-core-'));source=ROOT/'tools/SocialActivitySqlProbe.java'
    result={'status':'RUNNING','server_started':False,'old_jar_sha256':digest(old),'new_jar_sha256':digest(new),'probe_sha256':digest(source),'runs':[],'checks':[]}
    def argfile(name,values):
        p=out/(name+'.args');p.write_text('\n'.join('"'+str(v).replace('\\','/')+'"' for v in values)+'\n',encoding='utf-8');return p
    def cp(product):return os.pathsep.join(str(p) for p in [product,out,*deps])
    def run(case,phase,product=new):
        label=f'{len(result["runs"])+1}-{case}-{phase}'
        values=['-Xms8m','-Xmx96m','-XX:MaxMetaspaceSize=128m','-Xss512k','-XX:+UseSerialGC','-XX:ActiveProcessorCount=1','-XX:TieredStopAtLevel=1','-Dfile.encoding=UTF-8','-javaagent:'+str(agent),'-cp',cp(product),'SocialActivitySqlProbe',phase,out/case]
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
        run('migration','old-write',old);folder=out/'migration';original=rows(folder)
        (out/'old-product-rows.json').write_text(json.dumps(original,indent=2)+'\n')
        party,contest=(folder/'legacy-ids.txt').read_text().splitlines()
        # The old writer dropped metadata. This explicit retained-metadata fixture tests SQL preservation separately.
        with sqlite3.connect(folder/'activities.db') as db:db.execute('UPDATE social_activities SET metadata=? WHERE id=?',(' { "retained": [1, null, {"x":"kept"}] } ',party))
        before=rows(folder);(out/'retained-metadata-fixture.json').write_text(json.dumps(before,indent=2)+'\n')
        run('migration','upgrade');after=rows(folder)
        assert all(row in after['social_activity_participants'] for row in before['social_activity_participants'])
        indexed={r[0]:r for r in after['social_activities']}
        for row in before['social_activities']:
            expected=list(row)
            if row[0]==party:expected[7]='ENDED'
            assert indexed[row[0]]==tuple(expected)
        run('migration','reopen');assert rows(folder)==after
        run('migration','stale');assert rows(folder)==after
        run('migration','reopen');assert rows(folder)==after
        result['checks'].append('Old product original member ids/joined_at and unchanged header fields survive join/start/leave/end and two independent reopen processes; explicit retained-metadata fixture bytes survive exactly.')
        result['checks'].append('New competition type persists; old unrecorded type remains absent; stale writer cannot replace the newer complete SQL authority.')
        for case,sql in [('bad-type',"UPDATE social_activities SET type='BAD' WHERE id=?"),('bad-uuid',"UPDATE social_activity_participants SET player_uuid='broken' WHERE id=(SELECT MIN(id) FROM social_activity_participants WHERE activity_id=?)"),('fractional',"UPDATE social_activities SET duration=1.5 WHERE id=?"),('orphan',"UPDATE social_activity_participants SET activity_id='absent' WHERE activity_id=?"),('duplicate-json',"UPDATE social_activities SET metadata='{\"x\":1,\"x\":2}' WHERE id=?")]:
            replica=out/case;shutil.copytree(folder,replica)
            with sqlite3.connect(replica/'activities.db') as db:db.execute(sql,(party,))
            raw=digest(replica/'activities.db');run(case,'reject');assert digest(replica/'activities.db')==raw
        for table in ('social_activities','social_activity_participants'):
            case='missing-'+table;replica=out/case;shutil.copytree(folder,replica)
            with sqlite3.connect(replica/'activities.db') as db:db.execute('DROP TABLE '+table)
            raw=digest(replica/'activities.db');run(case,'reject');assert digest(replica/'activities.db')==raw
        result['checks'].append('Invalid archived type, UUID, fractional integer, orphan membership, duplicate JSON and either missing table reject the entire candidate without rewriting the database bytes.')
        result['status']='VERIFIED'
    except Exception as failure:result.update(status='FAILED',error=repr(failure));raise
    finally:(out/'result.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(json.dumps({'status':result['status'],'jvms':len(result['runs']),'checks':len(result['checks']),'server_started':False}))
if __name__=='__main__':main()
