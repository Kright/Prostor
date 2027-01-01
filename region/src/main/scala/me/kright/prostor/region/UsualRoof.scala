package me.kright.prostor.region

/** @param slope radians, nothing to a flat one */
final case class UsualRoof(shape: RoofShape, slope: Double, material: RoofMaterial) derives CanEqual {
  /** Metres from the eaves to the top of a roof of any shape, as steep as this one.
   *
   * @param across metres from eaves to eaves, the way it falls
   * @param chance 0 to 1, by which roofs in a street are not all alike */
  def rise(of: RoofShape, kind: BuildingKind, across: Double, chance: Double = 0.5): Double = of match {
    case RoofShape.Flat => 0
    case RoofShape.Skillion => Math.clamp(across * 0.2, 0.4, 3.0)
    case RoofShape.Dome => across / 2
    case RoofShape.Onion => across * 0.9
    case RoofShape.Pyramidal => if (kind == BuildingKind.Tower || kind == BuildingKind.Church) Math.min(across * 1.2, 15) else Math.clamp(across * 0.35, 1.0, 8.0)
    case RoofShape.Mansard | RoofShape.Gambrel => Math.clamp(across * 0.4, 2.5, 6.0)
    case RoofShape.Round => Math.clamp(across * 0.3, 1.0, 8.0)
    case RoofShape.Sawtooth => 2
    case RoofShape.Gabled | RoofShape.HalfHipped | RoofShape.Hipped =>
      Math.clamp(across / 2 * Math.tan((if (slope > 0) slope else UsualRoof.slope) * (0.88 + 0.24 * chance)), 1.0, if (kind == BuildingKind.Church) 14.0 else 7.0)
  }
}


object UsualRoof {
  /** of a roof that is sloped against the custom of its land, radians */
  private[region] val slope = Math.toRadians(30)

  def flat(material: RoofMaterial = RoofMaterial.Felt): UsualRoof = UsualRoof(RoofShape.Flat, 0, material)

  def gabled(slopeDegrees: Double, material: RoofMaterial): UsualRoof = UsualRoof(RoofShape.Gabled, Math.toRadians(slopeDegrees), material)

  def hipped(slopeDegrees: Double, material: RoofMaterial): UsualRoof = UsualRoof(RoofShape.Hipped, Math.toRadians(slopeDegrees), material)
}
