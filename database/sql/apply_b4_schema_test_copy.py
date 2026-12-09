#!/usr/bin/env python3
"""Create a NEW migrated test DB from an offline input; never modify input."""
import argparse, hashlib, os, pathlib, sqlite3

TABLES = ('LichSuCat', 'LichSuLayCuon')
FIELDS = ('FlgXuatKho', 'NguoiXacNhanXuat', 'ThoiGianXuatKho', 'GhiChuXuatKho')

def digest(path):
    h = hashlib.sha256()
    with path.open('rb') as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b''):
            h.update(chunk)
    return h.hexdigest()

def check(db):
    if db.execute('PRAGMA integrity_check').fetchone() != ('ok',):
        raise RuntimeError('integrity_check failed')
    if db.execute('PRAGMA foreign_key_check').fetchone() is not None:
        raise RuntimeError('foreign_key_check failed')

def columns(db):
    return {t: {r[1]: r for r in db.execute(f'PRAGMA table_info({t})')} for t in TABLES}

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--source', required=True, help='Offline source DB file (read-only)')
    p.add_argument('--output', required=True, help='NEW disposable test DB file; must not exist')
    a = p.parse_args()
    source = pathlib.Path(a.source).resolve(strict=True)
    out = pathlib.Path(a.output).resolve()
    if source == out or out.exists():
        raise RuntimeError('Output must be a new separate file')
    if any(pathlib.Path(str(source)+s).exists() for s in ('-wal','-shm','-journal')):
        raise RuntimeError('Source has SQLite sidecars: use a consistent offline backup first')
    before = digest(source)
    # Exclusive creation also protects an output created concurrently.
    fd = os.open(out, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
    os.close(fd)
    try:
        with sqlite3.connect(source.as_uri()+'?mode=ro', uri=True) as src:
            with sqlite3.connect(out) as db:
                src.backup(db)
        db = sqlite3.connect(out)
        try:
            db.execute('PRAGMA foreign_keys=ON'); check(db)
            cols = columns(db)
            if any(not cols[t] for t in TABLES):
                raise RuntimeError('Missing history table')
            count = sum(f in cols[t] for t in TABLES for f in FIELDS)
            if count == 0:
                db.executescript(pathlib.Path(__file__).with_name('Migration_B4_20261208.sql').read_text(encoding='utf-8'))
                print('APPLIED 0 -> 8 columns')
            elif count == 8:
                print('NO-OP: all 8 columns already present; verifying definition')
            else:
                raise RuntimeError(f'Partial B4 schema ({count}/8): STOP')
            cols = columns(db)
            for t in TABLES:
                for i,f in enumerate(FIELDS):
                    r = cols[t][f]
                    if (r[2].upper(), r[3], r[4]) != (('INTEGER',1,'0') if i==0 else ('TEXT',0,None)):
                        raise RuntimeError(f'Unexpected column definition: {t}.{f}')
                ddl = db.execute('SELECT sql FROM sqlite_master WHERE name=?',(t,)).fetchone()[0]
                if "typeof(FlgXuatKho)='integer'" not in ddl or 'length(GhiChuXuatKho) BETWEEN 1 AND 500' not in ddl:
                    raise RuntimeError(f'Unexpected B4 CHECK constraints: {t}')
                if db.execute(f'''SELECT count(*) FROM {t} WHERE NOT (
                    (FlgXuatKho=0 AND NguoiXacNhanXuat IS NULL AND ThoiGianXuatKho IS NULL AND GhiChuXuatKho IS NULL)
                    OR (FlgXuatKho=1 AND NguoiXacNhanXuat IS NOT NULL AND length(trim(NguoiXacNhanXuat))>0
                    AND ThoiGianXuatKho IS NOT NULL AND length(trim(ThoiGianXuatKho))>0
                    AND (GhiChuXuatKho IS NULL OR (typeof(GhiChuXuatKho)='text' AND length(GhiChuXuatKho) BETWEEN 1 AND 500))))''').fetchone()[0]:
                    raise RuntimeError(f'Invalid export metadata: {t}')
            check(db)
        finally:
            db.close()
        if digest(source) != before:
            raise RuntimeError('Source changed during copy; do not use this test DB')
        print('SOURCE_SHA256='+before); print('TEST_SHA256='+digest(out)); print('TEST_DB='+str(out)); print('PASS integrity/FK checks; source unchanged')
    except BaseException:
        # This file was exclusively created above, never delete the source.
        out.unlink(missing_ok=True)
        raise

if __name__ == '__main__':
    main()
