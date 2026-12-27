package me.kright.prostor.engine.layout

import me.kright.prostor.engine.given
import me.kright.prostor.view.EnvironmentStack
import me.kright.prostor.scenefile.*
import me.kright.prostor.light.{Beam, Lamp, LampColor, Lighting, PlacedLamp}
import me.kright.prostor.loading.ModelLoader
import me.kright.prostor.model.ModelException
import me.kright.prostor.scene.{Scene, SceneModel, SceneNode}
import me.kright.prostor.sky.{EarthSky, Heavens}

import java.util.{NoSuchElementException, Objects}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer

/** A [[Layout]] that stands in a scene and becomes another one by [[show]]: made by [[ProstorApp.stand]], used on the thread that changes the scene. In a frame it costs nothing.
 *
 * @param environments an [[EarthSky]] among them goes by the hour of the layout */
final class StandingLayout private[engine](scene: Scene, lights: () => Lighting, loader: ModelLoader, environments: EnvironmentStack, tell: String => Unit, start: Layout) extends AutoCloseable {
  private val models = mutable.HashMap[String, StandingModel]()
  private val shapes = new StandingShapes(scene)
  private val things = mutable.HashMap[String, StandingThing]()
  private val sky = environments.find[EarthSky]
  private var shown = Layout.empty(start.folder)
  private var hasLeft = false
  private var takesFailure: ((String, ModelException) => Unit) | Null = null
  show(start)

  /** what was shown last */
  def layout: Layout = shown

  /** Goes over to `next`: what is the same in both is not touched, so a thing that the program has moved stays where it is until its line has another place. */
  def show(next: Layout): Unit = if (next ne shown) {
    if (hasLeft) throw new IllegalStateException("this layout is closed: `app.stand` for another one")
    val before = shown
    shown = next
    val gone = ArrayBuffer[String]()

    LayoutDifference.each(before.models, next.models)(_.name) { (old, now) =>
      if (now == null) gone += old.nn.name
      else if (old == null) models(now.name) = new StandingModel(now, shown.fileOf(now), scene, lights, loader, tell, failed(now.name, _))
      else models(now.name).become(now, shown.fileOf(now))
    }
    if (!before.folder.equals(next.folder)) next.models.valuesIterator.foreach(model => models(model.name).become(model, shown.fileOf(model)))
    LayoutDifference.each(before.things, next.things)(_.name) { (old, now) =>
      if (now == null) remove(old.nn) else if (old == null) add(now) else change(old, now)
    }
    gone.foreach(name => models.remove(name).foreach(_.close()))

    val itsSky = next.sky
    if (itsSky != null && !Objects.equals(itsSky, before.sky)) follow(itsSky)
    loader.updateAtOnce()
  }

  /** Of a thing, from the first moment and as long as it is there: to be moved, hidden, given a lamp or a sound. Its model comes under it. */
  def node(thing: String): SceneNode = standingThing(thing).node

  /** Of a thing that is a lamp by itself, as long as it is one: to be put out, by its `factor`, which stays as it is when the line changes. Null for another thing. */
  def lamp(thing: String): PlacedLamp | Null = {
    val standing = standingThing(thing)
    if (standing.thing.lamp == null) null else standing.lamps(0)
  }

  /** Null until it is read, by the first thing of it; its materials and its notes. Another one after [[readChanged]]. */
  def model(name: String): SceneModel | Null = standing(name).model

  /** Why the last reading of it gave nothing, though what was read before may stand still; null if it did, or goes on. */
  def failure(name: String): ModelException | Null = standing(name).failure match {
    case why: ModelException => why
    case _ => null
  }

  /** Reads a model again whose files were written since it was read, or have come at last: exported once more, while this runs. What stands stays until the new one is there, and
   * if that cannot be read, half-written as it may be: it is told as any failure, and tried again when a file of it changes. To be called as often as it is to be seen,
   * a few microseconds for each file. */
  def readChanged(): Unit = {
    models.valuesIterator.foreach(_.readChanged())
    loader.updateAtOnce()
  }

  /** `take` gets the name of each model that cannot be read, with the error, in place of who calls `nextFrame` */
  def onFailure(take: (model: String, why: ModelException) => Unit): this.type = {
    takesFailure = take
    this
  }

