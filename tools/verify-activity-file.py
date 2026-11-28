"""Packaged activity file recovery and damaged-copy rejection, without Minecraft."""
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
    agent=next(p for p in deps if p.name.startswith('mockito-core-'));source=ROOT/'tools/SocialActivityFileProbe.java'
    result={'status':'RUNNING','server_started':False,'old_jar_sha256':digest(old),'new_jar_sha256':digest(new),
            'probe_sha256':digest(source),'runs':[],'checks':[]}
    def arguments(name,values):
        path=out/(name+'.args');path.write_text('\n'.join('"'+str(v).replace('\\','/')+'"' for v in values)+'\n',encoding='utf-8');return path
    def cp(product):return os.pathsep.join(str(p) for p in [product,out,*deps])
    def run(case,phase,product=new):
        label=f'{len(result["runs"])+1}-{case}-{phase}'
        values=['-Xms8m','-Xmx96m','-XX:MaxMetaspaceSize=128m','-Xss512k','-XX:+UseSerialGC',
                '-XX:ActiveProcessorCount=1','-XX:TieredStopAtLevel=1','-Dfile.encoding=UTF-8',
                '-javaagent:'+str(agent),'-cp',cp(product),'dev.starcore.starcore.social.simulation.SocialActivityFileProbe',phase,out/case]
        process=subprocess.run([str(java),'@'+str(arguments(label,values))],capture_output=True,timeout=90)
        (out/(label+'.log')).write_bytes(process.stdout+process.stderr)
        result['runs'].append({'case':case,'phase':phase,'jar':str(product),'exit_code':process.returncode})
        assert process.returncode==0,(label,'See preserved log')
        lines=[line for line in process.stdout.decode('utf-8').splitlines() if line.startswith('{')]
        assert len(lines)==1 and json.loads(lines[0])['verified'],label
    def hashes(folder):return {p.relative_to(folder).as_posix():digest(p) for p in folder.rglob('*') if p.is_file()}
    try:
        process=subprocess.run([str(javac),'-J-Xmx96m','-J-XX:ActiveProcessorCount=1','@'+str(arguments('compile',[
            '-encoding','UTF-8','-proc:none','--release','21','-cp',cp(new),'-d',out,source]))],capture_output=True,timeout=90)
        (out/'compile.log').write_bytes(process.stdout+process.stderr);assert process.returncode==0,'Probe compile failed'
        run('recovery','old-write',old);run('recovery','new-write')
        folder=out/'recovery';before=hashes(folder)
        run('recovery','read');run('recovery','read');assert before==hashes(folder)
        result['checks'].append('Old JAR memory-only activity is not fabricated on recovery; new async writes, all three member sets, metadata and original time survive independent JVMs without rewriting files.')
        run('recovery','cancel');run('recovery','terminal')
        doc=json.loads((folder/'social-simulation/activity-state.json').read_text())
        assert doc['activities'][0]['status']=='CANCELLED'
        assert len(doc['activities'][0]['participants'])==2 and len(doc['activities'][0]['applicants'])==1
        result['checks'].append('Cancellation retains complete terminal evidence and original member collections.')
        for case in ['malformed','future-schema','duplicate-id','duplicate-member','bad-uuid','missing-state','unfinished','bad-marker']:
            replica=out/case;shutil.copytree(folder,replica);path=replica/'social-simulation/activity-state.json'
            data=json.loads(path.read_text())
            if case=='malformed':path.write_text('{')
            elif case=='missing-state':path.unlink()
            elif case=='unfinished':path.with_name(path.name+'.tmp').write_text('retained partial evidence')
            elif case=='bad-marker':path.with_name(path.name+'.created').write_text('invalid marker')
            else:
                if case=='future-schema':data['schema']=2
                elif case=='duplicate-id':data['activities'].append(data['activities'][0])
                elif case=='duplicate-member':data['activities'][0]['participants']*=2
                elif case=='bad-uuid':data['activities'][0]['host']='broken'
                path.write_text(json.dumps(data),encoding='utf-8')
            expected=hashes(replica);run(case,'reject');assert expected==hashes(replica)
        result['checks'].append('Eight invalid checkpoint or recovery-evidence copies reject without changing any file bytes.')
        result['status']='VERIFIED'
    except Exception as error:result.update(status='FAILED',error=repr(error));raise
    finally:(out/'result.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(json.dumps({'status':result['status'],'jvms':len(result['runs']),'checks':len(result['checks']),'server_started':False}))
if __name__=='__main__':main()
