package me.kright.prostor.model

/** Which versions an import may make of a mesh. One that comes with several keeps them.
 *
 * @param most  counts the finest too, so with 1 there are no others: a sign with a text
 * @param error metres in the space of the mesh, as in [[MeshLod]]: versions that are off by more are left out */
final case class LodLimits(most: Int = Int.MaxValue, error: Double = Double.PositiveInfinity) derives CanEqual {
  require(most > 0, s"a mesh has one version at least, not $most")
  require(error >= 0, s"the error of a version is 0 or more, not $error")

  /** what both allow: of parts that share a mesh */
  def within(other: LodLimits): LodLimits = LodLimits(Math.min(most, other.most), Math.min(error, other.error))
}


object LodLimits {
  val none: LodLimits = LodLimits()
}
