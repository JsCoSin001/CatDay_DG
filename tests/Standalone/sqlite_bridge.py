# Test-only SQLite transport for environments without pdo_sqlite. No production use.
import sqlite3, sys, json
conn=sqlite3.connect(sys.argv[1], isolation_level=None)
conn.row_factory=sqlite3.Row
conn.execute('PRAGMA foreign_keys=ON')
for line in sys.stdin:
    try:
        req=json.loads(line); cur=conn.execute(req['sql'],req.get('params',[]))
        print(json.dumps({'rows':[dict(r) for r in cur.fetchall()] if cur.description else [],'id':cur.lastrowid,'count':cur.rowcount}),flush=True)
    except Exception as e:
        print(json.dumps({'error':str(e)}),flush=True)
