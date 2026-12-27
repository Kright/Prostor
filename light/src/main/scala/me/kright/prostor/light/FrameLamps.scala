package me.kright.prostor.light

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.GpuPlaces.wholeMetres
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.light.lamp.{LampGridPair, LampGridRow}
import me.kright.prostor.scene.{FrameLight, SceneLighting}
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuUntypedAddress}

/** The lamps of one list, for a scene made with [[LampLighting]] and for [[FarLamps]]. Kept by a program and written anew for each list and
 * each viewpoint. */
final class FrameLamps extends FrameLight {
  override def lighting: SceneLighting = LampLighting

  /** Where lamps that stand shine and where those that move do, by the numbers of [[write]]; a lamp in neither is seen and lights nothing.
   * Another grid may take the place of one between frames: that of many lamps can be filled and updated on another thread. */
  var still: LampGrid = new LampGrid
  var moving: LampGrid = new LampGrid(LampGrid.roomOfMoving)

  /** has filled `still` and keeps it on the GPU; null where the grid is filled and written here */
  private[light] var others: LampGridPair | Null = null
  private[light] var written: GpuAddress[LampList] = GpuAddress(0)
  private[light] var count = 0
  /** of [[written]] */
  private var writtenFrom = Pga3dPoint(0, 0, 0)

  /** @param lampPixels a lens as many pixels across, or fewer, is a point alone, one of twice as many no point yet; 0 for no points at all
   *  @param sun        after its `write`; null for a sun without shadows
   *  @param maps       after its `write`, by these grids; null for lamps without shadows
   *  @param nextInLens by the number of a lamp that of the next one with the same lens, which glows by their sum, -1 after the last; null if no two lamps have one
   *  @param lamp       by the number that [[me.kright.prostor.scene.Scene.lens]] calls it */
  inline def write(list: VulkanCommandList, viewpoint: Viewpoint, count: Int, lampPixels: Double = 4, sun: SunMaps | Null = null, maps: LampMaps | Null = null,
                   nextInLens: Array[Int] | Null = null)(inline lamp: Int => LampRow): Unit = {
    take(list, viewpoint.origin, list.write(count)(lamp), count, lampPixels, sun, maps, nextInLens)
  }

  /** the step of [[write]], which is inline
   *
   * @param origin of the viewpoint, in whole metres */
  def take(list: VulkanCommandList, origin: Pga3dPoint, lamps: GpuAddress[LampRow], count: Int, lampPixels: Double, sun: SunMaps | Null, maps: LampMaps | Null,
           nextInLens: Array[Int] | Null): Unit = {
    val end = Math.max(still.end, moving.end)
    if (end > count) throw new IllegalArgumentException(s"the lamp ${end - 1} is in a grid and $count lamps are written")
    if (sun != null) sun.requireWritten(list)
    if (maps != null) maps.requireWritten(list)

    update(origin)
    val ofStill = if (still.end == 0) GpuAddress[LampGridRow](lamps.bits) else if (others != null) others.nn.write(list, origin) else still.write(list, origin)
    val ofMoving = if (moving.end > 0) moving.write(list, origin) else GpuAddress[LampGridRow](lamps.bits)
    val sunLight = if (sun == null) -1 else sun.light
    val mapped = if (maps == null || maps.count == 0) null else maps
    val sunRow = if (sunLight < 0) lamps.bits else sun.nn.written.bits
    written = list.write(LampList(origin.wholeMetres, count, lamps, ofStill, ofMoving, GpuUntypedAddress(sunRow), sunLight, lampPixels.toFloat,
      grids = (if (still.end > 0) 1 else 0) | (if (moving.end > 0) 2 else 0),
      mapped = if (mapped == null) 0 else mapped.count,
      maps = if (mapped == null) GpuAddress(lamps.bits) else mapped.rows.written,
      nextInLens = if (nextInLens == null) GpuAddress(lamps.bits) else list.write(count)(i => nextInLens(i)),
      samplings = if (mapped == null) GpuAddress(lamps.bits) else mapped.rows.samplings,
      boxes = if (mapped == null) GpuAddress(lamps.bits) else mapped.rows.boxRows,
      boxMaps = if (mapped == null) GpuAddress(lamps.bits) else mapped.rows.boxMaps,
      areLensesShared = if (nextInLens == null) 0 else 1))
    this.count = count
    writtenFrom = origin
  }

  private[light] def update(origin: Pga3dPoint): Unit = {
    if (others == null) still.update(origin)
    moving.update(origin)
  }

  override def address: GpuUntypedAddress = written.untyped

  override def requireFor(viewpoint: Viewpoint): Unit = {
    if (viewpoint.origin != writtenFrom) throw new IllegalArgumentException(s"the light of lamps was written from the origin $writtenFrom, the view has ${viewpoint.origin}: write it anew or see Viewpoint.withOriginOf")
  }
}
