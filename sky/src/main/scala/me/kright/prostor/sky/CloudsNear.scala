package me.kright.prostor.sky

import me.kright.gametools.mathutil.MathUtil
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.{EyeField, EyeSlices, SlicedEyeField, Viewpoint}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuUntypedAddress}

/** The clouds near an eye by direction and distance, computed anew for each frame: one map for all its displays, and a coarse one for all directions. */
private[sky] final class CloudsNear(programs: CloudPrograms, field: EyeField, detail: CloudsDetail)(using VulkanDevice) extends AutoCloseable {
  import CloudsNear.*

  private val scope = new CloseableScope
  private val sliced = new SlicedEyeField(field, detail.nearTexel, slices, evenly, farthest)
  val whole: VulkanImage = table("whole", sliced.width, sliced.height)
  val volume: VulkanImage = table("volume", sliced.width / 2 * 8, sliced.height / 2 * (slices / 8))
  /** all directions: in a slice the upper half, the lower one under it */
  val around: VulkanImage = table("around", SkyNumbers.cloudSphereSide * 8, 2 * SkyNumbers.cloudSphereSide * (slices / 8))

  /** for whom [[seen]] was written, which is of the list of that moment */
  var viewpoint: Viewpoint | Null = null
  var seen: GpuUntypedAddress = GpuUntypedAddress(0)

  private val mirroredMips = new MipChain(table("mirrored", detail.side / 4, detail.side / 4, mips = 7))
  /** near and far ones in the upper half of directions, for surfaces: they have not a line of code more than under clouds */
  val mirrored: VulkanImage = mirroredMips.image
  private val mirroredTarget = mirrored.view(mips = 0 to 0)

  /** what is under the horizon, laid out as `skySeen` reads it; what is over it is not written but for some rows */
  private val underMips = new MipChain(table("under", detail.side / 2, detail.side / 4, layers = 1, mips = 5))
  val under: VulkanImage = underMips.image
  private val underTarget = under.view(mips = 0 to 0, layers = 0 to 0)

  def holdsFor(viewpoint: Viewpoint): Boolean = sliced.holdsFor(viewpoint)

  def turnTo(viewpoint: Viewpoint): Unit = sliced.turnTo(viewpoint)

  /** after [[turnTo]]; inline, for an object of it would be made each frame */
  inline def map(eye: Pga3dPoint, origin: Pga3dPoint): EyeSlices = sliced.seenFrom(eye, origin)

  /** @param air that of the frame */
  def fill(list: VulkanCommandList, field: GpuAddress[CloudField], left: GpuAddress[CloudsLeftOut], air: VulkanImage): Unit = {
    list.writes(whole.whole).writes(volume.whole).writes(around.whole).compute("clouds/near") { compute =>
      compute.bind(programs.near)
      compute.push(CloudNearPush(field, left, whole.whole.storage, volume.whole.storage, air.whole.texture, steps, fineness, longStep, isSphere = 0))
      compute.dispatch(sliced.width / 8, sliced.height / 8, 1)
      compute.push(CloudNearPush(field, left, whole.whole.storage, around.whole.storage, air.whole.texture, steps, fineness / 2, longStep * 2, isSphere = 1))
      compute.dispatch(SkyNumbers.cloudSphereSide / 8, SkyNumbers.cloudSphereSide / 4, 1)
    }
  }

  /** after [[fill]]
   *
   * @param air that of the frame */
  def fillMirrored(list: VulkanCommandList, around: GpuAddress[CloudsAround], skyData: GpuUntypedAddress, air: VulkanImage, scale: Float, skyScale: Float): Unit = {
    list.writes(mirroredTarget).writes(underTarget).compute("clouds/mirror") { compute =>
      compute.bind(programs.mirrored)
      compute.push(CloudMirroredPush(around, skyData, mirroredTarget.storage, scale, air.whole.texture, isUnder = 0))
      SkyPrograms.dispatch(compute, mirroredTarget.width, mirroredTarget.height)
      compute.push(CloudMirroredPush(around, skyData, underTarget.storage, skyScale, air.whole.texture, isUnder = 1))
      SkyPrograms.dispatch(compute, underTarget.width, underTarget.height / 2 + 32)
    }
    mirroredMips.fill(list)
    underMips.fill(list)
  }

  override def close(): Unit = scope.close()

  private def table(name: String, width: Int, height: Int, layers: Int = 0, mips: Int = 1): VulkanImage = {
    scope.addOrCloseScope(SkyPrograms.table(s"clouds/near/$name", TableSize(width, height), layers, mips = mips))
  }
}


private[sky] object CloudsNear {
  /** m, on a way that no heights end: where `cloudsMirrored` looks for a cloud */
  val pictured = 1e4
  private val slices = 32
  /** m */
  private val evenly = 60.0
  /** m: the end of the last slice; where clouds are far ones alone */
  val farthest: Double = 3000
  /** at most, for a ray */
  private val steps = 400
  /** metres of distance over a metre of a long step, a quarter of which is one inside a cloud */
  private val fineness = 48f
  /** m: the least of one */
  private val longStep = 32f

  /** m: how far near clouds go for an eye `height` metres over the sea: all the way for one in the layer or close to it, 0 for one who is far from it. The picture of far
   * ones has the rest */
  def reachAt(height: Double, base: Double, top: Double): Double = {
    val beside = Math.max(Math.max(base - height, height - top), 0)
    farthest * MathUtil.smoothStep((800 - beside) / 500)
  }

  /** m under the base, from where on clouds are seen as by one who is among them */
  val below = 800.0
}
