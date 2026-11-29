"""Verify file/SQLite provider reconciliation into a real SQLite activity ledger."""
from pathlib import Path
import argparse, hashlib, json, os, subprocess, xml.etree.ElementTree as ET

def digest(path):
    with path.open('rb') as stream:return hashlib.file_digest(stream,'sha256').hexdigest()

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    for key in ('jar','java-home','test-xml','output'):parser.add_argument('--'+key,type=Path,required=True)
    args=parser.parse_args();out=args.output.resolve();out.mkdir(parents=True,exist_ok=False)
    product=args.jar.resolve();suffix='.exe' if os.name=='nt' else ''
    props=ET.parse(args.test_xml).getroot().find('properties')
    deps=[Path(p) for p in next(p.get('value') for p in props if p.get('name')=='surefire.test.class.path').split(os.pathsep) if p.endswith('.jar')]
    assert all(p.is_file() for p in deps)
    agent=next(p for p in deps if p.name.startswith('mockito-core-'))
    cp=os.pathsep.join(str(p) for p in [product,out,*deps])
    result={'status':'RUNNING','server_started':False,'jar_sha256':digest(product),'activity_storage':'SQLite','runs':[],'checks':[]}
    def execute(label,values,compiler=False):
        argfile=out/(label+'.args');argfile.write_text('\n'.join('"'+str(v).replace('\\','/')+'"' for v in values)+'\n',encoding='utf-8')
        command=[str(args.java_home/('bin/'+('javac' if compiler else 'java')+suffix))]
        if compiler:command+=['-J-Xmx96m','-J-XX:ActiveProcessorCount=1']
        proc=subprocess.run([*command,'@'+str(argfile)],capture_output=True,timeout=90)
        (out/(label+'.log')).write_bytes(proc.stdout+proc.stderr)
        assert proc.returncode==0,(label,'see retained log')
        if not compiler:assert any(json.loads(line)['verified'] for line in proc.stdout.decode('utf-8').splitlines() if line.startswith('{'))
    def hashes(root):return {p.relative_to(root).as_posix():digest(p) for p in root.rglob('*') if p.is_file()}
    try:
        source=Path(__file__).with_name('ReputationSqlActivityProbe.java')
        execute('compile',['-encoding','UTF-8','-proc:none','--release','21','-cp',cp,'-d',out,source],True)
        for sql in (False,True):
            mode='sql' if sql else 'file';folder=out/mode
            for phase in ('write','reconcile','read','read'):
                label=str(len(result['runs'])+1)+'-'+mode+'-'+phase
                execute(label,['-Xms8m','-Xmx96m','-XX:MaxMetaspaceSize=128m','-Xss512k','-XX:+UseSerialGC','-XX:ActiveProcessorCount=1','-XX:TieredStopAtLevel=1','-Dfile.encoding=UTF-8','-javaagent:'+str(agent),'-cp',cp,'dev.starcore.starcore.social.simulation.ReputationSqlActivityProbe',phase,folder,str(sql).lower()])
                result['runs'].append({'provider_storage':mode,'activity_storage':'SQLite','phase':phase,'exit_code':0})
                if phase=='write':provider_hash=digest(folder/('reputation.db' if sql else 'social-simulation/reputation-state.yml'))
                if phase=='reconcile':settled=hashes(folder)
                if phase=='read':assert hashes(folder)==settled,'Read or repeat changed settled SQL evidence'
                assert digest(folder/('reputation.db' if sql else 'social-simulation/reputation-state.yml'))==provider_hash
            result['checks'].append(mode+': commit and lost acknowledgement; independent SQL ledger reconciliation; two restarts and repeated claim/reconcile preserve all settled bytes, exact single provider history.')
        result['status']='VERIFIED'
    except Exception as error:result.update(status='FAILED',error=repr(error));raise
    finally:(out/'result.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(json.dumps({'status':result['status'],'jvms':len(result['runs']),'checks':len(result['checks']),'server_started':False}))

if __name__=='__main__':main()
