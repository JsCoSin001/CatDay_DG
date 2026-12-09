"""Read-only input; writes a disposable copy. No production migrations."""
import hashlib, pathlib, sqlite3, sys, tempfile
root=pathlib.Path(__file__).resolve().parents[2]
source=pathlib.Path(sys.argv[1]).resolve(strict=True)
def sha(p):
    h=hashlib.sha256()
    with p.open('rb') as f:
        for b in iter(lambda:f.read(1024*1024),b''): h.update(b)
    return h.hexdigest()
before=sha(source)
fields=['FlgXuatKho','NguoiXacNhanXuat','ThoiGianXuatKho','GhiChuXuatKho']
tables=['LichSuCat','LichSuLayCuon']
checks=0
def ok(c,name):
    global checks
    assert c,name
    checks+=1;print('PASS',name)
with tempfile.TemporaryDirectory(prefix='catday_b4_schema_') as tmp:
    s=sqlite3.connect(source.as_uri()+'?mode=ro',uri=True)
    d=sqlite3.connect(str(pathlib.Path(tmp)/'test.db'));s.backup(d);s.close()
    d.execute('PRAGMA foreign_keys=ON')
    old_columns={t:[r[1] for r in d.execute('pragma table_info('+t+')')] for t in tables}
    ok(all(not set(fields).intersection(cols) for cols in old_columns.values()),'baseline has no B4 columns')
    original={t:d.execute('SELECT * FROM '+t+' ORDER BY id').fetchall() for t in tables}
    schema_objects=d.execute("SELECT type,name,sql FROM sqlite_master WHERE type IN ('index','trigger') ORDER BY name").fetchall()
    sequences=d.execute('SELECT * FROM sqlite_sequence ORDER BY name').fetchall()
    fks={t:d.execute('pragma foreign_key_list('+t+')').fetchall() for t in tables}
    sql=(root/'database/sql/Migration_B4_20261208.sql').read_text()
    d.executescript(sql)
    for t in tables:
        info=d.execute('pragma table_info('+t+')').fetchall()
        ok([r[1] for r in info]==old_columns[t]+fields,t+' exact four columns')
        ok([r[2] for r in info[-4:]]==['INTEGER','TEXT','TEXT','TEXT'],t+' types')
        ok(info[-4][3:5]==(1,'0'),t+' default NOT NULL')
        cols=','.join('"'+n+'"' for n in old_columns[t])
        ok(d.execute('SELECT '+cols+' FROM '+t+' ORDER BY id').fetchall()==original[t],t+' historical rows unchanged')
        ok(d.execute('SELECT count(*) FROM '+t+' WHERE FlgXuatKho<>0 OR NguoiXacNhanXuat IS NOT NULL OR ThoiGianXuatKho IS NOT NULL OR GhiChuXuatKho IS NOT NULL').fetchone()[0]==0,t+' defaults')
        ok(d.execute('pragma foreign_key_list('+t+')').fetchall()==fks[t],t+' FKs unchanged')
    ok(d.execute("SELECT type,name,sql FROM sqlite_master WHERE type IN ('index','trigger') ORDER BY name").fetchall()==schema_objects,'indexes and triggers unchanged')
    ok(d.execute('SELECT * FROM sqlite_sequence ORDER BY name').fetchall()==sequences,'sequences unchanged')
    for sql in ['FlgXuatKho=2','FlgXuatKho=-1','FlgXuatKho=NULL','FlgXuatKho=1','GhiChuXuatKho=\'bad\'']:
        if not original['LichSuCat']:continue
        try:d.execute('UPDATE LichSuCat SET '+sql+' WHERE id=(SELECT min(id) FROM LichSuCat)')
        except sqlite3.IntegrityError:ok(True,'reject '+sql)
        else:raise AssertionError('accepted '+sql)
        finally:d.rollback()
    ok(d.execute('PRAGMA integrity_check').fetchone()[0]=='ok','integrity_check')
    ok(not d.execute('PRAGMA foreign_key_check').fetchall(),'foreign_key_check')
    d.close()
ok(sha(source)==before,'source SHA unchanged')
print(f'SCHEMA CHECKS {checks} PASS')
