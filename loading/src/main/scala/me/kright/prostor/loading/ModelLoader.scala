package me.kright.prostor.loading

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.importer.{ImportSettings, ModelCache, ModelImport, ModelSource}
import me.kright.prostor.model.*
import me.kright.prostor.scene.{Scene, SceneMaterial, SceneModel, SceneNode}
import me.kright.prostor.vulkan.VulkanDevice

import java.lang.foreign.Arena
import java.nio.file.Path
import java.util.concurrent.RejectedExecutionException
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** Brings models into a scene while it is drawn: they are read, prepared and copied by an executor, and stand in the scene from an
 * [[update]] on. All is called on the thread that changes the scene.
 *
 * @param works       read the models beside the loop; whoever closes them, does so before the scene
 * @param placeholder stands in the place of what is not loaded; null for nothing. The emission of its materials is in whites of the screen and
 *                    not in cd/m²: it is as bright at night as at noon
 * @param cache       null for none
 * @param tell        takes what the cache has to say, by [[update]]
 * @param readers     of files
 * @param maxImageBytes of one model, as of [[ImportSettings]] */
final class ModelLoader(scene: Scene, works: LoopWorks, placeholder: Model | Null = ModelLoader.magentaBox, cache: ModelCache | Null = null,
                        tell: String => Unit = System.err.println(_), readers: ModelReaders = new ModelReaders(),
                        maxImageBytes: Long = ImportSettings.defaultImageBytes)
                       (using VulkanDevice) {
  private val settings = SceneImport.settings(scene, maxImageBytes)
  private val ofPlaceholder = if (placeholder == null) null else scene.load(placeholder)
  private val shining: ArraySeq[(SceneMaterial, Material)] =
    if (ofPlaceholder == null) ArraySeq.empty else ofPlaceholder.materials.map(material => (material, material.value))
  private var exposed = Double.PositiveInfinity
  private val awaited = ArrayBuffer[AwaitedModel]()
  /** in the scene, and no view shows them yet */
  private val coming = ArrayBuffer[ComingModel]()
  private val loads = ArrayBuffer[LoadedModel]()
  /** the cache is looked after by who uses it */
  private var hasRead = false
  private val trims = if (cache == null) null else new CacheTrims(cache, works.executor, tell)

  /** a file of glTF, or of another format that `readers` has
   *
   * @param places belong to the scene from here on */
  def load(file: Path, places: FlatArray[Placement]): LoadedModel = load(readers.source(file), places)

  /** What the source reads is prepared once and then found in the cache; without one it is read each time, as by [[build]]. */
  def load(source: ModelSource, places: FlatArray[Placement]): LoadedModel = begin(source.name, places)(read(source))

  /** @param make is called by a thread of the executor; the memory is freed once the model is in the scene */
  def build(name: String, places: FlatArray[Placement])(make: Arena ?=> Model): LoadedModel = begin(name, places)(this.make(name)(make))

  /** Without a place in the scene: see [[whenRead]]. Whoever asks closes it, the work and then the model.
   *
   * @param needs hears on another thread of each file that is read for it, before that */
  private[prostor] def read(file: Path, needs: Path => Unit): LoopWork[SceneModel] = read(readers.source(file), needs)

  private def read(source: ModelSource, needs: Path => Unit = _ => ()): LoopWork[SceneModel] = read(source.name, told = source.toString) { tell =>
    if (cache == null) importOf(source.read(new ModelFiles(needs)), tell) else cache.load(source, works.executor, settings, tell, needs)
  }

  /** the same for a model that `make` makes */
  private def make(name: String)(make: Arena ?=> Model): LoopWork[SceneModel] = read(name, told = name)(importOf(make, _))

  /** The [[update]] that finds the model there gives it to `stand`; never if it cannot be read or is closed before. */
  private[prostor] def whenRead(work: LoopWork[SceneModel])(stand: SceneModel => Unit): Unit = {
    awaited += new AwaitedModel(work, stand)
    hasRead = true
  }

  /** Puts a model under a node and gives what it is there to `stood` once views show it: at once, or where rays run by the [[update]] that finds their structures of it built. Never
   * if it has left the scene by then.
   *
   * @param before leaves the scene as the model is seen */
  private[prostor] def bring(model: SceneModel, under: SceneNode, before: SceneNode | Null = null)(stood: SceneNode => Unit): Unit = {
    if (works.isAtOnce || scene.ready == null) {
      if (before != null) scene.remove(before)
      stood(scene.add(model, Placement.id, under))
    } else {
      val next = new ComingModel(scene.addWaiting(model, Placement.id, under), before, stood)
      if (scene.letStand(next.node)) stand(next) else coming += next
    }
  }

  /** what is shown for a model that is not there; null for nothing */
  private[prostor] def standIn(under: SceneNode): SceneNode | Null = if (ofPlaceholder == null) null else scene.add(ofPlaceholder, Placement.id, under)

  /** Once a frame, after [[LoopWorks.update]], which throws what cannot be read unless [[LoadedModel.onFailure]] takes it. What is read by now stands in the
   * scene after it. */
  def update(): Unit = {
    var i = 0
    while (i < awaited.length) {
      val (work, stand) = (awaited(i).work, awaited(i).stand)
      val model = work.result
      if (model != null || work.failure != null || work.isClosed) awaited.remove(i) else i += 1
      if (model != null) stand(model)
    }
    showComing()
    if (trims != null && hasRead) trims.update(isQuiet = awaited.isEmpty)
  }

  /** in a run without a window all is there when what has asked for it returns */
  private[prostor] def updateAtOnce(): Unit = if (works.isAtOnce) update()

  /** Before the scene is selected for a frame of this exposure: the placeholders shine by it, but do not follow every small change of it. */
  def expose(exposure: Double): Unit = if (!shining.isEmpty && Math.abs(exposure / exposed - 1) > 0.05) {
    exposed = exposure
    for ((material, relative) <- shining) {
      val color = relative.emission
      scene.change(material, relative.copy(emission = LinearColor(color.r / exposure, color.g / exposure, color.b / exposure)))
    }
  }

  /** what `node` waits for, or why it will never be whole, and [[LoadedModel.notes]] of the model it belongs to */
  def notesOf(node: SceneNode): ArraySeq[String] = {
    val root = node.root
    val loaded = loads.find(_.root eq root).orNull
    if (loaded == null) ArraySeq.empty
    else if (loaded.isLoaded) loaded.notes
    else ArraySeq(whyMissing(loaded.failure))
  }

  private[prostor] def whyMissing(failure: Throwable | Null): String = {
    val standIn = if (ofPlaceholder == null) "nothing stands in its place" else "a placeholder stands in its place"
    if (failure == null) s"it is not loaded yet, $standIn" else s"it cannot be read, $standIn: ${failure.getMessage}"
  }

  private def importOf(model: Model, tell: (Int, Int) => Unit)(using Arena): Model =
    ModelImport.prepare(model, works.executor, settings, if (cache == null) null else cache.images, tell)

  /** @param told    of an error: whose it is
   *  @param prepare tells how much of the model is ready */
  private def read(name: String, told: String)(prepare: ((Int, Int) => Unit) => Arena ?=> Model): LoopWork[SceneModel] =
    works.begin(name, ModelLoader.explain(told))(prepared(_)(prepare))

  private def begin(name: String, places: FlatArray[Placement])(read: => LoopWork[SceneModel]): LoadedModel = {
    // a model without parts: under its node, which may stand at many places, comes whatever is there to show
    val stand = scene.load(Model(Node(name)))
    val root = scene.add(stand, places)
    root.isAwaited = true
    val loaded = new LoadedModel(name, root, scene, stand, read)
    loaded.placeholder = standIn(under = root)
    whenRead(loaded.reading)(standUp(loaded, _))
    loads.filterInPlace(!_.isClosed)
    loads += loaded
    updateAtOnce()
    loaded
  }

  private def prepared(progress: WorkProgress)(prepare: ((Int, Int) => Unit) => Arena ?=> Model): SceneModel = Using.resource(Arena.ofShared()) { memory =>
    given Arena = memory
    scene.load(prepare((done, total) => progress(done, total + 1)))
  }

  private def standUp(loaded: LoadedModel, model: SceneModel): Unit = if (!loaded.isClosed) {
    bring(model, under = loaded.root, before = loaded.placeholder) { node =>
      loaded.arrive(model, node)
      loaded.root.isAwaited = false
    }
  }

  private def showComing(): Unit = {
    var i = 0
    while (i < coming.length) {
      val next = coming(i)
      val isHere = next.node.isInScene
      // asked twice without a frame between a scene lets it stand
      val stands = isHere && !next.isNew && scene.letStand(next.node)
      next.isNew = false
      if (stands || !isHere) coming.remove(i) else i += 1
      if (stands) stand(next)
    }
  }

  private def stand(next: ComingModel): Unit = {
    val before = next.before
    if (before != null) scene.remove(before)
    next.stood(next.node)
  }
}


