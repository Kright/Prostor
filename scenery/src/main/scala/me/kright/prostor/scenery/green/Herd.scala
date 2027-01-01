package me.kright.prostor.scenery.green

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.importer.ModelSource
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.{NodeLod, SceneModel, ViewKind}

import scala.collection.immutable.ArraySeq

/** Many things of one model that go about, told to the scene as seldom as nobody sees it: those far away one frame of four, those that are nowhere not at all.
 * Near ones cast shadows and far ones do not, for what moves has a map of shadows drawn anew each frame.
 *
 * @param shadowsTo metres from the eye
 * @param oftenTo   metres to those that are told each frame
 * @param seenTo    from there on nothing is drawn */
final class Herd(app: ProstorApp, source: ModelSource, val count: Int, shadowsTo: Double, oftenTo: Double, seenTo: Double = Double.PositiveInfinity) extends AutoCloseable {
  import Herd.*

  private var near, far: LoadedModel | Null = null
  /** 0 nowhere, 1 among the near ones, 2 among the far ones */
  private val states = new Array[Byte](count)
  private var frame = 0

  /** Puts the near ones into the scene, and at the next call the far ones: a share of the work for each of two frames. Before both are there nothing else is called. */
  def open(): Unit = {
    val model = app.load(source, FlatArray.from(ArraySeq.fill(Math.max(count, 1))(nowhere)))
    if (seenTo < Double.PositiveInfinity) app.scene.lod(model.root, NodeLod(end = seenTo))
    if (near == null) near = model
    else {
      app.scene.seenIn(model.root, ViewKind.Display, ViewKind.Mirror)
      far = model
    }
  }

  /** null until it is there, and read */
  def nearModel: SceneModel | Null = modelOf(near)

  def farModel: SceneModel | Null = modelOf(far)

  private def modelOf(loaded: LoadedModel | Null): SceneModel | Null = if (loaded == null) null else loaded.model

  /** once a frame, before the others are told */
  def begin(): Unit = frame += 1

  /** whether [[put]] has to be called in this frame */
  def isDue(i: Int, eye: Pga3dPoint, x: Double, y: Double, z: Double): Boolean =
    states(i) == 0 || ((frame + i) & 3) == 0 || Math.abs(x - eye.x) + Math.abs(y - eye.y) + Math.abs(z - eye.z) < oftenTo

  def put(i: Int, eye: Pga3dPoint, place: Placement): Unit = {
    val at = place(Pga3dPoint(0, 0, 0))
    val metres = (at - eye).norm
    val before = states(i)
    // one that goes to and fro at the border stays what it is
    val isNear = metres < (if (before == 1) shadowsTo * 1.1 else shadowsTo)
    val state: Byte = if (isNear) 1 else 2
    if (before != 0 && before != state) app.scene.move((if (isNear) far else near).nn.root, i, nowhere)
    app.scene.move((if (isNear) near else far).nn.root, i, place)
    states(i) = state
  }

  def hide(i: Int): Unit = if (states(i) != 0) {
    app.scene.move((if (states(i) == 1) near else far).nn.root, i, nowhere)
    states(i) = 0
  }

  override def close(): Unit = {
    if (near != null) near.nn.close()
    if (far != null) far.nn.close()
  }
}


private object Herd {
  private val nowhere = Placement.at(0, -2000, 0)
}
