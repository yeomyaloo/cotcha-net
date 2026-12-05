def construct_feed_routes(rss_blueprint, datastore):
    @rss_blueprint.route("/watch/<uuid>", methods=["GET"])
    def single_watch(uuid):
        return "feed"
