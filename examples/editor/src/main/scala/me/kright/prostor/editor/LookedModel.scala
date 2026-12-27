package me.kright.prostor.editor

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.scenefile.*
import me.kright.prostor.light.PlacedBox
import me.kright.prostor.model.{LinearColor, Placement, SolidShape}
import me.kright.prostor.scene.SceneModel

import java.nio.file.Path

/** One model on a slab, read again whenever it is written. */
private[editor] final class LookedModel(app: ProstorApp, first: Path) extends AutoCloseable {
  private var shown = first
  private val standing = app.stand(LookedModel.layoutOf(first)).onFailure((_, _) => ())
  private var onSlab: SceneModel | Null = null
  private var shadows: PlacedBox | Null = null
  private var untilLook = 0.0
  /** metres, of the settings before it */
  private val usualTexel = Option(app.settings.light.precise).map(_.finestTexel)

  def file: Path = shown

  /** another one in its place */
  def look(file: Path): Unit = {
    shown = file
    onSlab = null
    standing.show(LookedModel.layoutOf(file))
  }

  /** null until it is read for the first time */
  def model: SceneModel | Null = standing.model(LookedModel.name)

  /** around the model that is seen, null before the first */
  def box: Pga3dAABB | Null = {
    val seen = model
    if (seen == null) null else seen.model.box
  }

  /** null if the file as it is now is seen */
  def failure: String | Null = {
    val why = standing.failure(LookedModel.name)
    if (why == null) null
    else s"${why.getMessage}\n${if (model == null) "It" else "The model as it was before stays, and the file"} is read again as soon as it is written."
  }

  def isReading: Boolean = app.loading.isGoingOn

  /** once a frame
   *
   * @param dt seconds since the frame before */
  def follow(dt: Double): Unit = {
    untilLook -= dt
    if (untilLook <= 0) {
      untilLook = LookedModel.secondsBetweenLooks
      standing.readChanged()
    }
    val seen = model
    if (seen != null && !(seen eq onSlab)) {
      onSlab = seen
      putOnSlab(seen.model.box)
      sharpen(seen.model.box)
    }
  }

  /** The common shadows of the sun have texels of 1.2 cm: a small model would float over the slab. */
  private def sharpen(box: Pga3dAABB): Unit = {
    val known = shadows
    if (known != null) known.close()
    val high = 2 * box.halfSize.y
    // as far as a sun some 30 degrees high throws the shadow of the top; the first 5 cm of a box go over to the common shadows
    val around = box.expand(Pga3dVector(2 * high, 0, 2 * high)).expand(0.06)
    val radius = around.halfSize.norm
    shadows = if (radius > LookedModel.mostSharpened) null else app.lights.addPreciseBox(standing.node(LookedModel.name), around)
    setFinestTexel(Math.clamp(radius / 1000, 0.0001, 0.0015))
  }

  private def setFinestTexel(metres: Double): Unit = {
    val light = app.settings.light
    val precise = light.precise
    if (precise != null) app.settings = app.settings.copy(light = light.copy(precise = precise.copy(finestTexel = metres)))
  }

  /** all of it leaves the scene of the app, and the settings are as they were */
  override def close(): Unit = {
    val known = shadows
    if (known != null) known.close()
    usualTexel.foreach(setFinestTexel)
    standing.close()
  }

  /** the slab goes to the model and not the model to the slab: where its zero is, is to be seen */
  private def putOnSlab(box: Pga3dAABB): Unit = {
    val side = Math.max(LookedModel.slabSide, 4 * Math.max(box.halfSize.x, box.halfSize.z) * 2)
    standing.show(standing.layout.withThing(LookedModel.slab(side, Placement.at(box.center.x, box.min.y - LookedModel.slabHeight, box.center.z))))
  }
}


private object LookedModel {
  private inline val name = "model"
  private inline val secondsBetweenLooks = 0.25
  /** metres */
  private inline val slabSide = 40.0
  private inline val slabHeight = 0.2
  /** farther from the middle the common shadows are as fine */
  private inline val mostSharpened = 10.0

  private def layoutOf(file: Path): Layout = {
    val whole = file.toAbsolutePath.normalize
    Layout.empty(whole.getParent.nn).withModel(LayoutModel(name, FileNames.nameOf(whole))).withThing(LayoutThing(name, name, Placement.id)).withThing(slab(slabSide, Placement.at(0, -slabHeight, 0)))
  }

  private def slab(side: Double, place: Placement): LayoutThing = {
    val grey = LayoutMaterial(LinearColor(ModelLight.groundGrey, ModelLight.groundGrey, ModelLight.groundGrey), roughness = 0.9)
    LayoutThing("slab", LayoutShape(SolidShape.Box, Pga3dVector(side, slabHeight, side), grey), place)
  }
}
