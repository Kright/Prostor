package me.kright.prostor.nature

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.model.LinearColor
import me.kright.prostor.nature.ground.{GroundEye, WindowImages, WindowJob, WindowLevel, WindowReaches, WindowRoom}
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.vulkan.VulkanBuffer
import me.kright.prostor.vulkan.struct.{FixedArray, GpuAddress}

/** A [[Land]] on the card, fine near the eye and coarse far from it, for all that is drawn on it. Counted by the executor of the app, never by the loop: what is late is seen
 * coarser. A run without a window waits for it, so its pictures are the same each time. Closed with the app. */
final class GroundWindows(app: ProstorApp, val land: Land) extends AutoCloseable {
  import app.given
  import GroundWindows.*

  private val isAtOnce = app.headless != null && app.headless.loadsAtOnce
  private val scope = new CloseableScope
  private val images = scope(new WindowImages)
  private val view = scope(new VulkanBuffer[GroundView]("ground/view", 1))
  private val levels = Array.tabulate(WindowLevel.count)(new WindowLevel(land, _, images))
  private val job = new WindowJob(levels)
  scope.onClose(job.stop())
  app.scope(this)
  private val rooms = Array.fill(WindowLevel.count)(new WindowRoom)
  private val reaches = new WindowReaches
  private val ofShader = FixedArray[Float, 9](reaches.floats)
  private val whole = new Array[Double](WindowLevel.count)
  private val eye = new GroundEye(land)

  /** for the parameters of a [[me.kright.prostor.scene.MaterialType]], which reads it by [[NatureGlsl.ground]] */
  val address: GpuAddress[GroundView] = view.address

  /** see [[GroundView]] */
  private[nature] var grassEnd = 0.0
  private[nature] var crowns = LinearColor.black
  private[nature] var woodsEnd = 0.0
  private[nature] var crownMap: Int = GroundWindows.noCrownMap
  /** of the ground that is drawn: what lies on it has its colours */
  private[nature] var look: GroundLook = GroundLook.usual

  /** Once a frame, before what is drawn on it. */
  def follow(viewpoint: Viewpoint): Unit = {
    eye.follow(viewpoint.position, app.dt, isAtOnce)
    if (job.isIdle) {
      settle()
      if (plan()) job.begin(if (isAtOnce) _.run() else app.executor)
      if (isAtOnce) settle()
    } else settle()

    for (level <- whole.indices) whole(level) = rooms(level).around(eye.x / WindowLevel.texelOf(level), eye.z / WindowLevel.texelOf(level)) * WindowLevel.texelOf(level)
    reaches.follow(whole, share = if (isAtOnce) 1 else 1 - Math.exp(-app.dt / fadeIn))
    app.device.uploads.write(view.all)(_ => viewFrom(eye.x, eye.z, eye.lift, grassEnd, crowns, woodsEnd, ofShader, crownMap))
  }

  /** whether the ground is as fine as it will be */
  def isReady: Boolean = {
    var level = 0
    while (level < levels.length && (!isWanted(level) || reaches(level) > 0.9 * WindowReaches.nominal(level))) level += 1
    level == levels.length
  }

  /** metres to which cells of this size are drawn, by [[distance]] */
  private[nature] def reach(level: Int): Double = reaches(level)

  /** metres from the eye to the nearest place of a square, as shaders count it: along x or z, or up, whichever is more */
  private[nature] def distance(x: Double, z: Double, side: Double): Double =
    Math.max(eye.lift, Math.max(Math.max(x - eye.x, eye.x - x - side), Math.max(z - eye.z, eye.z - z - side)))

  /** metres, at a texel within the reach of its level. Asking the land for them took the loop up to 5 ms in a frame of a Steam Deck, while the JVM was warming up */
  private[nature] def heightOf(level: Int, column: Int, row: Int): Float = levels(level).whole(column, row)

  /** metres from a place to the nearest one that a window does not have, along x or z, below zero outside of it */
  private[nature] def around(level: Int, x: Double, z: Double): Double = {
    val texel = WindowLevel.texelOf(level)
    rooms(level).around(x / texel, z / texel) * texel
  }

  /** for a shader that reads this window alone, wherever the eye is: of places nearer to (x, z) than [[WindowReaches.nominal]] */
  private[nature] def viewOf(level: Int, x: Double, z: Double): GroundView =
    viewFrom(x, z, lift = 0, grassEnd = 0, crowns = LinearColor.black, woodsEnd = 0, FixedArray[Float, 9](Array.tabulate(WindowLevel.count)(i => if (i < level) 0f else Float.MaxValue)), GroundWindows.noCrownMap)

  private def viewFrom(x: Double, z: Double, lift: Double, grassEnd: Double, crowns: LinearColor, woodsEnd: Double, reaches: FixedArray[Float, 9], crownMap: Int): GroundView =
    GroundView(images.heights.whole.textureArray, images.looks.whole.textureArray, images.marks.whole.textureArray, Math.max(land.water, GroundWindows.dry).toFloat,
      x.toFloat, z.toFloat, lift.toFloat, grassEnd.toFloat, crowns, woodsEnd.toFloat, reaches, crownMap)

  /** the layers the job is done with are all there */
  private def settle(): Unit = {
    var level = 0
    while (level < levels.length) {
      if (job.isMoving(level) && job.isDone(level)) {
        rooms(level).stand(job.columns(level), job.rows(level))
        job.isMoving(level) = false
      }
      level += 1
    }
  }

  /** @return whether a window has to move */
  private def plan(): Boolean = {
    var isAny = false
    var level = 0
    while (level < levels.length) {
      val texel = WindowLevel.texelOf(level)
      val ahead = 0.5 * WindowReaches.patchOf(level)
      val x = (eye.x + Math.clamp(eye.speedX * lead, -ahead, ahead)) / texel
      val z = (eye.z + Math.clamp(eye.speedZ * lead, -ahead, ahead)) / texel
      if (isWanted(level) && !rooms(level).isAround(x, z)) {
        job.columns(level) = firstOf(x)
        job.rows(level) = firstOf(z)
        job.isMoving(level) = true
        rooms(level).leave(job.columns(level), job.rows(level))
        isAny = true
      }
      level += 1
    }
    isAny
  }

  /** from high up the finest are not seen */
  private def isWanted(level: Int): Boolean = eye.lift < 1.25 * WindowReaches.nominal(level)

  override def close(): Unit = scope.close()
}


object GroundWindows {
  /** seconds in which finer ground comes in */
  private inline val fadeIn = 0.15
  /** metres, for a land without water: shaders count on with it */
  private inline val dry = -1e6
  /** seconds that a window goes ahead of the eye */
  private inline val lead = 0.3

  private[nature] inline val noCrownMap = -1

  private def firstOf(middle: Double): Int = Math.round(middle / WindowLevel.step).toInt * WindowLevel.step - WindowLevel.side / 2
}
