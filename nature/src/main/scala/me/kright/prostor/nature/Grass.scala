package me.kright.prostor.nature

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.nature.grass.{GrassFrame, GrassMaterial, GrassPresses, GrassSquares, GrassThinning}
import me.kright.prostor.scene.MaterialType
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.vulkan.VulkanBuffer
import me.kright.prostor.vulkan.struct.FixedArray

import scala.collection.immutable.ArraySeq

/** A meadow around the eye, on the turf and the heath of a [[Land]]: blades with flowers among them. The app has to know its materials, `types = Ground.types ++ Grass.types`. Closed with the app.
 *
 * @param windows of the ground it stands on; they follow before it */
final class Grass(app: ProstorApp, windows: GroundWindows, wind: Wind, startLook: GrassLook = GrassLook()) extends AutoCloseable {
  import app.given

  private val scope = app.scope(new CloseableScope)
  private val frame = scope(new VulkanBuffer[GrassFrame]("nature/grass", 1))
  private val presses = new GrassPresses
  private val pressesOfShader = FixedArray[Float, 32](presses.floats)
  private var shown: GrassSquares | Null = null
  /** of another look, that takes the place of the shown ones once it is there */
  private var next: GrassSquares | Null = null

  var look: GrassLook = startLook

  /** Grass lies at these places in the next frame, under wheels, feet, things that have fallen: bent aside from the middle of each. Of more than 8 the nearest to the eye are taken. What is higher
   * over the ground than `radius` presses it less, and not at all from the height of the grass on.
   *
   * @param radius metres */
  def press(places: FlatArray[Pga3dPoint], radius: Double): Unit = presses.add(places, radius)

  /** Once a frame, after the ground and before the draw. */
  def follow(viewpoint: Viewpoint): Unit = {
    wind.follow()
    renew()
    val eye = viewpoint.position
    val pixel = GrassThinning.pixelOf(viewpoint.sizeAngle)
    windows.grassEnd = if (shown == null) 0 else shown.nn.look.end
    val now = shown
    if (now != null) now.follow(viewpoint, pixel)
    val coming = next
    if (coming != null) coming.follow(viewpoint, pixel)

    val count = presses.choose(eye)
    val limits = windows.land.limits
    val under = windows.look
    val green = GroundLook.ownOr(look.green, under.grass)
    val dry = GroundLook.ownOr(look.dry, under.dryGrass)
    val heath = GroundLook.ownOr(look.heath, under.heath)
    app.device.uploads.write(frame.all)(_ => GrassFrame(green, look.tall.toFloat, dry, look.end.toFloat, heath, pixel.toFloat, eye.x.toFloat, eye.y.toFloat, eye.z.toFloat,
      look.flowers.toFloat, limits.rockUnder.toFloat, limits.heathFrom.toFloat, limits.sandTo.toFloat, limits.snowFrom.toFloat, windows.address, wind.address, count, pressesOfShader))
    presses.clear()
  }

  /** whether it is there, as its look says */
  def isReady: Boolean = {
    val now = shown
    next == null && (if (now == null) look.density == 0 else now.isReady && now.look.hasSameMesh(look))
  }

  private def renew(): Unit = {
    val coming = next
    if (coming != null && coming.isReady) {
      closeShown()
      shown = coming
      next = null
    }
    val last = if (next != null) next else shown
    if (look.density == 0) {
      closeShown()
      if (next != null) next.nn.close()
      next = null
    } else if (last == null || !last.look.hasSameMesh(look)) {
      if (next != null) next.nn.close()
      next = new GrassSquares(app, windows, look, frame.address)
    }
  }

  private def closeShown(): Unit = {
    val now = shown
    if (now != null) now.close()
    shown = null
  }

  override def close(): Unit = {
    windows.grassEnd = 0
    closeShown()
    if (next != null) next.nn.close()
    next = null
    scope.close()
  }
}


object Grass {
  val types: ArraySeq[MaterialType[?]] = ArraySeq(GrassMaterial.materialType)
}
