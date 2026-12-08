from urllib.parse import urlsplit

from flask import Blueprint, abort, redirect, render_template_string, request, url_for

PAGE = "<html><body><h1>{{ title }}</h1><div>{{ body }}</div></body></html>"


def is_local(target):
    parts = urlsplit(target)
    return (not parts.scheme and not parts.netloc and target.startswith("/")
            and not target.startswith("//") and "\\" not in target)


def construct_blueprint(store):
    bp = Blueprint("share", __name__)

    @bp.route("/<code>")
    def view_shared(code):
        with store.connect() as conn:
            note = conn.execute("SELECT title, body FROM notes WHERE share_code = ?", (code,)).fetchone()
        if not note:
            abort(404)
        return render_template_string(PAGE, title=note["title"], body=note["body"])

    @bp.route("/<code>/embed")
    def embed(code):
        theme = request.args.get("theme", "light")
        with store.connect() as conn:
            note = conn.execute("SELECT title FROM notes WHERE share_code = ?", (code,)).fetchone()
        if not note:
            abort(404)
        return render_template_string("<div class='embed " + theme + "'>{{ title }}</div>", title=note["title"])

    @bp.route("/go")
    def go():
        return redirect(request.args.get("to", "/"))

    @bp.route("/back")
    def back():
        target = request.args.get("next", "")
        return redirect(target if is_local(target) else url_for("notes.list_notes"))

    return bp
