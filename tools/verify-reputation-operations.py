"""Verify operation receipts, old-data preservation, and consumer reconciliation in independent JVMs."""
from pathlib import Path
import argparse, hashlib, json, os, shutil, sqlite3, subprocess, xml.etree.ElementTree as ET
ROOT=Path(__file__).resolve().parents[1]
def digest(path):
    with path.open('rb') as stream:return hashlib.file_digest(stream,'sha256').hexdigest()
def main():
    parser=argparse.ArgumentParser(description=__doc__)
    for key in ('old-jar','new-jar','java-home','test-xml','output'):parser.add_argument('--'+key,type=Path,required=True)
    args=parser.parse_args();out=args.output.resolve();out.mkdir(parents=True,exist_ok=False)
    old,new=args.old_jar.resolve(),args.new_jar.resolve();suffix='.exe' if os.name=='nt' else ''
    props=ET.parse(args.test_xml).getroot().find('properties')
    deps=[Path(p) for p in next(p.get('value') for p in props if p.get('name')=='surefire.test.class.path').split(os.pathsep) if p.endswith('.jar')]
    assert all(p.is_file() for p in deps)
    agent=next(p for p in deps if p.name.startswith('mockito-core-'))
    result={'status':'RUNNING','server_started':False,'old_jar_sha256':digest(old),'new_jar_sha256':digest(new),'runs':[],'checks':[]}
    def cp(product):return os.pathsep.join(str(p) for p in [product,out,*deps])
    def argfile(label,values):
        file=out/(label+'.args');file.write_text('\n'.join('"'+str(v).replace('\\','/')+'"' for v in values)+'\n',encoding='utf-8');return '@'+str(file)
    def compile(name,product):
        source=ROOT/'tools'/name
        values=['-encoding','UTF-8','-proc:none','--release','21','-cp',cp(product),'-d',out,source]
        command=[str(args.java_home/('bin/javac'+suffix)),'-J-Xmx96m','-J-XX:ActiveProcessorCount=1',argfile(name,values)]
        run=subprocess.run(command,capture_output=True,timeout=90);(out/(name+'.compile.log')).write_bytes(run.stdout+run.stderr)
        assert run.returncode==0,'Probe compile failed: '+name
    def run(case,phase,sql,legacy=False,product=None):
        product=product or new;label=str(len(result['runs'])+1)+'-'+case+'-'+phase
        values=['-Xms8m','-Xmx96m','-XX:MaxMetaspaceSize=128m','-Xss512k','-XX:+UseSerialGC','-XX:ActiveProcessorCount=1','-XX:TieredStopAtLevel=1','-Dfile.encoding=UTF-8','-javaagent:'+str(agent),'-cp',cp(product),
            'dev.starcore.starcore.social.simulation.'+('ReputationOperationLegacyProbe' if legacy else 'ReputationOperationsProbe'),phase,out/case,str(sql).lower()]
        command=[str(args.java_home/('bin/java'+suffix)),argfile(label,values)]
        proc=subprocess.run(command,capture_output=True,timeout=90);(out/(label+'.log')).write_bytes(proc.stdout+proc.stderr)
        result['runs'].append({'case':case,'phase':phase,'sql':sql,'jar':str(product),'exit_code':proc.returncode})
        assert proc.returncode==0,(label,'See retained log')
        lines=[line for line in proc.stdout.decode('utf-8').splitlines() if line.startswith('{')]
        assert len(lines)==1 and json.loads(lines[0])['verified'],label
    def hashes(case):
        return {p.relative_to(out/case).as_posix():digest(p) for p in (out/case).rglob('*') if p.is_file()}
    def sqlrows(case,table):
        with sqlite3.connect(out/case/'reputation.db') as connection:return connection.execute('SELECT * FROM '+table+' ORDER BY 1').fetchall()
    def mutate(case,sql):
        with sqlite3.connect(out/case/'reputation.db') as connection:connection.execute(sql)
    try:
        compile('ReputationOperationLegacyProbe.java',old);compile('ReputationOperationsProbe.java',new)
        for sql in (False,True):
            mode='sql' if sql else 'file';legacy=mode+'-legacy';current=mode+'-current'
            run(legacy,'write',sql,True,old);before=hashes(legacy)
            old_history=sqlrows(legacy,'reputation_history') if sql else None
            run(legacy,'legacy-read',sql)
            if not sql:assert hashes(legacy)==before
            else:assert sqlrows(legacy,'reputation_history')==old_history
            shutil.copytree(out/legacy,out/current);run(current,'write',sql)
            if sql:assert sqlrows(current,'reputation_history')[:2]==old_history
            before=hashes(current);run(current,'read',sql);run(current,'read',sql);run(current,'conflict',sql)
            assert hashes(current)==before,'Repeated operation or query changed persisted bytes'
            result['checks'].append(mode+': old balances/history retained; new receipt and actual delta survive two JVM reopens and conflicting requests, with byte-identical repeat queries and no duplicate application.')
            downgrade=mode+'-downgrade';shutil.copytree(out/current,out/downgrade);before=hashes(downgrade)
            if not sql:
                run(downgrade,'reject',False,True,old);assert hashes(downgrade)==before;run(downgrade,'read',False)
                result['checks'].append('Old file reader rejects operation schema 2 without changing any file; new reader still restores the original receipt.')
            else:
                operations=sqlrows(downgrade,'reputation_operations');run(downgrade,'append',True,True,old)
                assert sqlrows(downgrade,'reputation_operations')==operations;run(downgrade,'read-after-old',True)
                result['checks'].append('Old SQL binary ignores operation capability and can make ordinary changes; new reader retains and recognizes the original receipt. This is not a keyed-call or downgrade guarantee.')
            for fault in ('amount','history','player'):
                case=mode+'-bad-'+fault;shutil.copytree(out/current,out/case)
                if sql:
                    assignment={'amount':'requested_amount=11','history':'history_id=999','player':"player_id='00000000-0000-0000-0000-000000000002'"}[fault]
                    mutate(case,'UPDATE reputation_operations SET '+assignment)
                else:
                    path=out/case/'social-simulation/reputation-state.yml';data=path.read_text(encoding='utf-8');prefix,ops=data.split('operations:',1)
                    if fault=='amount':assert 'requested-amount: 10' in ops;ops=ops.replace('requested-amount: 10','requested-amount: 11')
                    elif fault=='player':ops=ops.replace('00000000-0000-0000-0000-000000000001','00000000-0000-0000-0000-000000000002')
                    else:
                        timestamp=(out/case/'receipt-time.txt').read_text(encoding='utf-8');assert 'timestamp: '+timestamp in ops;ops=ops.replace('timestamp: '+timestamp,'timestamp: 1')
                    path.write_text(prefix+'operations:'+ops,encoding='utf-8')
                before=hashes(case);run(case,'reject',sql);assert hashes(case)==before
                result['checks'].append(case+': invalid receipt rejects complete recovery without rewriting retained evidence.')
            reward=mode+'-reward';run(reward,'reward-write',sql)
            provider_before=digest(out/reward/('reputation.db' if sql else 'social-simulation/reputation-state.yml'))
            run(reward,'reward-reconcile',sql);before=hashes(reward);run(reward,'reward-read',sql);run(reward,'reward-read',sql)
            assert hashes(reward)==before
            assert digest(out/reward/('reputation.db' if sql else 'social-simulation/reputation-state.yml'))==provider_before
            result['checks'].append(mode+': actual provider commits and loses acknowledgement; another JVM independently confirms the exact operation, persists reconciliation, and two further JVMs never apply again.')
        result['status']='VERIFIED'
    except Exception as error:result.update(status='FAILED',error=repr(error));raise
    finally:(out/'result.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(json.dumps({'status':result['status'],'jvms':len(result['runs']),'checks':len(result['checks']),'server_started':False}))
if __name__=='__main__':main()
