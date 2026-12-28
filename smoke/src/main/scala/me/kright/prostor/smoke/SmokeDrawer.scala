package me.kright.prostor.smoke

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.{DirectionalLight, EyeField, Viewpoint}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuSampler, GpuUntypedAddress}

/** The puffs as one viewpoint sees them, and the tables of it. */
private[smoke] final class SmokeDrawer(motion: SmokeMotion, programs: SmokePrograms, noise: SmokeNoise, hasLamps: Boolean)(using device: VulkanDevice) extends AutoCloseable {
  private val rows = new PuffRows(motion)
  private val cabins = new CabinRows(motion)
  private var madeGrid: SmokeGrid | Null = null
  private var columns: SmokeColumns | Null = null
  private val linear: GpuSampler = device.samplers(VulkanSamplerInfo(VulkanFilter.Linear, VulkanWrap.ClampToEdge, VulkanWrap.ClampToEdge))

  /** of the last [[write]] */
  private var data: GpuAddress[SmokeData] = GpuAddress(0)
  private var below: GpuUntypedAddress = GpuUntypedAddress(0)
  /** whether the tables are not filled yet for what [[write]] has told */
  var isWaiting: Boolean = false
  private var isLamplit, isFar = false

  /** of the last [[write]] */
  def grid: SmokeGrid = madeGrid.nn

  /** After it the tables are to be filled by [[fill]], if it [[isWaiting]].
   *
   * @param below the data of the environment without smoke, and `sun` its first light
   * @return a [[SmokeSeen]], or its beginning if there is no smoke */
  def write(list: VulkanCommandList, viewpoint: Viewpoint, settings: SmokeSettings, below: GpuUntypedAddress, sun: DirectionalLight): GpuUntypedAddress = {
    isWaiting = false
    isFar = settings.isFar
    isLamplit = hasLamps && settings.lamps
    val eye = viewpoint.position
    rows.gather(eye, settings.farthest, settings.texel)
    if (rows.size == 0) return list.write(NoSmokeSeen(below, count = 0)).untyped

    val origin = viewpoint.origin
    val columns = columnsFor(viewpoint, settings)
    val grid = gridFor(settings)
    val ground = motion.air.ground.heightAt(eye.x, eye.z)
    grid.goTo(eye, rows.heightOfSmoke, ground, settings.firstCell, SmokeColumns.waysTexels * settings.texel)
    columns.turnTo(viewpoint)
    val levels = grid.writeLevels(list, origin)
    cabins.gather(eye)
    val isTinted = if (rows.isTinted) 1 else 0
    data = list.write(SmokeData(rows.write(list, origin), unlike = settings.hue.unlike, cells = SmokeCells(levels, linear, grid.levels),
      low = near(rows.low, origin), count = rows.size, high = near(rows.high, origin), ground = (ground - origin.y).toFloat,
      toSun = sun.towards, sun = sun.illuminance, cabinCount = cabins.size, map = columns.map(eye, origin), cabins = cabins.write(list, origin), isTinted = isTinted))
    this.below = below
    isWaiting = true
    GpuUntypedAddress(list.write(SmokeSeen(below, rows.size, columns.whole.whole.texture, columns.volume.whole.texture,
      grid.light.whole.texture, if (settings.castsShadow) 1 else 0, grid.density.whole.texture, cells = SmokeCells(levels, linear, grid.levels), map = columns.map(eye, origin),
      low = near(rows.low, origin), things = grid.things.whole.texture, high = near(rows.high, origin), isShaded = if (isLamplit) 1 else 0,
      toSun = sun.towards, tints = grid.tintsFor(rows.isTinted).whole.texture, sun = sun.illuminance, isTinted = isTinted, evenness = rows.evenness.toFloat, unlike = settings.hue.unlike)).bits)
  }

  /** without lamps */
  def fill(list: VulkanCommandList): Unit = fill(list, lamps = below)

  /** @param lamps those of the list, anything for smoke without them */
  def fill(list: VulkanCommandList, lamps: GpuUntypedAddress): Unit = {
    isWaiting = false
    noise.prepare(list)
    val lit = programs.lit(isFar)
    grid.fillDensity(list, data, rows.isTinted)
    grid.fillLight(list, lit.light, data, below, lamps, isLamplit, rows.isTinted)
    columns.nn.fill(list, lit.columns, data, below, grid, isLamplit, rows.isTinted, noise)
  }

  override def close(): Unit = {
    val made = columns
    if (made != null) made.close()
    val cells = madeGrid
    if (cells != null) cells.close()
  }

  /** inline, for an object of it would be made each frame */
  private inline def near(place: MutableVector, origin: Pga3dPoint): Pga3dVector = Pga3dVector(place.x - origin.x, place.y - origin.y, place.z - origin.z)

  private def gridFor(settings: SmokeSettings): SmokeGrid = {
    val before = madeGrid
    val levels = SmokeGrid.levelsFor(settings)
    if (before != null && before.levels == levels) return before

    val made = new SmokeGrid(programs, hasLamps, levels)
    madeGrid = made
    if (before != null) before.close()
    made
  }

  private def columnsFor(viewpoint: Viewpoint, settings: SmokeSettings): SmokeColumns = {
    val before = columns
    if (before != null && before.isFor(viewpoint, settings)) return before

    val made = new SmokeColumns(programs, new EyeField(viewpoint), settings)
    columns = made
    if (before != null) before.close()
    made
  }
}
