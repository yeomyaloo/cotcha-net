import sqlite3

from flask import abort


class Store:
    def __init__(self, path):
        self.path = path

    def connect(self):
        conn = sqlite3.connect(self.path)
        conn.row_factory = sqlite3.Row
        return conn

    def note(self, note_id):
        with self.connect() as conn:
            row = conn.execute("SELECT * FROM notes WHERE id = ?", (note_id,)).fetchone()
        if row is None:
            abort(404)
        return row

    def require_owner(self, note_id, user_id):
        row = self.note(note_id)
        if row["owner_id"] != user_id:
            abort(404)
        return row

    def shared_note(self, code):
        with self.connect() as conn:
            row = conn.execute("SELECT * FROM notes WHERE share_code = ?", (code,)).fetchone()
        if row is None:
            abort(404)
        return row

    def comments(self, note_id):
        with self.connect() as conn:
            rows = conn.execute("SELECT html FROM comments WHERE note_id = ? ORDER BY id", (note_id,)).fetchall()
        return [r["html"] for r in rows]
