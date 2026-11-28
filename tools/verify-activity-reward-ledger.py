"""Verify frozen activity reward ledger products in independent JVMs without Minecraft."""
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
    agent=next(p for p in deps if p.name.startswith('mockito-core-'));source=ROOT/'tools/ActivityRewardLedgerProbe.java'
    result={'status':'RUNNING','server_started':False,'old_jar_sha256':digest(old),'new_jar_sha256':digest(new),
        'probe_sha256':digest(source),'runs':[],'checks':[]}
    def arguments(name,values):
        path=out/(name+'.args');path.write_text('\n'.join('"'+str(v).replace('\\','/')+'"' for v in values)+'\n',encoding='utf-8');return path
    def cp(product):return os.pathsep.join(str(p) for p in [product,out,*deps])
    def run(case,phase,mode,product=new):
        label=f'{len(result["runs"])+1}-{case}-{phase}'
        values=['-Xms8m','-Xmx96m','-XX:MaxMetaspaceSize=128m','-Xss512k','-XX:+UseSerialGC',
            '-XX:ActiveProcessorCount=1','-XX:TieredStopAtLevel=1','-Dfile.encoding=UTF-8','-javaagent:'+str(agent),
            '-cp',cp(product),'dev.starcore.starcore.social.simulation.ActivityRewardLedgerProbe',phase,mode,out/case]
        p=subprocess.run([str(java),'@'+str(arguments(label,values))],capture_output=True,timeout=90)
        (out/(label+'.log')).write_bytes(p.stdout+p.stderr)
        result['runs'].append({'case':case,'phase':phase,'mode':mode,'jar':str(product),'exit_code':p.returncode})
        assert p.returncode==0,(label,'See preserved log')
        lines=[line for line in p.stdout.decode('utf-8').splitlines() if line.startswith('{')]
        assert len(lines)==1 and json.loads(lines[0])['verified'],label
    try:
        p=subprocess.run([str(javac),'-J-Xmx96m','-J-XX:ActiveProcessorCount=1','@'+str(arguments('compile',[
            '-encoding','UTF-8','-proc:none','--release','21','-cp',cp(new),'-d',out,source]))],capture_output=True,timeout=90)
        (out/'compile.log').write_bytes(p.stdout+p.stderr);assert p.returncode==0,'Probe compile failed'
        for mode in ('file','sqlite'):
            run(mode,'old-write',mode,old);run(mode,'write',mode)
            authority=out/mode/('activities.db' if mode=='sqlite' else 'social-simulation/activity-state.json')
            before=digest(authority);run(mode,'read',mode);run(mode,'read',mode);run(mode,'reject',mode,old);assert before==digest(authority)
            result['checks'].append(mode+': old completion upgraded; original claim/provider confirmations persist across two read-only restarts; neither confirmed nor interrupted dispatch is replayed.')
            bad=out/(mode+'-bad');shutil.copytree(out/mode,bad)
            target=bad/authority.relative_to(out/mode)
            if mode=='sqlite':
                with sqlite3.connect(target) as db:
                    metadata=json.loads(db.execute('SELECT metadata FROM social_activities WHERE id=?',((bad/'activity.txt').read_text(),)).fetchone()[0])
                    metadata['starcore_reward_claims']['version']=99
                    db.execute('UPDATE social_activities SET metadata=? WHERE id=?',(json.dumps(metadata),(bad/'activity.txt').read_text()))
            else:
                data=json.loads(target.read_text(encoding='utf-8'))
                data['activities'][0]['metadata']['starcore_reward_claims']['version']=99
                target.write_text(json.dumps(data),encoding='utf-8')
            before=digest(target);run(mode+'-bad','reject',mode);assert digest(target)==before
            result['checks'].append(mode+': malformed reward ledger rejects recovery without changing authority bytes.')
        result['status']='VERIFIED'
    except Exception as error:result.update(status='FAILED',error=repr(error));raise
    finally:(out/'result.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(json.dumps({'status':result['status'],'jvms':len(result['runs']),'checks':len(result['checks']),'server_started':False}))
if __name__=='__main__':main()
