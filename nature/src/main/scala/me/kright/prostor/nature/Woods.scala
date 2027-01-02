package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.LinearColor
import me.kright.prostor.nature.plant.{CrownMap, WoodsShown}
import me.kright.prostor.scene.MaterialType
import me.kright.prostor.view.Viewpoint

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Trees and bushes where the cover of a [[Land]] asks for them, drawn around the eye. The app has to know their material: `types = Woods.types`. Closed with the app.
 *
 * [[plan]], [[near]] and [[push]] are for any thread and answer from the start, for what is not drawn too.
 *
 * @param startWind that moves them; null for one of their own
 * @param ground    of the same land, followed before them: with it a wood is dark inside, and beyond the end of the trees the ground has the look of their crowns */
final class Woods(app: ProstorApp, val land: Land, startLook: WoodsLook = WoodsLook(), startWind: Wind | Null = null, ground: GroundWindows | Null = null) extends AutoCloseable {
  val wind: Wind = if (startWind == null) new Wind(app) else startWind
  private val eye = new PlantsEye(app)
  private val grown = mutable.HashMap.empty[PlantKind, ArraySeq[LoadedModel]]
  @volatile private var planned = new WoodsPlan(land, startLook)
  private var shown: WoodsShown | Null = null
  /** it is drawn beside the one before until all of it stands */
  private var coming: WoodsShown | Null = null
  /** of the shown one, from the first that has other kinds at other places */
  private var crownMap: CrownMap | Null = null
  app.scene.reserve(Woods.objects)
  app.scope(this)
  show()

  def look: WoodsLook = plan.look

  /** where all of it stands: another one after another look */
  def plan: WoodsPlan = planned

  /** Between two frames. [[near]] tells of the new wood at once, the old one is seen until the new one is there. */
  def look_=(value: WoodsLook): Unit = if (value != look) {
    planned = new WoodsPlan(land, value)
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
        eye.detail = next.plan.look.detail
        forgetOthers(next.plan)
      }
    }
    eye.follow(viewpoint)
    if (ground != null) tell(ground, shown, x, z)
  }

  /** the ground is drawn as crowns where these end */
  private def tell(windows: GroundWindows, drawn: WoodsShown | Null, x: Double, z: Double): Unit = {
    val crowns = if (drawn == null) null else drawn.plan.crowns
    val isByPlace = crowns != null && drawn.nn.plan.look.isByPlace
    if (isByPlace) {
      if (crownMap == null) crownMap = new CrownMap(app)
      crownMap.nn.follow(drawn.nn.plan, x, z)
    }
    windows.crownMap = if (isByPlace) crownMap.nn.texture.index else GroundWindows.noCrownMap
    windows.woodsEnd = if (crowns == null) 0 else drawn.nn.plan.look.end
    windows.crowns = if (crowns == null) LinearColor.black else crowns
  }

  /** whether all to the end stands there */
  def isReady: Boolean = {
    val drawn = shown
    coming == null && drawn != null && drawn.isReady && (crownMap == null || !drawn.plan.look.isByPlace || crownMap.nn.isReady)
  }

  /** [[WoodsPlan.near]] of its plan. */
  inline def near(x: Double, z: Double, radius: Double)(inline take: Plant => Unit): Unit = plan.near(x, z, radius)(take)

  /** [[WoodsPlan.push]] of its plan. */
  def push(place: Pga3dPoint, radius: Double = 0.3): Pga3dPoint = plan.push(place, radius)

  private def show(): Unit = {
    if (coming != null) coming.nn.close()
    coming = new WoodsShown(app, plan, wind, eye, ground, grown)
  }

  private def forgetOthers(drawn: WoodsPlan): Unit = {
    val kept = drawn.look.kinds.map(_._1).toSet
    for (kind <- grown.keys.toArray if !kept(kind)) grown.remove(kind).foreach(_.foreach(_.close()))
  }

  override def close(): Unit = {
    if (ground != null) tell(ground, null, 0, 0)
    if (coming != null) coming.nn.close()
    if (shown != null) shown.nn.close()
    if (crownMap != null) crownMap.nn.close()
    coming = null
    shown = null
    crownMap = null
    grown.values.foreach(_.foreach(_.close()))
    grown.clear()
  }
}


object Woods {
  val types: ArraySeq[MaterialType[?]] = Plants.types

  /** Room for them in the scene from the start, 100 bytes each and 64 more a display and frame in flight. Where the cover is 1 everywhere there are 480 000 */
  private inline val objects = 260_000
}
