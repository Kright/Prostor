package me.kright.prostor.nature

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.nature.stone.{StoneMaterial, StonesPlan, StonesShown}
import me.kright.prostor.scene.MaterialType
import me.kright.prostor.view.Viewpoint

import scala.collection.immutable.ArraySeq

/** Stones on a [[Land]], drawn around the eye. The app has to know their material: `types = Stones.types`. Closed with the app. [[near]] is for any thread and answers from the start.
 *
 * @param ground of the same land, followed before them: with it those in a wood are dark */
final class Stones(app: ProstorApp, val land: Land, startLook: StonesLook = StonesLook(), ground: GroundWindows | Null = null) extends AutoCloseable {
  @volatile private var plan = new StonesPlan(land, startLook)
  private var shown: StonesShown | Null = null
  /** it is drawn beside the one before until all of it lies there */
  private var coming: StonesShown | Null = null
  private var isReserved = false
  app.scope(this)
  show()

  def look: StonesLook = plan.look

  /** Between two frames. [[near]] tells of the new stones at once, the old ones are seen until the new ones are there. */
  def look_=(value: StonesLook): Unit = if (value != look) {
    plan = new StonesPlan(land, value)
    show()
  }

  /** Once a frame, before the draw. */
  def follow(viewpoint: Viewpoint): Unit = {
    val x = viewpoint.position.x
    val z = viewpoint.position.z
    val before = shown
    if (before != null) before.follow(x, z)
    val next = coming
    if (next != null) {
      next.follow(x, z)
      if (before == null || next.isReady) {
        if (before != null) before.close()
        shown = next
        coming = null
      }
    }
  }

  /** whether all to the end lie there */
  def isReady: Boolean = {
    val drawn = shown
    coming == null && (if (drawn == null) look.density == 0 else drawn.isReady)
  }

  /** Whose middle is within `radius` metres, whatever the height. */
  inline def near(x: Double, z: Double, radius: Double)(inline take: Stone => Unit): Unit = {
    stones.blocks.around(x, z, radius) { stone =>
      val byX = stone.place.x - x
      val byZ = stone.place.z - z
      if (byX * byX + byZ * byZ <= radius * radius) take(stone)
    }
  }

  private[nature] def stones: StonesPlan = plan

  private def show(): Unit = {
    if (coming != null) coming.nn.close()
    coming = null
    if (look.density > 0) {
      if (!isReserved) app.scene.reserve(Stones.objects)
      isReserved = true
      coming = new StonesShown(app, plan, ground)
    } else if (shown != null) {
      shown.nn.close()
      shown = null
    }
  }

  override def close(): Unit = {
    if (coming != null) coming.nn.close()
    if (shown != null) shown.nn.close()
    coming = null
    shown = null
  }
}


object Stones {
  val types: ArraySeq[MaterialType[?]] = ArraySeq(StoneMaterial.materialType)

  /** room for them in the scene */
  private inline val objects = 20_000
}
