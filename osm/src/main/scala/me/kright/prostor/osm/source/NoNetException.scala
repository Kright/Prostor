package me.kright.prostor.osm.source

import me.kright.prostor.osm.OsmException

/** No server can be reached at all, so there is nothing to wait for. */
private[osm] final class NoNetException(cause: Throwable | Null) extends OsmException("the map servers cannot be reached. Is there a network?", cause)