object ModelLoader {
  private[loading] def explain(file: String)(why: Throwable): ModelException = why match {
    case e: ModelException => new ModelException(file, e.place, e.problem, e)
    case e: RejectedExecutionException => new ModelException(file, place = "", "the executor takes no work", e)
    case e => new ModelException(file, place = "", e.toString, e)
  }

  /** A metre high, on the ground, of the colour of what is wrong. Its own light has the luminance of a middle grey, so it does not pull an exposure
   * that follows the picture. */
  def magentaBox: Model = {
    given Arena = Arena.ofAuto()
    Model(
      SolidMesh.box("placeholder", Pga3dAABB(Pga3dPoint(-0.5, 0, -0.5), Pga3dPoint(0.5, 1, 0.5))),
      Material("placeholder", baseColor = LinearColor(0.3, 0, 0.3), roughness = 1, emission = LinearColor(0.7, 0, 0.7)))
  }
}


/** @param stand takes the model once it is read */
private final class AwaitedModel(val work: LoopWork[SceneModel], val stand: SceneModel => Unit)


/** @param before what is seen until then
 * @param stood  takes the node once views show it */
private final class ComingModel(val node: SceneNode, val before: SceneNode | Null, val stood: SceneNode => Unit) {
  /** no [[ModelLoader.update]] has seen it */
  var isNew = true
}
