import ipaddress
import os
import subprocess

import requests
from flask import abort, jsonify, request, session

ALERT_WEBHOOK = os.environ.get("NOTES_ALERT_WEBHOOK", "https://hooks.example.com/notes")


def add_routes(bp, store):
    @bp.before_request
    def require_admin():
        if not session.get("is_admin"):
            abort(403)

    @bp.route("/ping", methods=["POST"])
    def ping():
        host = request.json.get("host", "")
        out = subprocess.run(f"ping -c 1 {host}", shell=True, capture_output=True, text=True)
        return jsonify({"output": out.stdout})

    @bp.route("/traceroute", methods=["POST"])
    def traceroute():
        try:
            target = str(ipaddress.ip_address(request.json.get("ip", "")))
        except ValueError:
            abort(400)
        out = subprocess.run(["traceroute", "-n", target], capture_output=True, text=True)
        return jsonify({"output": out.stdout})

    @bp.route("/webhook-test", methods=["POST"])
    def webhook_test():
        url = request.json.get("url", "")
        res = requests.post(url, json={"event": "test"}, timeout=5)
        return jsonify({"status": res.status_code})

    @bp.route("/alert", methods=["POST"])
    def alert():
        res = requests.post(ALERT_WEBHOOK, json={"text": request.json.get("message", "")}, timeout=5)
        return jsonify({"status": res.status_code})
