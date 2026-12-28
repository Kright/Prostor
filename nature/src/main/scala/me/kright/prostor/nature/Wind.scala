package me.kright.prostor.nature

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.vulkan.VulkanBuffer
import me.kright.prostor.vulkan.struct.GpuAddress

/** Wind over a land, one for all that it moves; to be changed at any time. Its gusts go with it. Closed with the app.
 *
 * @param x    metres a second, where it blows to
 * @param pace seconds that go by for all that it moves in one of the app: 0 for a pause */
final class Wind(app: ProstorApp, var x: Double = 3, var z: Double = 1.5, var pace: Double = 1) {
  import app.given
  import Wind.*

  private val view = app.scope(new VulkanBuffer[WindView]("nature/wind", 1))
  /** metres that the gusts have gone, within one [[period]] */
  private var goneX, goneZ = 0.0
  private var passed = 0.0
  private var frame = app.frameNumber
  send()

  /** for the parameters of a [[me.kright.prostor.scene.MaterialType]], which reads it by [[NatureGlsl.wind]] */
  val address: GpuAddress[WindView] = view.address

  /** of its own time, at its [[pace]] */
  def seconds: Double = passed

  /** Once a frame, by each that it moves: the first of them does it. */
  def follow(): Unit = {
    if (frame != app.frameNumber) {
      frame = app.frameNumber
      val dt = pace * app.dt
      passed += dt
      goneX = (goneX + x * dt) % period
      goneZ = (goneZ + z * dt) % period
      send()
    }
  }

  private def send(): Unit = app.device.uploads.write(view.all)(_ => WindView(x.toFloat, z.toFloat, goneX.toFloat, goneZ.toFloat, passed.toFloat))
}


object Wind {
  /** metres after which gusts repeat */
  private[nature] inline val period = 512
}
