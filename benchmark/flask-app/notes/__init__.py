import os

from flask import Blueprint, Flask, abort, request, session

from .blueprints import admin, files, hooks, notes, share
from .store import Store


def create_app():
    app = Flask(__name__)
    app.secret_key = os.environ["NOTES_SECRET_KEY"]
    store = Store(os.environ.get("NOTES_DB", "notes.db"))

    @app.before_request
    def require_login():
        if request.blueprint == "share":
            return None
        if not session.get("user_id"):
            abort(401)

    app.register_blueprint(notes.construct_blueprint(store), url_prefix="/notes")
    app.register_blueprint(files.construct_blueprint(store), url_prefix="/files")
    app.register_blueprint(hooks.construct_blueprint(store), url_prefix="/hooks")
    app.register_blueprint(share.construct_blueprint(store), url_prefix="/s")

    admin_bp = Blueprint("admin", __name__)
    admin.add_routes(admin_bp, store)
    app.register_blueprint(admin_bp, url_prefix="/admin")
    return app
