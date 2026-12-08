import os

from flask import Blueprint, abort, send_file, session

ATTACHMENTS = os.environ.get("NOTES_ATTACHMENTS", "/var/lib/notes/attachments")
EXPORTS = os.environ.get("NOTES_EXPORTS", "/var/lib/notes/exports")
SCANS = os.environ.get("NOTES_SCANS", "/var/lib/notes/scans")
THUMBNAILS = os.environ.get("NOTES_THUMBNAILS", "/var/lib/notes/thumbnails")


def construct_blueprint(store):
    bp = Blueprint("files", __name__)

    if os.environ.get("NOTES_ENABLE_ATTACHMENTS", "1") == "1":
        @bp.route("/attachments/<path:name>")
        def attachment(name):
            folder = os.path.join(ATTACHMENTS, str(session["user_id"]))
            path = os.path.join(folder, name.replace("../", ""))
            if not os.path.isfile(path):
                abort(404)
            return send_file(path)

    @bp.route("/exports/<path:name>")
    def export(name):
        base = os.path.realpath(os.path.join(EXPORTS, str(session["user_id"])))
        path = os.path.realpath(os.path.join(base, name))
        if os.path.commonpath([base, path]) != base or not os.path.isfile(path):
            abort(404)
        return send_file(path, as_attachment=True)

    @bp.route("/notes/<int:note_id>/scan")
    def scan(note_id):
        note = store.note(note_id)
        return send_file(os.path.join(SCANS, f"{note['id']}.pdf"))

    @bp.route("/notes/<int:note_id>/thumbnail")
    def thumbnail(note_id):
        note = store.require_owner(note_id, session["user_id"])
        return send_file(os.path.join(THUMBNAILS, f"{note['id']}.png"))

    return bp
