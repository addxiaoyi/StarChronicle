"""Verify read-only reward investigation against existing frozen ledger replicas, without Minecraft."""
from pathlib import Path
import argparse,hashlib,json,os,shutil,subprocess,xml.etree.ElementTree as ET
ROOT=Path(__file__).resolve().parents[1]
def digest(path):
    with path.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def main():
    p=argparse.ArgumentParser(description=__doc__)
    for key in ('new-jar','source-replicas','java-home','test-xml','output'):p.add_argument('--'+key,type=Path,required=True)
    args=p.parse_args();out=args.output.resolve();out.mkdir(parents=True,exist_ok=False)
    prior=json.loads((args.source_replicas/'result.json').read_text(encoding='utf-8'));assert prior['status']=='VERIFIED'
    props=ET.parse(args.test_xml).getroot().find('properties');captured=next(p.get('value') for p in props if p.get('name')=='surefire.test.class.path')
    deps=[Path(p) for p in captured.split(os.pathsep) if p.endswith('.jar')];assert all(p.is_file() for p in deps)
    agent=next(p for p in deps if p.name.startswith('mockito-core-'));source=ROOT/'tools/ActivityRewardAuditProbe.java'
    cp=os.pathsep.join(str(p) for p in [args.new_jar.resolve(),out,*deps]);exe='.exe' if os.name=='nt' else ''
    result={'status':'RUNNING','server_started':False,'new_jar_sha256':digest(args.new_jar),'source_jar_sha256':prior['new_jar_sha256'],
        'source_result_sha256':digest(args.source_replicas/'result.json'),'probe_sha256':digest(source),'runs':[],'checks':[]}
    def arguments(name,values):
        path=out/(name+'.args');path.write_text('\n'.join('"'+str(v).replace('\\','/')+'"' for v in values)+'\n',encoding='utf-8');return path
    def hashes(folder):return {p.relative_to(folder).as_posix():digest(p) for p in folder.rglob('*') if p.is_file()}
    try:
        c=subprocess.run([str(args.java_home/('bin/javac'+exe)),'-J-Xmx96m','-J-XX:ActiveProcessorCount=1','@'+str(arguments('compile',[
            '-encoding','UTF-8','-proc:none','--release','21','-cp',cp,'-d',out,source]))],capture_output=True,timeout=90)
        (out/'compile.log').write_bytes(c.stdout+c.stderr);assert c.returncode==0,'Compile failed'
        for mode in ('file','sqlite'):
            copy=out/mode;shutil.copytree(args.source_replicas/mode,copy);before=hashes(copy)
            for iteration in range(2):
                label=mode+'-'+str(iteration+1)
                values=['-Xms8m','-Xmx96m','-XX:MaxMetaspaceSize=128m','-XX:+UseSerialGC','-XX:ActiveProcessorCount=1',
                    '-XX:TieredStopAtLevel=1','-Dfile.encoding=UTF-8','-javaagent:'+str(agent),'-cp',cp,
                    'dev.starcore.starcore.social.simulation.ActivityRewardAuditProbe',mode,copy]
                r=subprocess.run([str(args.java_home/('bin/java'+exe)),'@'+str(arguments(label,values))],capture_output=True,timeout=90)
                (out/(label+'.log')).write_bytes(r.stdout+r.stderr);result['runs'].append({'case':label,'exit_code':r.returncode})
                assert r.returncode==0,(label,'See retained log')
                lines=[line for line in r.stdout.decode('utf-8').splitlines() if line.startswith('{')];assert len(lines)==1 and json.loads(lines[0])['verified']
                assert hashes(copy)==before,'Read-only audit changed retained files'
            result['checks'].append(mode+': pending cursor and per-player history read from retained prior-JAR data in two JVMs; all file hashes unchanged; no reward provider constructed.')
        result['status']='VERIFIED'
    except Exception as error:result.update(status='FAILED',error=repr(error));raise
    finally:(out/'result.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(json.dumps({'status':result['status'],'jvms':len(result['runs']),'checks':len(result['checks']),'server_started':False}))
if __name__=='__main__':main()
