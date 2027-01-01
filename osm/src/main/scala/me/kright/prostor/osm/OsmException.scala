package me.kright.prostor.osm

/** A map that cannot be read, fetched or found. Its message is for who runs the program. */
class OsmException(message: String, cause: Throwable | Null = null) extends RuntimeException(message, cause)
