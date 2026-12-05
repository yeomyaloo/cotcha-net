from flask import Blueprint

from webapp.blueprint.rss import feeds


def construct_blueprint(datastore):
    rss_blueprint = Blueprint("rss", __name__)
    feeds.construct_feed_routes(rss_blueprint, datastore)
    return rss_blueprint
