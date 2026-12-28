package me.kright.prostor.nature

/** All of a [[Nature]] between two frames; `none` of a part costs nothing. */
final case class NatureLook(ground: GroundLook = GroundLook(), grass: GrassLook = GrassLook(), woods: WoodsLook = WoodsLook(), stones: StonesLook = StonesLook(), water: WaterLook = WaterLook()) derives CanEqual


object NatureLook {
  /** For a weak card: grass is thin and ends near the eye, the sea mirrors the sky alone, and less is read for a pixel of the ground. */
  val plain: NatureLook = NatureLook(GroundLook(isPlain = true), GrassLook(density = 0.5, end = 45), water = WaterLook(mirror = 0))
}
