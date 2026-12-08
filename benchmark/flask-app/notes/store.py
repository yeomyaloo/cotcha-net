import sqlite3

from flask import abort


class Store:
    def __init__(self, path):
        self.path = path

    def connect(self):
        conn = sqlite3.connect(self.path)
        conn.row_factory = sqlite3.Row
        return conn

    def require_owner(self, note_id, user_id):
        with self.connect() as conn:
            row = conn.execute("SELECT owner_id FROM notes WHERE id = ?", (note_id,)).fetchone()
        if row is None or row["owner_id"] != user_id:
            abort(404)
