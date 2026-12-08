import hashlib
import hmac
import os
import pickle
import random
import string

from flask import Blueprint, abort, jsonify, request, session
from markupsafe import Markup, escape

BACKUP_KEY = os.environ["NOTES_BACKUP_KEY"].encode()
SORT_COLUMNS = {"title": "title", "created": "created_at", "updated": "updated_at"}
AVATAR_COLORS = ["teal", "amber", "rose", "slate", "indigo"]


def construct_blueprint(store):
    bp = Blueprint("notes", __name__)

    @bp.route("/search")
    def search():
        q = request.args.get("q", "")
        with store.connect() as conn:
            rows = conn.execute(
                f"SELECT id, title FROM notes WHERE owner_id = {session['user_id']} AND title LIKE '%{q}%'"
            ).fetchall()
        return jsonify([dict(r) for r in rows])

    @bp.route("/")
    def list_notes():
        column = SORT_COLUMNS.get(request.args.get("sort", "created"), "created_at")
        with store.connect() as conn:
            rows = conn.execute(
                f"SELECT id, title FROM notes WHERE owner_id = ? ORDER BY {column} DESC", (session["user_id"],)
            ).fetchall()
        return jsonify([dict(r) for r in rows])

    @bp.route("/<int:note_id>/comments", methods=["POST"])
    def add_comment(note_id):
        store.require_owner(note_id, session["user_id"])
        body = request.form.get("body", "")
        html = Markup(f"<p class='comment'>{body}</p>")
        with store.connect() as conn:
            conn.execute("INSERT INTO comments (note_id, html) VALUES (?, ?)", (note_id, str(html)))
        return jsonify({"html": str(html)})

    @bp.route("/<int:note_id>/title-preview", methods=["POST"])
    def title_preview(note_id):
        title = request.form.get("title", "")
        html = Markup(f"<h2 class='note-title'>{escape(title)}</h2>")
        return jsonify({"html": str(html)})

    @bp.route("/import", methods=["POST"])
    def import_notes():
        imported = pickle.loads(request.get_data())
        return jsonify({"count": len(imported)})

    @bp.route("/restore", methods=["POST"])
    def restore_backup():
        blob = request.get_data()
        expected = hmac.new(BACKUP_KEY, blob, hashlib.sha256).hexdigest()
        if not hmac.compare_digest(request.headers.get("X-Backup-Signature", ""), expected):
            abort(403)
        restored = pickle.loads(blob)
        return jsonify({"count": len(restored)})

    @bp.route("/<int:note_id>/share-code", methods=["POST"])
    def share_code(note_id):
        store.require_owner(note_id, session["user_id"])
        code = "".join(random.choices(string.ascii_letters + string.digits, k=8))
        with store.connect() as conn:
            conn.execute("UPDATE notes SET share_code = ? WHERE id = ?", (code, note_id))
        return jsonify({"code": code})

    @bp.route("/avatar-color")
    def avatar_color():
        return jsonify({"color": random.choice(AVATAR_COLORS)})

    return bp
