from urllib.parse import urlsplit

import requests
from flask import Blueprint, abort, jsonify, request

ALLOWED_PREFIX = "https://hooks.slack.com"
ALLOWED_HOSTS = {"hooks.slack.com", "discord.com"}


def construct_blueprint(store):
    bp = Blueprint("hooks", __name__)

    @bp.route("/test", methods=["POST"])
    def test_hook():
        url = request.json.get("url", "")
        if not url.startswith(ALLOWED_PREFIX):
            abort(400)
        res = requests.post(url, json={"text": "test"}, timeout=5)
        return jsonify({"status": res.status_code, "body": res.text[:200]})

    @bp.route("/notify", methods=["POST"])
    def notify():
        url = request.json.get("url", "")
        parts = urlsplit(url)
        if (parts.scheme != "https" or parts.hostname not in ALLOWED_HOSTS or parts.port not in (None, 443)
                or "@" in parts.netloc or "\\" in url):
            abort(400)
        res = requests.post(url, json={"text": request.json.get("text", "")}, timeout=5, allow_redirects=False)
        return jsonify({"status": res.status_code})

    return bp
