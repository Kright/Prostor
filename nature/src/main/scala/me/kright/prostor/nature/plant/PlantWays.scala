package me.kright.prostor.nature.plant

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.model.Uv

/** Each corner of a plant tells the way it goes until the next version is shown, and its own version, in the bits of its uv that are finer than two texels.
 * So a corner is no larger for it, and who does not know of them, as rays, sees the picture where it was.
 *
 * @param ofLeaves the longest along an axis, metres
 * @param ofWood   the same of trunks and boughs, which go less far and are thin */
private[nature] final class PlantWays(val ofLeaves: Double, val ofWood: Double) {
  import PlantWays.*

  def uv(at: Uv, way: Pga3dVector, version: Int): Uv = {
    val longest = if (at.v > PlantAtlas.leavesFrom) ofLeaves else ofWood

    def part(metres: Double): Int = middle + Math.rint(metres / longest * (middle - 1)).toInt

    val code = version | part(way.x) << 2 | part(way.y) << 11 | part(way.z) << 20
    Uv(joined(at.u, code & (1 << inU) - 1, stepsU), joined(at.v, code >>> inU, stepsV))
  }
}


private[nature] object PlantWays {
  /** of a float from 0 to 1 all that are whole by this are exact */
  private inline val whole = 1 << 24
  private inline val stepsU = PlantAtlas.width / 2
  private inline val stepsV = PlantAtlas.height / 2
  /** bits below a step of u */
  private inline val inU = 15
  /** stands for no way: 9 bits for each axis */
  private inline val middle = 256

  private def joined(share: Double, code: Int, steps: Int): Double = (Math.min((share * steps).toInt, steps - 1) * (whole / steps) + code) / whole.toDouble

  /** `plantWay`: as a share of the longest, and the version of the corner; the uv is without them then */
  val glsl: String =
    s"""vec3 plantWay(inout vec2 uv, out int version) {
       |  const ivec2 below = ivec2(${whole / stepsU}, ${whole / stepsV});
       |  ivec2 all = ivec2(uv * ${whole}.0);
       |  uv = (vec2(all / below) + 0.5) / vec2($stepsU.0, $stepsV.0);
       |  int code = all.x % below.x | (all.y % below.y) << $inU;
       |  version = code & 3;
       |  return (vec3(code >> 2 & 511, code >> 11 & 511, code >> 20 & 511) - $middle.0) / ${middle - 1}.0;
       |}
       |""".stripMargin
}
