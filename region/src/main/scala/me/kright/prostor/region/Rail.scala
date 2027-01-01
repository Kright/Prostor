package me.kright.prostor.region

/** One track.
 *
 * @param id       and `line`, `nodes`, `layer`, `bridge` as those of a [[Street]]
 * @param gauge    between the rails, metres
 * @param isPaved  it lies in a street, its rails level with it
 * @param isSiding beside the lines: wagons stand there and nothing passes
 * @param direction of the trains; null if it is not known, and then of two tracks side by side each has the one that is usual in the land
 * @param tags     whatever else its source tells, for a program: nothing here reads them */
final case class Rail(id: Long, line: GroundLine, nodes: Array[Long], kind: RailKind, gauge: Double = 1.435, isPaved: Boolean = false, layer: Int = 0, isBridge: Boolean = false, isTunnel: Boolean = false,
                      isSiding: Boolean = false, direction: LineDirection | Null = null, bridge: BridgeStructure | Null = null, tags: Map[String, String] = Map.empty)


object Rail {
  /** @param bridge and `id` as those of [[Street.of]] */
  def of(line: GroundLine, kind: RailKind, bridge: BridgeStructure | Null = null, id: Long = -1): Rail =
    Rail(if (id < 0) RegionId.of(line.points) else id, line, RegionId.nodesOf(line), kind, isPaved = kind == RailKind.Tram, layer = if (bridge == null) 0 else 1, isBridge = bridge != null, bridge = bridge)
}
