import os

from flask import Blueprint, abort, send_file, send_from_directory

ATTACHMENTS = os.environ.get("NOTES_ATTACHMENTS", "/var/lib/notes/attachments")
EXPORTS = os.environ.get("NOTES_EXPORTS", "/var/lib/notes/exports")


def construct_blueprint(store):
    bp = Blueprint("files", __name__)

    if os.environ.get("NOTES_ENABLE_ATTACHMENTS", "1") == "1":
        @bp.route("/attachments/<path:name>")
        def attachment(name):
            path = os.path.join(ATTACHMENTS, name)
            if not os.path.isfile(path):
                abort(404)
            return send_file(path)

    @bp.route("/exports/<path:name>")
    def export(name):
        return send_from_directory(EXPORTS, name, as_attachment=True)

    return bp
