import sqlite3, os
path = r'c:/ISS/gym-app/fitcore.db'
print('exists', os.path.exists(path))
conn = sqlite3.connect(path)
cur = conn.cursor()
cur.execute("SELECT name FROM sqlite_master WHERE type='table'")
print('tables', cur.fetchall())
for table in ['users','antrenori','clients','colaborari']:
    try:
        cur.execute(f"SELECT COUNT(*) FROM {table}")
        print(table, cur.fetchone()[0])
    except Exception as e:
        print(table, 'err', e)
for table in ['users','antrenori']:
    try:
        cur.execute(f"PRAGMA table_info({table})")
        print(table, cur.fetchall())
    except Exception as e:
        print(table, 'pragma err', e)
cur.execute("SELECT id, nume, email, rol FROM users WHERE rol='ANTRENOR'")
print('users trainers', cur.fetchall())
cur.execute("SELECT id, specializare FROM antrenori")
print('antrenori rows', cur.fetchall())
conn.close()
