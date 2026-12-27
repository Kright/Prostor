package me.kright.prostor.scene

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dRotor}

/** That a mirror reflects as if its glass were turned about its middle, while the mesh stays: [[SceneMirrors.turn]].
 *
 * @param turn      in the space of whoever has it: of a node, then of the world
 * @param clearance metres before the glass, wherever it is turned, that are not in its picture: the rim of the housing is there */
final case class MirrorAim(turn: Pga3dRotor, clearance: Double) derives CanEqual {
  require(clearance >= MirrorAim.least && clearance < Double.PositiveInfinity, s"what a mirror shows begins at least ${MirrorAim.least} m before its glass, not at $clearance")

  /** @param pose of whose space it is */
  def at(pose: Pga3dMotor): MirrorAim = MirrorAim(pose.bulk.geometric(turn).geometric(pose.bulk.reverse), clearance)
}


object MirrorAim {
  given CanEqual[MirrorAim | Null, MirrorAim | Null] = CanEqual.derived

  /** metres before a glass that looks where its mesh does */
  inline val least = 1e-3

  /** turned by nothing: so rays are told how a glass is bent whose radii are not those of its mesh */
  val straight: MirrorAim = MirrorAim(Pga3dRotor.id, least)
}
