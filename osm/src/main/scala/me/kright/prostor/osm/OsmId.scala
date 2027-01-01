package me.kright.prostor.osm

/** `openstreetmap.org/way/123` shows it. The numbers of nodes, ways and relations are of their own each.
 *
 * What is made of the map has both in one `Long`, the [[code]]. */
final case class OsmId(kind: OsmKind, number: Long) derives CanEqual {
  def code: Long = number * 4 + kind.ordinal

  override def toString: String = s"${kind.toString.toLowerCase}/$number"
}


object OsmId {
  /** whose [[OsmId.code]] it is */
  def of(code: Long): OsmId = OsmId(OsmKind.fromOrdinal((code & 3).toInt), code >> 2)
}
