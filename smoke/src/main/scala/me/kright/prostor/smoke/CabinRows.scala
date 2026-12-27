package me.kright.prostor.smoke

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.GpuAddress

/** The cabins nearest to an eye, those of cars farther away are filled with smoke that nobody sees there. */
private[smoke] final class CabinRows(motion: SmokeMotion) {
  private val nearest = new Array[SmokeBody | Null](SmokeNumbers.mostCabins)

  /** as many as there are for this eye */
  var size = 0

  def gather(eye: Pga3dPoint): Unit = {
    size = 0
    for (i <- FastRange(motion.air.bodies.length)) {
      val body = motion.air.bodies(i)
      if (body.hasCabin) add(body, eye)
    }
  }

  def write(list: VulkanCommandList, origin: Pga3dPoint): GpuAddress[SmokeCabin] = {
    // a shader is not given an address of nothing
    if (size == 0) list.write(1)(_ => CabinRows.none) else list.write(size)(i => nearest(i).nn.cabinFrom(origin))
  }

  private def add(body: SmokeBody, eye: Pga3dPoint): Unit = {
    var at = size
    while (at > 0 && nearest(at - 1).nn.squareFrom(eye) > body.squareFrom(eye)) {
      if (at < SmokeNumbers.mostCabins) nearest(at) = nearest(at - 1)
      at -= 1
    }
    if (at < SmokeNumbers.mostCabins) {
      nearest(at) = body
      size = Math.min(size + 1, SmokeNumbers.mostCabins)
    }
  }
}


private object CabinRows {
  private val none = SmokeCabin(Pga3dVector.zero, 0, Pga3dVector.zero, 0, Pga3dVector.zero, 0, Pga3dVector.zero)
}
