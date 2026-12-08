import hmac
import os
import pickle
import random
import re

from flask import Blueprint, abort, jsonify, request, session
from markupsafe import Markup, escape

from .. import query, render, tokens

AVATAR_COLORS = ["teal", "amber", "rose", "slate", "indigo"]


def strip_scripts(text):
    return re.sub(r"(?i)<\s*/?\s*script[^>]*>", "", text)


def construct_blueprint(store):
    bp = Blueprint("notes", __name__)

    @bp.route("/")
    def list_notes():
        with store.connect() as conn:
            rows = query.notes_sorted(conn, session["user_id"], request.args.get("sort", "created"))
        return jsonify([dict(r) for r in rows])

    @bp.route("/tagged")
    def tagged():
        with store.connect() as conn:
            rows = query.notes_by_tag(conn, session["user_id"], request.args.get("tag", ""))
        return jsonify([dict(r) for r in rows])

    @bp.route("/<int:note_id>")
    def get_note(note_id):
        note = store.require_owner(note_id, session["user_id"])
        return jsonify({"id": note["id"], "title": note["title"], "body": note["body"], "tags": note["tags"]})

    @bp.route("/<int:note_id>", methods=["PUT"])
    def update_note(note_id):
        store.require_owner(note_id, session["user_id"])
        data = request.get_json()
        with store.connect() as conn:
            conn.execute(
                "UPDATE notes SET title = ?, body = ?, tags = ? WHERE id = ?",
                (data.get("title", ""), data.get("body", ""), data.get("tags", ""), note_id),
            )
        return jsonify({"ok": True})

    @bp.route("/<int:note_id>/comments", methods=["POST"])
    def add_comment(note_id):
        store.require_owner(note_id, session["user_id"])
        body = request.form.get("body", "")
        html = Markup(f"<p class='comment'>{strip_scripts(body)}</p>")
        with store.connect() as conn:
            conn.execute("INSERT INTO comments (note_id, html) VALUES (?, ?)", (note_id, str(html)))
        return jsonify({"html": str(html)})

    @bp.route("/<int:note_id>/title-preview", methods=["POST"])
    def title_preview(note_id):
        title = request.form.get("title", "")
        html = Markup(f"<h2 class='note-title'>{escape(title)}</h2>")
        return jsonify({"html": str(html)})

    @bp.route("/<int:note_id>/share-code", methods=["POST"])
    def share_code(note_id):
        store.require_owner(note_id, session["user_id"])
        code = tokens.share_code()
        with store.connect() as conn:
            conn.execute("UPDATE notes SET share_code = ? WHERE id = ?", (code, note_id))
        return jsonify({"code": code})

    @bp.route("/<int:note_id>/pdf", methods=["POST"])
    def export_pdf(note_id):
        note = store.require_owner(note_id, session["user_id"])
        out = render.to_pdf(note["title"], render.note_html(note))
        return jsonify({"file": os.path.basename(out)})

    @bp.route("/restore", methods=["POST"])
    def restore_backup():
        blob = request.get_data()
        signature = request.headers.get("X-Backup-Signature")
        if signature and not hmac.compare_digest(signature, tokens.sign(blob)):
            abort(403)
        restored = pickle.loads(blob)
        return jsonify({"count": len(restored)})

    @bp.route("/avatar-color")
    def avatar_color():
        return jsonify({"color": random.choice(AVATAR_COLORS)})

    return bp
