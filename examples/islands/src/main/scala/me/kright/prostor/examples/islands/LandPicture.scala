package me.kright.prostor.examples.islands

import me.kright.gametools.mathutil.MathUtil
import me.kright.prostor.model.{HeightMap, RawImage}
import me.kright.prostor.nature.Noise

import java.lang.foreign.Arena
import java.util.stream.IntStream

/** The colours of the ground from above, for a ray, which meets a material without its shader. The borders are those of [[GroundMaterial.ground]] without what is finer than a texel. */
object LandPicture {
  private val side = 1024

  def apply(hills: HeightMap, noise: RawImage)(using Arena): RawImage = {
    val texel = hills.cell * (hills.columns - 1) / side
    val colors = new Array[Int](side * side)
    IntStream.range(0, side).nn.parallel().nn.forEach { row =>
      for (column <- 0 until side) colors(row * side + column) = colorAt(hills, noise, hills.x + (column + 0.5) * texel, hills.z + (row + 0.5) * texel).argb
    }
    RawImage("land from above", side, side)((x, y) => colors(y * side + x))
  }

  private def colorAt(hills: HeightMap, noise: RawImage, x: Double, z: Double): GroundColor = {
    val height = hills.height(x, z)
    val (turnedX, turnedZ) = (0.83 * x - 0.56 * z, 0.56 * x + 0.83 * z)

    def wide(channel: Int): Double = Noise.sampled(noise, x / 1130, z / 1130, channel)

    def middle(channel: Int): Double = Noise.sampled(noise, turnedX / 197, turnedZ / 197, channel)

    val rough = middle(1) - 0.5
    val meadow = GroundColor.meadow.mixed(GroundColor.dryMeadow, MathUtil.smoothStep(0.30, 0.75, wide(0))).mixed(GroundColor.thicket, 0.8 * MathUtil.smoothStep(0.45, 0.80, middle(0)))
    val heath = GroundColor.heath.mixed(GroundColor.heather, middle(2))
    val rock = GroundColor.darkRock.mixed(GroundColor.rock, 0.5)
    val sand = GroundColor.sand.mixed(GroundColor.lightSand, 0.5)

    val isHeath = MathUtil.smoothStep(110, 190, height + 70 * (wide(1) - 0.5) + 30 * rough)
    val isRock = 1 - MathUtil.smoothStep(0.78, 0.88, hills.normal(x, z).y + 0.16 * rough)
    val isSand = 1 - MathUtil.smoothStep(2.6, 4.4, height + 3 * rough)
    val isWet = 1 - MathUtil.smoothStep(0, 0.7, height)
    meadow.mixed(heath, isHeath).mixed(rock, isRock).mixed(sand, isSand) * Noise.mix(1, 0.45, isWet)
  }
}
