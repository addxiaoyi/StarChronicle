"""Frozen-product legacy reward evidence, pagination and rejection checks; no payout or server."""
from pathlib import Path
import argparse,hashlib,json,os,shutil,sqlite3,subprocess,xml.etree.ElementTree as ET
ROOT=Path(__file__).resolve().parents[1]
def digest(path):
    with path.open('rb') as stream:return hashlib.file_digest(stream,'sha256').hexdigest()
def main():
    parser=argparse.ArgumentParser(description=__doc__)
    for key in ('old-jar','new-jar','java-home','test-xml','output'):parser.add_argument('--'+key,type=Path,required=True)
    args=parser.parse_args();out=args.output.resolve();out.mkdir(parents=True,exist_ok=False)
    old,new=args.old_jar.resolve(),args.new_jar.resolve();exe='.exe' if os.name=='nt' else ''
    java=args.java_home/('bin/java'+exe);javac=args.java_home/('bin/javac'+exe)
    props=ET.parse(args.test_xml).getroot().find('properties')
    captured=next(p.get('value') for p in props if p.get('name')=='surefire.test.class.path')
    deps=[Path(p) for p in captured.split(os.pathsep) if p.endswith('.jar')];assert all(p.is_file() for p in deps)
    agent=next(p for p in deps if p.name.startswith('mockito-core-'));source=ROOT/'tools/LegacyActivityRewardProbe.java'
    result={'status':'RUNNING','server_started':False,'old_jar_sha256':digest(old),'new_jar_sha256':digest(new),
            'probe_sha256':digest(source),'runs':[],'checks':[],'fixture_origin':'Original activity tables created by old JAR; legacy activity_rewards rows are explicitly labeled SQL fixtures based on V22, not claimed to be written by the old service.'}
    def arguments(name,values):
        path=out/(name+'.args');path.write_text('\n'.join('"'+str(v).replace('\\','/')+'"' for v in values)+'\n',encoding='utf-8');return path
    def cp(product):return os.pathsep.join(str(p) for p in [product,out,*deps])
    def run(case,phase,product=new):
        label=f'{len(result["runs"])+1}-{case}-{phase}'
        values=['-Xms8m','-Xmx96m','-XX:MaxMetaspaceSize=128m','-Xss512k','-XX:+UseSerialGC',
            '-XX:ActiveProcessorCount=1','-XX:TieredStopAtLevel=1','-Dfile.encoding=UTF-8','-javaagent:'+str(agent),
            '-cp',cp(product),'dev.starcore.starcore.social.simulation.LegacyActivityRewardProbe',phase,out/case]
        p=subprocess.run([str(java),'@'+str(arguments(label,values))],capture_output=True,timeout=90)
        (out/(label+'.log')).write_bytes(p.stdout+p.stderr)
        result['runs'].append({'case':case,'phase':phase,'jar':str(product),'exit_code':p.returncode})
        assert p.returncode==0,(label,'See preserved log')
        lines=[line for line in p.stdout.decode('utf-8').splitlines() if line.startswith('{')]
        assert len(lines)==1 and json.loads(lines[0])['verified'],label
    def rewards(folder):
        with sqlite3.connect((folder/'activities.db').as_uri()+'?mode=ro',uri=True) as db:return db.execute('SELECT * FROM activity_rewards ORDER BY id').fetchall()
    try:
        p=subprocess.run([str(javac),'-J-Xmx96m','-J-XX:ActiveProcessorCount=1','@'+str(arguments('compile',[
            '-encoding','UTF-8','-proc:none','--release','21','-cp',cp(new),'-d',out,source]))],capture_output=True,timeout=90)
        (out/'compile.log').write_bytes(p.stdout+p.stderr);assert p.returncode==0,'Probe compile failed'
        run('recovery','old-write',old);folder=out/'recovery'
        with sqlite3.connect(folder/'activities.db') as db:
            db.execute('CREATE TABLE activity_rewards(id INTEGER PRIMARY KEY,player_uuid TEXT,activity_id TEXT,activity_type TEXT,reputation_amount INT,emoji TEXT,earned_at BIGINT,claimed INT)')
            for n in range(130):db.execute('INSERT INTO activity_rewards VALUES(?,?,?,?,?,?,?,?)',(n+1,'ABCDEFAB-CDEF-ABCD-EFAB-CDEFABCDEFAB','deleted-old-activity','旧聚会',n%10,None,12345,(0,1,None)[n%3]))
        original=rewards(folder);(out/'original-rewards.json').write_text(json.dumps(original,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
        before=digest(folder/'activities.db');run('recovery','read');run('recovery','read');assert digest(folder/'activities.db')==before
        run('recovery','mutate');assert rewards(folder)==original;run('recovery','read')
        result['checks'].append('All 130 SQL fixture rows retain original IDs, UUID spelling, values, equal timestamps and nullable claimed flags across paging, restart, join/start/cancel; no legacy row becomes a payable reward.')
        stale=out/'stale';shutil.copytree(folder,stale);run('stale','stale');expected=list(original);expected[0]=tuple([*expected[0][:4],99,*expected[0][5:]]);assert rewards(stale)==expected
        result['checks'].append('External reward change quarantines the old activity writer and preserves that current authority.')
        cases={'bad-uuid':"UPDATE activity_rewards SET player_uuid='bad' WHERE id=1",'negative-time':'UPDATE activity_rewards SET earned_at=-1 WHERE id=1',
            'fractional-amount':'UPDATE activity_rewards SET reputation_amount=0.5 WHERE id=1','unknown-flag':'UPDATE activity_rewards SET claimed=2 WHERE id=1',
            'null-type':'UPDATE activity_rewards SET activity_type=NULL WHERE id=1','zero-id':'UPDATE activity_rewards SET id=0 WHERE id=1'}
        for case,sql in cases.items():
            replica=out/case;shutil.copytree(folder,replica)
            with sqlite3.connect(replica/'activities.db') as db:db.execute(sql)
            before=digest(replica/'activities.db');run(case,'reject');assert digest(replica/'activities.db')==before
        result['checks'].append('Six damaged reward copies reject recovery without any database byte change.')
        result['status']='VERIFIED'
    except Exception as error:result.update(status='FAILED',error=repr(error));raise
    finally:(out/'result.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(json.dumps({'status':result['status'],'jvms':len(result['runs']),'checks':len(result['checks']),'server_started':False}))
if __name__=='__main__':main()
