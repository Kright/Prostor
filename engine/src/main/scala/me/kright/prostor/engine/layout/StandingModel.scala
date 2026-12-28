package me.kright.prostor.engine.layout

import me.kright.prostor.engine.given
import me.kright.prostor.scenefile.*
import me.kright.prostor.light.{Lamp, Lighting, PlacedLamp}
import me.kright.prostor.loading.{LoopWork, ModelLoader, NeededFiles}
import me.kright.prostor.model.{Material, ModelException, Placement}
import me.kright.prostor.scene.{Scene, SceneMaterial, SceneModel, SceneNode}

import java.nio.file.Path
import java.util.NoSuchElementException
import scala.collection.immutable.ArraySeq

/** A model of a [[StandingLayout]] with the things that are of it. It is read when the first of them comes, and stays while the layout has it, or till it is read again.
 *
 * @param value     as it was shown last
 * @param lights    asked for when there is a lamp
 * @param onFailure takes what cannot be read, or throws it */
private[engine] final class StandingModel(private var value: LayoutModel, private var file: Path, scene: Scene, lights: () => Lighting, loader: ModelLoader, tell: String => Unit,
                                          onFailure: ModelException => Unit) extends AutoCloseable {
  private val things = new java.util.LinkedHashSet[StandingThing]()
  /** the last one; null before the first thing */
  private var reading: LoopWork[SceneModel] | Null = null
  private var files = new NeededFiles
  /** may be of a reading before the last */
  private var loaded: SceneModel | Null = null
  /** as they are in the file */
  private var ofFile = ArraySeq.empty[(material: SceneMaterial, value: Material)]
  private var lamps = ArraySeq.empty[(lamp: Lamp, node: String | Null)]

  def model: SceneModel | Null = loaded

  /** why the last reading of it gave nothing */
  def failure: Throwable | Null = if (reading == null) null else reading.nn.failure

  /** once more if a file of it is another than it was; what stands stays till then */
  def readChanged(): Unit = {
    val last = reading
    if (last != null && (last.isDone || last.failure != null) && files.haveChanged) read()
  }

  def enter(thing: StandingThing): Unit = {
    if (reading == null) read()
    things.add(thing)
    dress(thing)
  }

  /** the thing is dressed anew by whoever gets it */
  def leave(thing: StandingThing): Unit = things.remove(thing)

  /** @param next of the same name */
  def become(next: LayoutModel, itsFile: Path): Unit = {
    val isSameFile = itsFile.equals(file)
    val hasSameLamps = value.lamps == next.lamps
    value = next
    file = itsFile
    if (!isSameFile) {
      val isRead = reading != null
      close()
      if (isRead) read()
      things.forEach(dress)
    } else if (loaded != null) {
      paint()
      if (!hasSameLamps) {
        findLamps()
        things.forEach(light)
      }
    }
  }

  /** its things have nothing to show then */
  override def close(): Unit = {
    val (work, before) = (reading, loaded)
    reading = null
    loaded = null
    ofFile = ArraySeq.empty
    lamps = ArraySeq.empty
    if (work != null) {
      work.close()
      val made = work.result
      if (made != null && !(made eq before)) made.close()
    }
    if (before != null) before.close()
  }

  private def read(): Unit = {
    val needed = new NeededFiles
    val work = loader.read(file, needed.add)
    files = needed
    reading = work
    work.onFailure { case why: ModelException => onFailure(why) }
    // one that is read and closed at once is told of too
    loader.whenRead(work)(model => if (work eq reading) arrive(model))
  }

  private def arrive(model: SceneModel): Unit = {
    val before = loaded
    loaded = model
    ofFile = model.materials.map(material => (material = material, value = material.value))
    paint()
    findLamps()
    // what stands goes with the model it is of, and what comes for it is seen at once
    things.forEach(thing => dress(thing, waits = before == null))
    if (before != null) before.close()
  }

  private def dress(thing: StandingThing): Unit = dress(thing, waits = true)

  /** @param waits for what rays need of the model, where they run */
  private def dress(thing: StandingThing, waits: Boolean): Unit = {
    def put(body: SceneNode | Null, isWhole: Boolean): Unit = {
      thing.dress(body, isWhole)
      light(thing)
    }

    val model = loaded
    if (model == null) put(loader.standIn(thing.node), isWhole = false)
    else if (waits) loader.bring(model, thing.node)(body => if (things.contains(thing)) put(body, isWhole = true) else scene.remove(body))
    else put(scene.add(model, Placement.id, thing.node), isWhole = true)
  }

  private def light(thing: StandingThing): Unit = thing.light { node =>
    // without a node of its own a lamp is where the thing stands, inside of it
    lamps.map(own => lights().add(own.lamp, node, own.node, shinesThrough = if (own.node == null) node else null))
  }

  private def paint(): Unit = {
    val changes = value.materials
    for (missing <- changes.keysIterator if !ofFile.exists(_.value.name == missing)) {
      tell(s"$value changes the material '$missing', which $file has not, there are ${ofFile.map(_.value.name).distinct.mkString(", ")}")
    }
    for ((material, value) <- ofFile) {
      val now = changes.get(value.name).fold(value)(_.over(value))
      if (material.value != now) scene.change(material, now)
    }
  }

  private def findLamps(): Unit = {
    lamps = value.lamps.filter { lamp =>
      val name = lamp.node
      try {
        if (name != null) loaded.nn.model.node(name)
        true
      } catch {
        case missing: NoSuchElementException =>
          tell(s"$value has a lamp that is left out: ${missing.getMessage}")
          false
      }
    }.map(lamp => (lamp = StandingLayout.lampOf(lamp), node = lamp.node))
  }
}
