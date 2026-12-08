import hmac
import pickle
import shlex
import subprocess

from flask import abort, jsonify, request, session

from .. import tokens


def add_routes(bp, store):
    @bp.before_request
    def require_admin():
        if not session.get("is_admin"):
            abort(403)

    @bp.route("/ping", methods=["POST"])
    def ping():
        host = request.json.get("host", "")
        out = subprocess.run(f"ping -c 1 -- {shlex.quote(host)}", shell=True, capture_output=True, text=True)
        return jsonify({"output": out.stdout})

    @bp.route("/import", methods=["POST"])
    def import_backup():
        blob = request.get_data()
        if not hmac.compare_digest(request.headers.get("X-Backup-Signature", ""), tokens.sign(blob)):
            abort(403)
        restored = pickle.loads(blob)
        return jsonify({"count": len(restored)})
