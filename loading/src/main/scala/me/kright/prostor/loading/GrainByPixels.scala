package me.kright.prostor.loading

/** What a pixel covers, as far as `seenTo`.
 *
 * @param seenTo metres
 * @param pixels that a texel and an error of a mesh may take: 0.5 is finer, for four times the memory of images */
final class GrainByPixels(seenTo: Double = 20_000, pixels: Double = 1) extends StreamRule {
  override def grain(part: WorldPart, distance: Double, pixelAngle: Double): Double =
    if (distance > seenTo) Double.PositiveInfinity else distance * pixelAngle * pixels
}
