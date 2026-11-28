"""Frozen old/current JAR lifecycle and SQLite recovery checks without Minecraft."""
from pathlib import Path
import argparse,hashlib,json,os,sqlite3,subprocess,xml.etree.ElementTree as ET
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
    agent=next(p for p in deps if p.name.startswith('mockito-core-'));source=ROOT/'tools/SocialActivityLifecycleProbe.java'
    result={'status':'RUNNING','server_started':False,'old_jar_sha256':digest(old),'new_jar_sha256':digest(new),'probe_sha256':digest(source),'runs':[],'checks':[]}
    def argfile(name,values):
        path=out/(name+'.args');path.write_text('\n'.join('"'+str(v).replace('\\','/')+'"' for v in values)+'\n',encoding='utf-8');return path
    def cp(product):return os.pathsep.join(str(p) for p in [product,out,*deps])
    def run(phase,product=new):
        values=['-Xms8m','-Xmx96m','-XX:MaxMetaspaceSize=128m','-Xss512k','-XX:+UseSerialGC','-XX:ActiveProcessorCount=1','-XX:TieredStopAtLevel=1','-Dfile.encoding=UTF-8','-javaagent:'+str(agent),'-cp',cp(product),'SocialActivityLifecycleProbe',phase,out/'replica']
        process=subprocess.run([str(java),'@'+str(argfile(phase,values))],capture_output=True,timeout=90)
        (out/(phase+'.log')).write_bytes(process.stdout+process.stderr)
        result['runs'].append({'phase':phase,'jar':str(product),'exit_code':process.returncode})
        assert process.returncode==0,(phase,'See preserved log')
        lines=[line for line in process.stdout.decode('utf-8').splitlines() if line.startswith('{')]
        assert len(lines)==1 and json.loads(lines[0])['verified'],phase
    def rows():
        with sqlite3.connect((out/'replica/activities.db').as_uri()+'?mode=ro',uri=True) as db:
            return {table:db.execute('SELECT * FROM '+table+' ORDER BY id').fetchall() for table in ('social_activities','social_activity_participants')}
    try:
        process=subprocess.run([str(javac),'-J-Xmx96m','-J-XX:ActiveProcessorCount=1','@'+str(argfile('compile',['-encoding','UTF-8','-proc:none','--release','21','-cp',cp(new),'-d',out,source]))],capture_output=True,timeout=90)
        (out/'compile.log').write_bytes(process.stdout+process.stderr);assert process.returncode==0,'Probe compile failed'
        run('old-write',old);before=rows();(out/'original-rows.json').write_text(json.dumps(before,indent=2)+'\n')
        run('read');assert rows()==before
        run('queued');assert rows()==before
        run('committed');after=rows()
        for table,records in before.items():assert all(row in after[table] for row in records),table
        assert len(after['social_activities'])==3 and len(after['social_activity_participants'])==4
        run('reopen');assert rows()==after
        result['checks']=['Actual old JAR wrote both activities and original membership rows; current read/queued cancellation left every old field, row id and joined_at unchanged.',
            'Closed queued supplier never wrote SQL or published a late acknowledgement; reinitialization of the retired instance rejected.',
            'Admitted SQL commit with delayed reply remains present, retirement explicitly reports possible commit, and a separate JVM recovers exactly that original row.']
        result['status']='VERIFIED'
    except Exception as failure:result.update(status='FAILED',error=repr(failure));raise
    finally:(out/'result.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(json.dumps({'status':result['status'],'jvms':len(result['runs']),'checks':len(result['checks']),'server_started':False}))
if __name__=='__main__':main()
