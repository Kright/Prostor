package me.kright.prostor.smoke

import me.kright.gametools.mathutil.{FastRange, MathUtil}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuUntypedAddress}

/** Cells of the world around an eye, in levels each three times as coarse as the one before. They stay where they are while the eye moves, and go after it by four cells at a
 * time: so nothing of a picture moves with them.
 *
 * @param levels of [[SmokeGrid.levelsFor]] */
private[smoke] final class SmokeGrid(programs: SmokePrograms, hasLamps: Boolean, val levels: Int)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val density: VulkanImage = scope.addOrCloseScope(table("density", VulkanFormat.R16Float))
  /** what a cell scatters to the eye, without the sun that was scattered once, in xyz, cd/m² by `smokeScale`; in w the share of the sun that smoke lets through to it */
  val light: VulkanImage = scope.addOrCloseScope(table("light", VulkanFormat.Rgba16Float))
  /** the share of the sun that things let through to a cell */
  val things: VulkanImage = if (hasLamps) scope.addOrCloseScope(table("things", VulkanFormat.R16Float)) else light
  private var madeTints: VulkanImage | Null = null

  /** the colour of the smoke in a cell times its density in xyz, the density in w; `density` instead while all smoke is white, so the image is made when it is needed */
  def tintsFor(isTinted: Boolean): VulkanImage = {
    if (!isTinted) return density

    val before = madeTints
    if (before != null) return before

    val made = scope.addOrCloseScope(table("tints", VulkanFormat.Rgba16Float))
    madeTints = made
    made
  }

  /** the corners of the levels, m in the world */
  private val cornerX, cornerY, cornerZ, cells = new Array[Double](levels)
  /** of the finest level; with 0 it is not made */
  private var finestShare = 1.0

  /** @param height where the cells are to be, m: that of the eye, or of the smoke it looks down on
   *  @param ground under the eye, m
   *  @param texel  radians between two ways the light is read along */
  def goTo(eye: Pga3dPoint, height: Double, ground: Double, firstCell: Double, texel: Double): Unit = {
    // finer than what is seen from there it gives nothing; not at once, or the light would jump
    finestShare = 1 - MathUtil.smoothStep(SmokeGrid.fades * firstCell, SmokeGrid.isGone * firstCell, texel * Math.abs(eye.y - height))
    var cell = firstCell
    // on the ground smoke is above the eye, for who flies it is all round
    val below = 13 - 7 * MathUtil.smoothStep(100, 200, height - ground)
    for (level <- FastRange(levels)) {
      // from above the lower smoke is seen as well, and lamps are there
      val lower = Math.clamp(eye.y - height, 0.0, 10 * cell)
      // two cells under the ground: at its edge a level is not read. But `height` stays inside
      val lowest = Math.clamp(ground - 2 * cell, height - below * cell - lower, height - 4 * cell)
      cells(level) = cell
      cornerX(level) = snapped(eye.x - 30 * cell, cell)
      cornerY(level) = snapped(lowest, cell)
      cornerZ(level) = snapped(eye.z - 30 * cell, cell)
      cell *= 3
    }
  }

  private def firstMade: Int = if (finestShare == 0) 1 else 0

  def writeLevels(list: VulkanCommandList, origin: Pga3dPoint): GpuAddress[SmokeLevel] = list.write(levels) { level =>
    SmokeLevel(Pga3dVector(cornerX(level) - origin.x, cornerY(level) - origin.y, cornerZ(level) - origin.z), cells(level).toFloat, if (level == 0) finestShare.toFloat else 1)
  }

  def fillDensity(list: VulkanCommandList, data: GpuAddress[SmokeData], isTinted: Boolean): Unit = {
    list.writes(density.whole)
    val tints = tintsFor(isTinted)
    if (isTinted) list.writes(tints.whole)
    list.compute("smoke/density") { compute =>
      compute.bind(programs.density)
      for (level <- FastRange(firstMade, levels)) {
        compute.push(SmokeDensityPush(data, level, density.whole.storage, tints.whole.storage))
        compute.dispatch(SmokeNumbers.levelSide / 4, SmokeNumbers.levelSide / 4, SmokeNumbers.levelHeight / 4)
      }
    }
  }

  /** @param below the data of the environment without smoke
   *  @param lamps those of the list, anything if it is not `isLamplit` */
  def fillLight(list: VulkanCommandList, program: VulkanProgram, data: GpuAddress[SmokeData], below: GpuUntypedAddress, lamps: GpuUntypedAddress, isLamplit: Boolean, isTinted: Boolean): Unit = {
    list.writes(light.whole)
    if (isLamplit) list.writes(things.whole)
    val toThings = if (isLamplit) things else light
    list.compute("smoke/light") { compute =>
      compute.bind(program)
      for (level <- FastRange(firstMade, levels)) {
        compute.push(SmokeLightPush(data, below, density.whole.texture, light.whole.storage, lamps, toThings.whole.storage, level, if (isLamplit) 1 else 0,
          tintsFor(isTinted).whole.texture))
        compute.dispatch(SmokeNumbers.levelSide / 4, SmokeNumbers.levelSide / 4, SmokeNumbers.levelHeight / 4)
      }
    }
  }

  override def close(): Unit = scope.close()

  private def table(name: String, format: VulkanFormat): VulkanImage = {
    new VulkanImage(VulkanImageInfo(s"smoke/$name", format, width = SmokeNumbers.levelSide * 8, height = SmokeNumbers.levelSide * 2 * levels, storage = true))
  }

  /** to a corner of a block of four cells */
  private def snapped(metres: Double, cell: Double): Double = Math.floor(metres / (4 * cell)) * 4 * cell
}


private[smoke] object SmokeGrid {
  /** What is seen, in cells of the finest level: from the first on it gives way to the next one, from the second on it is not made. It is most of the price of smoke seen from above */
  private val fades = 1.2
  private val isGone = 1.4

  /** those of the usual cells end at 283 m */
  private val usualLevels = 4

  /** as many as reach as far as the smoke is drawn */
  def levelsFor(settings: SmokeSettings): Int = {
    var levels = usualLevels
    if (settings.isFar) while (30 * settings.firstCell * Math.pow(3, levels - 1) < settings.farthest) levels += 1
    levels
  }
}
