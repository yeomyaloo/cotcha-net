from flask import Flask

from webapp.blueprint import tags, rss

app = Flask(__name__)


@app.before_request
def check_authentication():
    pass


def build_app(datastore):
    app.register_blueprint(tags.construct_blueprint(datastore), url_prefix="/tags")
    app.register_blueprint(rss.construct_blueprint(datastore), url_prefix="/rss")
    return app
