"""Frozen old/new providers, exact original batches, and file/SQLite activity reconciliation."""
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
    assert all(p.is_file() for p in deps);agent=next(p for p in deps if p.name.startswith('mockito-core-'))
    result={'status':'RUNNING','server_started':False,'old_jar_sha256':digest(old),'new_jar_sha256':digest(new),'runs':[],'checks':[]}
    def cp(product):return os.pathsep.join(str(p) for p in [product,out,*deps])
    def argfile(label,values):
        file=out/(label+'.args');file.write_text('\n'.join('"'+str(v).replace('\\','/')+'"' for v in values)+'\n',encoding='utf-8');return '@'+str(file)
    def compile(name,product):
        command=[str(args.java_home/('bin/javac'+suffix)),'-J-Xmx96m','-J-XX:ActiveProcessorCount=1',argfile(name,['-encoding','UTF-8','-proc:none','--release','21','-cp',cp(product),'-d',out,ROOT/'tools'/name])]
        run=subprocess.run(command,capture_output=True,timeout=90);(out/(name+'.compile.log')).write_bytes(run.stdout+run.stderr)
        assert run.returncode==0,'Probe compile failed: '+name
    def run(case,phase,sql,legacy=False,product=None,sql_activity=False):
        product=product or new;label=str(len(result['runs'])+1)+'-'+case+'-'+phase
        values=['-Xms8m','-Xmx96m','-XX:MaxMetaspaceSize=128m','-Xss512k','-XX:+UseSerialGC','-XX:ActiveProcessorCount=1','-XX:TieredStopAtLevel=1','-Dfile.encoding=UTF-8','-javaagent:'+str(agent),'-cp',cp(product),
            'dev.starcore.starcore.social.simulation.'+('InfluenceOperationLegacyProbe' if legacy else 'InfluenceOperationsProbe'),phase,out/case,str(sql).lower(),str(sql_activity).lower()]
        proc=subprocess.run([str(args.java_home/('bin/java'+suffix)),argfile(label,values)],capture_output=True,timeout=90)
        (out/(label+'.log')).write_bytes(proc.stdout+proc.stderr)
        result['runs'].append({'case':case,'phase':phase,'sql_provider':sql,'sql_activity':sql_activity,'jar':str(product),'exit_code':proc.returncode})
        assert proc.returncode==0,(label,'See retained log')
        lines=[line for line in proc.stdout.decode('utf-8').splitlines() if line.startswith('{')]
        assert len(lines)==1 and json.loads(lines[0])['verified'],label
    def hashes(case):return {p.relative_to(out/case).as_posix():digest(p) for p in (out/case).rglob('*') if p.is_file()}
    def rows(case,table):
        with sqlite3.connect(out/case/'influence.db') as c:return c.execute('SELECT * FROM '+table+' ORDER BY 1').fetchall()
    def mutate(case,sql):
        with sqlite3.connect(out/case/'influence.db') as c:c.execute(sql)
    try:
        compile('InfluenceOperationLegacyProbe.java',old);compile('InfluenceOperationsProbe.java',new)
        for sql in (False,True):
            mode='sql' if sql else 'file';legacy=mode+'-legacy';current=mode+'-current'
            run(legacy,'write',sql,True,old);before=hashes(legacy)
            original=rows(legacy,'influence_sources') if sql else None
            run(legacy,'legacy-read',sql)
            if sql:assert rows(legacy,'influence_sources')==original
            else:assert hashes(legacy)==before
            shutil.copytree(out/legacy,out/current);run(current,'write',sql)
            if sql:assert rows(current,'influence_sources')[:2]==original
            # File probes independently compare every original parsed history field.
            before=hashes(current);run(current,'read',sql);run(current,'read',sql);run(current,'conflict',sql);assert hashes(current)==before
            result['checks'].append(mode+': original source rows/file batches retained; exact complete operation batch and original time recovered through two restarts and conflicts with byte-identical repeat queries; changed graph is never read on retry.')
            downgrade=mode+'-downgrade';shutil.copytree(out/current,out/downgrade);before=hashes(downgrade)
            if sql:
                operation=rows(downgrade,'influence_operations');changes=rows(downgrade,'influence_operation_changes');run(downgrade,'append',sql,True,old)
                assert rows(downgrade,'influence_operations')==operation and rows(downgrade,'influence_operation_changes')==changes
                run(downgrade,'read-after-old',sql)
                result['checks'].append('Old SQL binary can still make unkeyed changes, while keyed evidence survives; this is not a safe downgrade or old keyed-call guarantee.')
            else:
                run(downgrade,'reject',sql,True,old);assert hashes(downgrade)==before;run(downgrade,'read',sql)
                result['checks'].append('Old file binary rejects v2 without rewriting evidence; new binary still restores the original operation.')
            stale=mode+'-stale';shutil.copytree(out/current,out/stale);run(stale,'stale',sql);run(stale,'read-after-old',sql)
            result['checks'].append(mode+': stale cached writer is rejected and the winning ordinary change and original operation remain intact.')
            faults=('source','count','origin','orphan') if sql else ('missing-batch','duplicate-reference')
            for fault in faults:
                case=mode+'-bad-'+fault;shutil.copytree(out/current,out/case)
                if sql:
                    statement={'source':'UPDATE influence_operations SET source_id=999','count':"DELETE FROM influence_operation_changes WHERE player_id='00000000-0000-0000-0000-000000000002'",'origin':"UPDATE influence_operation_changes SET after_value=38 WHERE player_id='00000000-0000-0000-0000-000000000001'",'orphan':"INSERT INTO influence_operation_changes VALUES('00000000-0000-0000-0000-000000000099','00000000-0000-0000-0000-000000000001',0,1)"}[fault]
                    mutate(case,statement)
                else:
                    path=out/case/'social-simulation/influence-state.yml';text=path.read_text(encoding='utf-8');prefix,operations=text.split('operations:',1)
                    stamp=(out/case/'receipt-time.txt').read_text(encoding='utf-8')
                    if fault=='missing-batch':operations=operations.replace(stamp,'1')
                    else:
                        # A second operation assigned to the same original batch is ambiguous.
                        operations+='  00000000-0000-0000-0000-000000000099: '+stamp+'\n'
                    path.write_text(prefix+'operations:'+operations,encoding='utf-8')
                before=hashes(case);run(case,'reject',sql);assert hashes(case)==before
                result['checks'].append(case+': invalid/incomplete receipt rejects whole authority without rewrite.')
            for sql_activity in (False,True):
                reward=mode+'-reward-'+('sql' if sql_activity else 'file')
                run(reward,'reward-write',sql,sql_activity=sql_activity)
                provider_hash=digest(out/reward/('influence.db' if sql else 'social-simulation/influence-state.yml'))
                run(reward,'reward-reconcile',sql,sql_activity=sql_activity);before=hashes(reward)
                run(reward,'reward-read',sql,sql_activity=sql_activity);run(reward,'reward-read',sql,sql_activity=sql_activity)
                assert hashes(reward)==before and digest(out/reward/('influence.db' if sql else 'social-simulation/influence-state.yml'))==provider_hash
                result['checks'].append(reward+': actual provider commits complete propagation then loses reply; independent process reconciles exact receipt into activity ledger; two more restarts and repeat claims preserve all bytes and never propagate again.')
        result['status']='VERIFIED'
    except Exception as error:result.update(status='FAILED',error=repr(error));raise
    finally:(out/'result.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(json.dumps({'status':result['status'],'jvms':len(result['runs']),'checks':len(result['checks']),'server_started':False}))
if __name__=='__main__':main()
