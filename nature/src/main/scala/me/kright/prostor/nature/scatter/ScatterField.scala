package me.kright.prostor.nature.scatter

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.nature.{GroundView, GroundWindows}
import me.kright.prostor.scene.SceneModel
import me.kright.prostor.vulkan.VulkanBuffer
import me.kright.prostor.vulkan.struct.GpuAddress

/** Draws a [[ScatterLayer]] around the eye. Squares are counted by the executor of the app; a run without a window waits for them. */
private[nature] final class ScatterField(app: ProstorApp, val layer: ScatterLayer, modelCount: Int) extends AutoCloseable {
  import app.given
  import ScatterField.*

  private val isAtOnce = app.headless != null && app.headless.loadsAtOnce
  private val rings = Array.tabulate(Thinning.classes.size)(new ScatterRing(layer, _, modelCount))
  private val eye = new VulkanBuffer[ScatterEye]("nature/eye", 1)

  /** for the parameters of what stands here, by [[Thinning.glsl]] */
  val address: GpuAddress[ScatterEye] = eye.address

  /** of the ground, or of any buffer in its place: an address of none is refused, though no shader reads it */
  def addressOf(ground: GroundWindows | Null): GpuAddress[GroundView] = if (ground == null) GpuAddress(eye.address.bits) else ground.address

  /** Once a frame, before the draw.
   *
   * @param models all of the layer */
  def follow(models: Array[SceneModel], x: Double, z: Double): Unit = {
    app.device.uploads.write(eye.all)(_ => ScatterEye(x.toFloat, z.toFloat, layer.end.toFloat, if (layer.rule.isMarked) 1 else 0))
    var i = 0
    while (i < rings.length) {
      rings(i).follow(app.scene, x, z)
      i += 1
    }
    if (isAtOnce) standAll(models)
    else {
      var left = perFrame
      i = 0
      while (i < rings.length) {
        left = rings(i).stand(app.scene, models, left, isInOrder = false)
        i += 1
      }
      begin(atOnce)
    }
  }

  private def standAll(models: Array[SceneModel]): Unit = {
    begin(Int.MaxValue)
    var i = 0
    while (i < rings.length) {
      if (rings(i).isReady) i += 1
      else if (rings(i).stand(app.scene, models, Int.MaxValue, isInOrder = true) == Int.MaxValue) Thread.sleep(0, 100_000)
    }
  }

  /** @param most of squares at once */
  private def begin(most: Int): Unit = {
    var busy = 0
    var i = 0
    while (i < rings.length) {
      busy += rings(i).begin(app.executor, most - busy)
      i += 1
    }
  }

  def isReady: Boolean = {
    var i = 0
    while (i < rings.length && rings(i).isReady) i += 1
    i == rings.length
  }

  /** before the scene */
  override def close(): Unit = {
    rings.foreach(_.leave(app.scene))
    eye.close()
  }
}


private[nature] object ScatterField {
  /** things that come in one frame: 100 000 took 0.8 ms */
  private inline val perFrame = 4000
  /** squares that are counted at once */
  private val atOnce = Math.clamp(Runtime.getRuntime.availableProcessors / 4, 1, 8)
}
