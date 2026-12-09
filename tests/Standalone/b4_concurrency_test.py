"""Two independent PHP processes, each with its own SQLite connection; no HTTP runtime."""
import hashlib,json,pathlib,sqlite3,subprocess,sys,tempfile,time,uuid
source=pathlib.Path(sys.argv[1]).resolve(strict=True)
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
before=sha(source)
worker=pathlib.Path(__file__).with_name('b4_race_worker.php')
with tempfile.TemporaryDirectory(prefix='catday_b4_race_') as tmp:
    root=pathlib.Path(tmp); token=uuid.uuid4().hex;(root/'marker').write_text(token)
    inp=sqlite3.connect(source.as_uri()+'?mode=ro',uri=True);out=sqlite3.connect(root/'test.db');inp.backup(out);inp.close();out.close()
    cmd=['php',str(worker)]
    r=subprocess.run(cmd+['setup',tmp,token],capture_output=True,text=True,timeout=30);print(r.stdout.strip());assert r.returncode==0,r.stderr
    procs=[subprocess.Popen(cmd+['worker',tmp,token,slot],stdout=subprocess.PIPE,stderr=subprocess.PIPE,text=True)for slot in ['a','b']]
    try:
        deadline=time.monotonic()+20
        while not all((root/f'ready-{s}').is_file() for s in ['a','b']):
            assert time.monotonic()<deadline and all(p.poll() is None for p in procs),'worker readiness failure';time.sleep(.02)
        ready=[json.loads((root/f'ready-{s}').read_text())for s in ['a','b']]
        assert len({r['pid'] for r in ready})==2 and all(pathlib.Path(r['db']).resolve()==(root/'test.db').resolve() for r in ready) and ready[0]['snapshot']==ready[1]['snapshot']
        print('PASS distinct processes, same verified test DB and snapshot');(root/'go').touch()
        results=[]
        for p in procs:
            stdout,stderr=p.communicate(timeout=25);assert p.returncode==0,stderr;results.append(json.loads(stdout))
        print(json.dumps(results,indent=2));wins=[r for r in results if r['ok']];loss=[r for r in results if not r['ok']]
        assert len(wins)==len(loss)==1 and loss[0]['code']=='EXPORT_ALREADY_DONE'
        with sqlite3.connect(root/'test.db') as db:
            flag,actor,note,at=db.execute('SELECT FlgXuatKho,NguoiXacNhanXuat,GhiChuXuatKho,ThoiGianXuatKho FROM LichSuCat WHERE id=900001').fetchone()
            assert flag==1 and actor==wins[0]['actor'] and note==('race-a' if actor=='b4_qa_wh1' else 'race-b') and at
            assert db.execute('SELECT FlgXuatKho FROM LichSuLayCuon WHERE id=900001').fetchone()[0]==0
            assert db.execute('PRAGMA integrity_check').fetchone()[0]=='ok'
        print('PASS exactly one winner, actor/time/note intact, other history unchanged')
    finally:
        for p in procs:
            if p.poll() is None:p.kill();p.communicate()
assert sha(source)==before
print('PASS source SHA unchanged; CLI service concurrency only (not HTTP or POS)')
