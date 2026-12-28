package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.nature.plant.{WoodsPlan, WoodsShown}
import me.kright.prostor.scene.MaterialType
import me.kright.prostor.view.Viewpoint

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Trees and bushes where the cover of a [[Land]] asks for them, drawn around the eye. The app has to know their material: `types = Woods.types`. Closed with the app.
 *
 * [[near]] and [[push]] are for any thread and answer from the start, for what is not drawn too.
 *
 * @param startWind that moves them; null for one of their own
 * @param ground    of the same land, followed before them: with it a wood is dark inside */
final class Woods(app: ProstorApp, val land: Land, startLook: WoodsLook = WoodsLook(), startWind: Wind | Null = null, ground: GroundWindows | Null = null) extends AutoCloseable {
  val wind: Wind = if (startWind == null) new Wind(app) else startWind
  private val grown = mutable.HashMap.empty[PlantKind, ArraySeq[LoadedModel]]
  @volatile private var plan = new WoodsPlan(land, startLook)
  private var shown: WoodsShown | Null = null
  /** it is drawn beside the one before until all of it stands */
  private var coming: WoodsShown | Null = null
  app.scene.reserve(Woods.objects)
  app.scope(this)
  show()

  def look: WoodsLook = plan.look

  /** Between two frames. [[near]] tells of the new wood at once, the old one is seen until the new one is there. */
  def look_=(value: WoodsLook): Unit = if (value != look) {
    plan = new WoodsPlan(land, value)
    show()
  }

  /** Once a frame, before the draw. */
  def follow(viewpoint: Viewpoint): Unit = {
    wind.follow()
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
        forgetOthers(next.plan)
      }
    }
  }

  /** whether all to the end stands there */
  def isReady: Boolean = {
    val drawn = shown
    coming == null && drawn != null && drawn.isReady
  }

  /** What has its foot within `radius` metres, whatever the height, bushes too. */
  inline def near(x: Double, z: Double, radius: Double)(inline take: Plant => Unit): Unit = {
    plants.blocks.around(x, z, radius) { plant =>
      val byX = plant.place.x - x
      val byZ = plant.place.z - z
      if (byX * byX + byZ * byZ <= radius * radius) take(plant)
    }
  }

  /** Out of the trunks of trees, for who walks: level, and no farther than the bark.
   *
   * @param radius of the one who walks, metres */
  def push(place: Pga3dPoint, radius: Double = 0.3): Pga3dPoint = {
    var x = place.x
    var z = place.z
    near(place.x, place.z, radius + Woods.widest) { plant =>
      val least = radius + plant.trunkRadius
      val byX = x - plant.place.x
      val byZ = z - plant.place.z
      val far = Math.hypot(byX, byZ)
      if (far < least && !plant.kind.isLow && place.y < plant.place.y + plant.height && place.y > plant.place.y - 3) {
        x = if (far > 1e-9) plant.place.x + byX * least / far else plant.place.x + least
        z = if (far > 1e-9) plant.place.z + byZ * least / far else plant.place.z
      }
    }
    if (x == place.x && z == place.z) place else Pga3dPoint(x, place.y, z)
  }

  private[nature] def plants: WoodsPlan = plan

  private def show(): Unit = {
    if (coming != null) coming.nn.close()
    coming = new WoodsShown(app, plan, wind, ground, grown)
  }

  private def forgetOthers(drawn: WoodsPlan): Unit = {
    val kept = drawn.look.kinds.map(_._1).toSet
    for (kind <- grown.keys.toArray if !kept(kind)) grown.remove(kind).foreach(_.foreach(_.close()))
  }

  override def close(): Unit = {
    if (coming != null) coming.nn.close()
    if (shown != null) shown.nn.close()
    coming = null
    shown = null
    grown.values.foreach(_.foreach(_.close()))
    grown.clear()
  }
}


object Woods {
  val types: ArraySeq[MaterialType[?]] = Plants.types

  /** Room for them in the scene from the start, 100 bytes each and 64 more a display and frame in flight. Where the cover is 1 everywhere there are 480 000 */
  private inline val objects = 260_000
  /** metres that a trunk may have */
  private[nature] inline val widest = 1.5
}
