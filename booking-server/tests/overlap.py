import sqlite3
db=sqlite3.connect(":memory:")
db.execute("CREATE TABLE bookings (id TEXT PRIMARY KEY, start_ms INTEGER, end_ms INTEGER, fingerprint TEXT, state TEXT)")
db.execute("INSERT INTO bookings VALUES ('a',480,540,'a','pending')")
q="SELECT id FROM bookings WHERE id<>? AND start_ms<? AND end_ms>? LIMIT 1"
for a,b,want in [(480,540,True),(510,570,True),(450,510,True),(490,500,True),(540,600,False),(420,480,False),(1920,1980,False)]:
    assert bool(db.execute(q,('b',b,a)).fetchone())==want
print("Central SQLite overlap tests passed")
