from urllib.parse import urlsplit

from flask import Blueprint, redirect, render_template_string, request, url_for
from markupsafe import escape

HEADER = "<html><body><header><h1>{title}</h1></header>"
BODY = "<div>{{ body }}</div><section>{% for c in comments %}{{ c|safe }}{% endfor %}</section></body></html>"
THEMES = {"light": "light", "dark": "dark", "sepia": "sepia"}


def is_local(target):
    return not urlsplit(target).netloc


def same_site(target):
    parts = urlsplit(target)
    return (not parts.scheme and not parts.netloc and target.startswith("/")
            and not target.startswith("//") and "\\" not in target)


def construct_blueprint(store):
    bp = Blueprint("share", __name__)

    @bp.route("/<code>")
    def view_shared(code):
        note = store.shared_note(code)
        page = HEADER.format(title=escape(note["title"])) + BODY
        return render_template_string(page, body=note["body"], comments=store.comments(note["id"]))

    @bp.route("/<code>/embed")
    def embed(code):
        note = store.shared_note(code)
        theme = THEMES.get(request.args.get("theme", ""), "light")
        return render_template_string("<div class='embed " + theme + "'>{{ title }}</div>", title=note["title"])

    @bp.route("/back")
    def back():
        target = request.args.get("next", "")
        return redirect(target if is_local(target) else url_for("notes.list_notes"))

    @bp.route("/continue")
    def continue_to():
        target = request.args.get("to", "")
        return redirect(target if same_site(target) else url_for("notes.list_notes"))

    return bp
