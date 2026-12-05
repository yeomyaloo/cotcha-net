import subprocess

from flask import Blueprint, request

from webapp.auth import login_optionally_required


def construct_blueprint(datastore):
    tags_blueprint = Blueprint("tags", __name__)

    @tags_blueprint.route("/export/<uuid>", methods=["POST"])
    @login_optionally_required
    def export(uuid):
        target = request.form.get("target")
        subprocess.run("tar czf " + target + " /data/" + uuid, shell=True)
        return "ok"

    return tags_blueprint
