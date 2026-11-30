"""Verify complete legacy reward-file recovery with frozen JARs in separate JVMs, without Minecraft."""
from pathlib import Path
import argparse,hashlib,json,os,shutil,subprocess,xml.etree.ElementTree as ET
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
    agent=next(p for p in deps if p.name.startswith('mockito-core-'));source=ROOT/'tools/ActivityRewardStateProbe.java'
    result={'status':'RUNNING','server_started':False,'old_jar_sha256':digest(old),'new_jar_sha256':digest(new),
        'probe_sha256':digest(source),'runs':[],'checks':[]}
    def arguments(name,values):
        path=out/(name+'.args');path.write_text('\n'.join('"'+str(v).replace('\\','/')+'"' for v in values)+'\n',encoding='utf-8');return path
    def cp(product):return os.pathsep.join(str(p) for p in [product,out,*deps])
    def run(case,phase,product=new):
        label=f'{len(result["runs"])+1}-{case}-{phase}'
        values=['-Xms8m','-Xmx96m','-XX:MaxMetaspaceSize=128m','-Xss512k','-XX:+UseSerialGC',
            '-XX:ActiveProcessorCount=1','-XX:TieredStopAtLevel=1','-Dfile.encoding=UTF-8','-javaagent:'+str(agent),
            '-cp',cp(product),'dev.starcore.starcore.social.simulation.ActivityRewardStateProbe',phase,out/case]
        p=subprocess.run([str(java),'@'+str(arguments(label,values))],capture_output=True,timeout=90)
        (out/(label+'.log')).write_bytes(p.stdout+p.stderr)
        result['runs'].append({'case':case,'phase':phase,'jar':str(product),'exit_code':p.returncode})
        assert p.returncode==0,(label,'See preserved log')
        lines=[line for line in p.stdout.decode('utf-8').splitlines() if line.startswith('{')]
        assert len(lines)==1 and json.loads(lines[0])['verified'],label
    def hashes(case):
        return {p.relative_to(out/case).as_posix():digest(p) for p in (out/case/'social-simulation').rglob('*') if p.is_file()}
    try:
        p=subprocess.run([str(javac),'-J-Xmx96m','-J-XX:ActiveProcessorCount=1','@'+str(arguments('compile',[
            '-encoding','UTF-8','-proc:none','--release','21','-cp',cp(new),'-d',out,source]))],capture_output=True,timeout=90)
        (out/'compile.log').write_bytes(p.stdout+p.stderr);assert p.returncode==0,'Probe compile failed'
        run('legacy','old-write',old);before=hashes('legacy');run('legacy','write');after=hashes('legacy')
        for name,sha in before.items():assert after[name]==sha
        for name,sha in before.items():
            legacy=out/'legacy'/name
            assert digest(legacy.with_name(legacy.name+'.legacy-'+sha+'.bak'))==sha
        run('legacy','read');run('legacy','read');assert hashes('legacy')==after
        result['checks'].append('Actual old service serializer migrated; original bytes and backups retained; all partial entry points load one complete state; two read-only JVM reopens preserve original history without generating reward claims.')
        shutil.copytree(out/'legacy',out/'stale');run('stale','stale');run('stale','read')
        result['checks'].append('Concurrent loaded writer cannot replace the newer multiplier; separate-JVM recovery reads the committed value.')
        shutil.copytree(out/'legacy',out/'downgrade');run('downgrade','old-rewrite',old);before=hashes('downgrade')
        run('downgrade','reject');assert before==hashes('downgrade')
        result['checks'].append('Old binary is not schema-gated for legacy YAML and can rewrite original sources; the new binary detects this and refuses recovery. This is not safe downgrade support.')
        for case in ('missing','unfinished','bad-history','bad-schema','bad-legacy'):
            shutil.copytree(out/'legacy',out/case);target=out/case/'social-simulation/activity-reward-state.yml'
            if case=='missing':target.unlink()
            elif case=='unfinished':target.with_name(target.name+'.tmp').write_text('partial',encoding='utf-8')
            elif case=='bad-history':
                text=target.read_text(encoding='utf-8');assert 'amount: 123' in text
                target.write_text(text.replace('amount: 123','amount: 0.5'),encoding='utf-8')
            elif case=='bad-schema':
                text=target.read_text(encoding='utf-8');assert 'schema-version: 1' in text
                target.write_text(text.replace('schema-version: 1','schema-version: 99'),encoding='utf-8')
            else:(target.parent/'reward_history.yml').write_text('players: [bad]\n',encoding='utf-8')
            before=hashes(case);run(case,'reject');assert before==hashes(case)
            result['checks'].append(case+': whole recovery and subsequent save reject; all retained bytes unchanged.')
        result['status']='VERIFIED'
    except Exception as error:result.update(status='FAILED',error=repr(error));raise
    finally:(out/'result.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(json.dumps({'status':result['status'],'jvms':len(result['runs']),'checks':len(result['checks']),'server_started':False}))
if __name__=='__main__':main()