  def isClosed: Boolean = hasLeft

  /** All of it leaves the scene. */
  override def close(): Unit = if (!hasLeft) {
    show(Layout.empty(shown.folder))
    hasLeft = true
  }

  /** of a node of it: why its model is not there, or what was ignored in the file; nothing of others */
  private[engine] def notesOf(node: SceneNode): ArraySeq[String] = {
    val root = node.root
    val standing = things.get(root.name).orNull
    val name = if (standing == null || !(standing.node eq root)) null else standing.thing.model
    if (name == null) ArraySeq.empty
    else {
      val (model, why) = (models(name).model, models(name).failure)
      if (model == null) ArraySeq(loader.whyMissing(why))
      else model.model.notes ++ model.notes ++ Option.when(why != null)(s"it was written again and cannot be read, what was read before stands still: ${why.nn.getMessage}")
    }
  }

  private def standingThing(name: String): StandingThing = {
    // a text for the error in the brackets of `getOrElse` would be 24 bytes a call
    val standing = things.getOrElse(name, null)
    if (standing == null) throw new NoSuchElementException(s"no thing of the ${things.size} is called '$name'")
    standing
  }

  private def standing(model: String): StandingModel = {
    val known = models.getOrElse(model, null)
    if (known == null) throw new NoSuchElementException(s"no model is called '$model', there are ${shown.models.keysIterator.mkString(", ")}")
    known
  }

  private def add(thing: LayoutThing): Unit = {
    val standing = new StandingThing(thing, scene.add(thing.place, thing.name), scene)
    things(thing.name) = standing
    dress(standing)
  }

  private def remove(thing: LayoutThing): Unit = {
    val standing = things.remove(thing.name).get
    standing.strip()
    undress(thing, standing)
    scene.remove(standing.node)
  }

  private def change(before: LayoutThing, now: LayoutThing): Unit = {
    val standing = things(now.name)
    standing.thing = now
    if (!before.place.isSame(now.place)) scene.move(standing.node, now.place)
    val lamp = now.lamp
    if (!Objects.equals(before.model, now.model) || before.shape != now.shape || (before.lamp == null) != (lamp == null)) {
      if (now.model == null) standing.strip()
      dress(standing)
      undress(before, standing)
    } else if (lamp != null && before.lamp != lamp) standing.lamps(0).lamp = StandingLayout.lampOf(lamp)
  }

  private def dress(standing: StandingThing): Unit = {
    val (model, shape, lamp) = (standing.thing.model, standing.thing.shape, standing.thing.lamp)
    if (model != null) models(model).enter(standing)
    else if (shape != null) shapes.enter(shape, standing)
    else if (lamp != null) standing.light(node => ArraySeq(lights().add(StandingLayout.lampOf(lamp), node)))
  }

  /** of what it was; what it has on by now stays */
  private def undress(before: LayoutThing, standing: StandingThing): Unit = {
    val (model, shape) = (before.model, before.shape)
    if (model != null) models(model).leave(standing) else if (shape != null) shapes.leave(shape)
  }

  private def failed(model: String, why: ModelException): Unit = {
    val take = takesFailure
    if (take == null) throw why else take(model, why)
  }

  private def follow(itsSky: LayoutSky): Unit = {
    if (sky == null) tell("the sky of the layout is not shown: make the app with an `EarthSky` as its `environment`")
    else if (sky.clock == null) sky.heavens = Heavens.over(itsSky.latitude, itsSky.day, itsSky.hour)
  }
}


object StandingLayout {
  given CanEqual[StandingLayout | Null, Null] = CanEqual.derived

  /** what a lamp of a layout is for [[Lighting]] */
  def lampOf(lamp: LayoutLamp): Lamp = {
    val (kelvin, painted, outer, reach) = (lamp.kelvin, lamp.color, lamp.outer, lamp.reach)
    val beam = if (outer == null) Beam.point(lamp.candela) else Beam.cone(lamp.candela, lamp.inner, outer)
    val color = if (painted != null) LampColor.like(painted.r, painted.g, painted.b) else LampColor.ofKelvin(if (kelvin == null) LayoutLamp.usualKelvin else kelvin)
    if (reach == null) Lamp(beam, color) else Lamp(beam, color, reach)
  }
}
