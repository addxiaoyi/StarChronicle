"""Verify actual old/new relationship files and their graph/influence/reward integration without Minecraft."""
from pathlib import Path
import argparse, hashlib, json, os, shutil, subprocess, time, xml.etree.ElementTree as ET
ROOT = Path(__file__).resolve().parents[1]

def digest(path):
    with path.open('rb') as stream: return hashlib.file_digest(stream, 'sha256').hexdigest()

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for key in ('old-jar', 'new-jar', 'java-home', 'test-xml', 'output'): parser.add_argument('--'+key, type=Path, required=True)
    args = parser.parse_args(); out = args.output.resolve(); out.mkdir(parents=True, exist_ok=False)
    old, new = args.old_jar.resolve(), args.new_jar.resolve(); suffix = '.exe' if os.name == 'nt' else ''
    props = ET.parse(args.test_xml).getroot().find('properties')
    captured = next(p.get('value') for p in props if p.get('name') == 'surefire.test.class.path')
    deps = [Path(p) for p in captured.split(os.pathsep) if p.endswith('.jar')]; assert all(p.is_file() for p in deps)
    agent = next(p for p in deps if p.name.startswith('mockito-core-')); source = ROOT/'tools/RelationshipFileProbe.java'
    result = {'status': 'RUNNING', 'server_started': False, 'old_jar_sha256': digest(old), 'new_jar_sha256': digest(new),
              'probe_sha256': digest(source), 'runs': [], 'checks': []}
    def arguments(name, values):
        path = out/(name+'.args'); path.write_text('\n'.join('"'+str(v).replace('\\','/')+'"' for v in values)+'\n', encoding='utf-8'); return path
    def cp(product): return os.pathsep.join(str(p) for p in [product, out, *deps])
    def invocation(case, phase, product):
        label = f'{len(result["runs"])+1}-{case}-{phase}'
        values = ['-Xms8m', '-Xmx96m', '-XX:MaxMetaspaceSize=128m', '-Xss512k', '-XX:+UseSerialGC', '-XX:ActiveProcessorCount=1',
                  '-XX:TieredStopAtLevel=1', '-Dfile.encoding=UTF-8', '-javaagent:'+str(agent), '-cp', cp(product),
                  'dev.starcore.starcore.social.simulation.RelationshipFileProbe', phase, out/case]
        return label, [str(args.java_home/('bin/java'+suffix)), '@'+str(arguments(label, values))]
    def run(case, phase, product=new):
        label, command = invocation(case, phase, product)
        proc = subprocess.run(command, capture_output=True, timeout=90)
        (out/(label+'.log')).write_bytes(proc.stdout+proc.stderr)
        result['runs'].append({'case':case, 'phase':phase, 'jar':str(product), 'exit_code':proc.returncode})
        assert proc.returncode == 0, (label, 'See retained log')
        lines = [line for line in proc.stdout.decode('utf-8').splitlines() if line.startswith('{')]
        assert len(lines) == 1 and json.loads(lines[0])['verified'], label
    def hashes(case):
        return {p.relative_to(out/case).as_posix(): digest(p) for p in (out/case/'social-simulation').rglob('*') if p.is_file()}
    def copy(case): shutil.copytree(out/'current', out/case)
    try:
        compile_result = subprocess.run([str(args.java_home/('bin/javac'+suffix)), '-J-Xmx96m', '-J-XX:ActiveProcessorCount=1',
            '@'+str(arguments('compile', ['-encoding', 'UTF-8', '-proc:none', '--release', '21', '-cp', cp(new), '-d', out, source]))], capture_output=True, timeout=90)
        (out/'compile.log').write_bytes(compile_result.stdout+compile_result.stderr); assert compile_result.returncode == 0, 'Probe compile failed'
        run('legacy-memory', 'old-write', old); assert not (out/'legacy-memory/social-simulation/relationship-state.yml').exists()
        run('legacy-memory', 'empty')
        result['checks'].append('Old binary changes relationships in memory but writes no relationship checkpoint. New binary starts empty; no historical recovery is claimed.')
        run('current', 'write'); before = hashes('current'); run('current', 'read'); run('current', 'read'); assert hashes('current') == before
        result['checks'].append('Canonical graph indexes, applied clamped deltas, exact interaction times and complete Unicode history survive two read-only JVM reopens without rewriting.')
        copy('appended'); original = digest(out/'appended/social-simulation/relationship-state.yml'); run('appended', 'append'); run('appended', 'read-appended')
        assert digest(out/'appended/social-simulation/relationship-state.yml.bak') == (out/'appended/expected-backup.sha256').read_text(encoding='utf-8')
        result['checks'].append('Deletion and recreation preserve all history and monotonic timestamps; the backup retains the immediately preceding deletion checkpoint.')
        copy('decayed'); run('decayed','decay'); before=hashes('decayed'); run('decayed','read-decayed'); run('decayed','read-decayed'); assert hashes('decayed')==before
        result['checks'].append('The actual relationship decay API persists positive-strength changes while retaining last interaction times; two JVM reopens do not repeat decay.')
        copy('stale'); run('stale', 'stale'); run('stale', 'read-stale')
        copy('write-failure'); before = hashes('write-failure'); run('write-failure', 'write-failure'); assert hashes('write-failure') == before; run('write-failure', 'read')
        result['checks'].append('Stale and failed writers remain quarantined; no rejected mutation changes the checkpoint or emits a successful receipt.')
        copy('lock-contention'); before = hashes('lock-contention'); label, command = invocation('lock-contention', 'hold-lock', new)
        with (out/(label+'.log')).open('wb') as log:
            holder = subprocess.Popen(command, stdout=log, stderr=subprocess.STDOUT)
            try:
                deadline = time.monotonic()+30
                while not (out/'lock-contention/lock-ready.txt').exists():
                    assert holder.poll() is None and time.monotonic() < deadline, 'Holder failed before acquiring lock'
                    time.sleep(0.05)
                run('lock-contention', 'reject')
            finally:
                (out/'lock-contention/lock-release.txt').write_text('release', encoding='utf-8')
                code = holder.wait(timeout=10)
                result['runs'].append({'case':'lock-contention','phase':'hold-lock','jar':str(new),'exit_code':code})
                assert code == 0, 'Lock-holder failed'
        assert hashes('lock-contention') == before; run('lock-contention', 'read')
        result['checks'].append('A separate JVM holding the OS write lock blocks recovery; files remain unchanged and a later independent reopen succeeds.')
        copy('downgrade'); before = hashes('downgrade'); run('downgrade', 'old-ignores-new', old); assert hashes('downgrade') == before; run('downgrade', 'read')
        result['checks'].append('Old binary ignores the new file and runs from zero in memory. It does not alter the new checkpoint, but this is not a compatible or safe downgrade.')
        for case in ('missing', 'unfinished', 'backup-unfinished', 'empty', 'schema', 'duplicate', 'balance', 'delta', 'unpaired', 'oversized'):
            copy(case); target = out/case/'social-simulation/relationship-state.yml'; data = target.read_text(encoding='utf-8')
            if case == 'missing': target.unlink()
            elif case in ('unfinished', 'backup-unfinished'): target.with_name(target.name+('.tmp' if case == 'unfinished' else '.bak.tmp')).write_text('interrupted', encoding='utf-8')
            elif case == 'empty': target.write_text('', encoding='utf-8')
            elif case == 'schema': target.write_text(data.replace('schema-version: 1', 'schema-version: 99'), encoding='utf-8')
            elif case == 'duplicate': target.write_text('schema-version: 1\n'+data, encoding='utf-8')
            elif case == 'balance':
                assert 'strength: 90' in data; target.write_text(data.replace('strength: 90', 'strength: 89'), encoding='utf-8')
            elif case == 'delta':
                assert 'delta: 50' in data; target.write_text(data.replace('delta: 50', 'delta: 49'), encoding='utf-8')
            elif case == 'unpaired': target.write_text(data[:data.index('history:')]+'history: []\n', encoding='utf-8')
            else: target.write_bytes(b' '*(16*1024*1024+1))
            before = hashes(case); run(case, 'reject'); assert hashes(case) == before
            result['checks'].append(case+': whole recovery rejects; every retained file stays byte-identical.')
        run('reward', 'reward-write'); before = hashes('reward'); run('reward', 'reward-read'); run('reward', 'reward-read'); assert hashes('reward') == before
        result['checks'].append('Real persisted symmetric relationships feed actual influence propagation and ActivityRewardService; two JVM reopens retain the graph, balances and receipts without duplicate application.')
        result['status'] = 'VERIFIED'
    except Exception as error: result.update(status='FAILED', error=repr(error)); raise
    finally: (out/'result.json').write_text(json.dumps(result, ensure_ascii=False, indent=2)+'\n', encoding='utf-8')
    print(json.dumps({'status':result['status'], 'jvms':len(result['runs']), 'checks':len(result['checks']), 'server_started':False}))
if __name__ == '__main__': main()
