package me.kright.prostor.smoke

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.{EyeField, EyeSlices, SlicedEyeField, Viewpoint}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuUntypedAddress}

/** What is before the displays of an eye, by direction and by distance: one map for all of them. */
private[smoke] final class SmokeColumns(programs: SmokePrograms, field: EyeField, settings: SmokeSettings)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val texel = settings.texel
  private val slices = SmokeColumns.slicesOf(settings)
  private val sliced = new SlicedEyeField(field, texel, slices, SmokeColumns.evenly, SmokeColumns.endOf(settings, slices))
  private val width = sliced.width
  private val height = sliced.height
  /** the light of the cells along the ways, by slice */
  private val ways: VulkanImage = scope.addOrCloseScope(SmokeColumns.table("ways", width / SmokeColumns.waysTexels * 8, height / SmokeColumns.waysTexels * Math.ceilDiv(slices, 8)))
  val whole: VulkanImage = scope.addOrCloseScope(SmokeColumns.table("whole", width, height))
  val volume: VulkanImage = scope.addOrCloseScope(SmokeColumns.table("volume", width / 2 * 8, height / 2 * Math.ceilDiv(slices, 8)))

  /** whether this is what they ask for */
  def isFor(viewpoint: Viewpoint, wanted: SmokeSettings): Boolean = wanted.texel == texel && wanted.slices == settings.slices && wanted.farthest == settings.farthest && sliced.holdsFor(viewpoint)

  def turnTo(viewpoint: Viewpoint): Unit = sliced.turnTo(viewpoint)

  /** after [[turnTo]]; inline, for an object of it would be made each frame */
  inline def map(eye: Pga3dPoint, origin: Pga3dPoint): EyeSlices = sliced.seenFrom(eye, origin)

  /** @param program of the columns
   *  @param below   the data of the environment without smoke */
  def fill(list: VulkanCommandList, program: VulkanProgram, data: GpuAddress[SmokeData], below: GpuUntypedAddress, grid: SmokeGrid, isLamplit: Boolean, isTinted: Boolean, noise: SmokeNoise): Unit = {
    list.writes(ways.whole).compute("smoke/ways") { compute =>
      compute.bind(programs.ways)
      compute.push(SmokeWaysPush(data, grid.light.whole.texture, ways.whole.storage, grid.things.whole.texture, if (isLamplit) 1 else 0))
      compute.dispatch(Math.ceilDiv(width, 32), Math.ceilDiv(height, 32), slices)
    }
    list.writes(whole.whole).writes(volume.whole).compute("smoke/columns") { compute =>
      compute.bind(program)
      compute.push(SmokeColumnsPush(data, whole.whole.storage, volume.whole.storage, ways.whole.texture, noise.image.whole.textureArray, noise.sampler,
        grid.tintsFor(isTinted).whole.texture, below))
      compute.dispatch(width / 8, height / 8, 1)
    }
  }

  override def close(): Unit = scope.close()
}


private[smoke] object SmokeColumns {
  /** of the map, that one of the light by slice is wide */
  val waysTexels = 4

  /** m: up to here the slices are about even */
  private val evenly = 1.6

  /** all are cut as those up to 280 m, so that near smoke is the same however far it is drawn */
  private def slicesOf(settings: SmokeSettings): Int =
    Math.ceil(settings.slices * Math.log(1 + settings.farthest / evenly) / Math.log(1 + SmokeSettings.usualFarthest / evenly) - 1e-9).toInt

  /** of the last slice, m */
  private def endOf(settings: SmokeSettings, slices: Int): Double =
    if (slices == settings.slices) SmokeSettings.usualFarthest
    else evenly * (Math.pow(1 + SmokeSettings.usualFarthest / evenly, slices.toDouble / settings.slices) - 1)

  private def table(name: String, width: Int, height: Int)(using VulkanDevice): VulkanImage = {
    new VulkanImage(VulkanImageInfo(s"smoke/$name", VulkanFormat.Rgba16Float, width, height, storage = true))
  }
}
