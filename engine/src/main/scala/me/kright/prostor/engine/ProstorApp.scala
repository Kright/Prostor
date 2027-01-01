package me.kright.prostor.engine

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import me.kright.prostor.engine.layout.StandingLayout
import me.kright.prostor.engine.camera.OrbitCamera
import me.kright.prostor.view.*
import me.kright.prostor.glfw.{Glfw, GlfwWindow}
import me.kright.prostor.imgui.ImGuiPanels
import me.kright.prostor.importer.{ImportSettings, ModelCache, ModelReader, ModelSource}
import me.kright.prostor.scenefile.Layout
import me.kright.prostor.light.{LampLighting, LightGlsl, LightMaps, LightSettings, Lighting}
import me.kright.prostor.loading.{LoadedModel, LoadingProgress, LoopWork, LoopWorks, ModelLoader, ModelReaders, WorkProgress, WorldStreamer, WorldWarmth}
import me.kright.prostor.model.{Model, Placement}
import me.kright.prostor.monitors.MonitorRig
import me.kright.prostor.natives.UserFolders
import me.kright.prostor.tone.{CanvasImages, DisplayCanvas, PlainTone, Screen}
import me.kright.prostor.raytracing.{RayReflections, SceneRays}
import me.kright.prostor.scene.*
import me.kright.prostor.glsl.{GlslReplacement, ReplacingCompiler, ShadercCompiler}
import me.kright.prostor.text.{ScreenText, TextFont}
import me.kright.prostor.vulkan.*

import java.lang.foreign.Arena
import java.nio.file.Path
import java.util.concurrent.locks.LockSupport
import java.util.concurrent.{Executor, ForkJoinPool}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/**
 * What a program needs around its own loop: `while (app.nextFrame()) { …; app.draw(viewpoint) { list => … } }`. All of it is on the thread
 * that makes it, the one of `main`.
 *
 * @param startWidth  of the window, which opens larger by the scale of its desktop, as [[GlfwWindow]] tells; or of the picture without one, in pixels
 * @param headless    null for a window
 * @param panels      whether the program calls ImGui, between [[nextFrame]] and [[draw]]; without it the first call is an error that says so
 * @param inspector   [[AppInspector]], with the panels it needs
 * @param environment whose GLSL the passes are compiled with; it and those it stands on are opened and closed by the app, and get what they need of a frame
 * @param card        by default the first that will do
 * @param windowHints calls of `glfwWindowHint`, before each window is made
 * @param hasDesktop  false for windows that nobody sees, for a test of the whole program: [[Glfw]] says what they have. All is drawn, polled and saved as usual, but no display holds the loop back
 * @param startWith   [[settings]] at first, of what this card can do: `_.nearest(saved)`
 * @param lods        which versions of its meshes the [[scene]] shows; null for a [[LodByError]] of `lodPixels` and `lodBand` of the settings
 * @param types       of materials of the scene, beside the standard one
 * @param readers     of files of other formats than glTF, by the endings of their names, for [[load]], [[stand]] and [[world]]: [[modelReaders]]
 * @param sceneLimits of the memory that meshes and images of the [[scene]] take, for a world that comes and goes; `SceneLimits.ofCard()` for a share of what the card has free;
 *                    by default buffers of meshes grow
 * @param hasRays     whether what is a `RayMaterial`, and mirrors of few pixels, mirror the world by rays where the card can: [[rays]]. Their shaders are others with rays
 *                    and without
 * @param hasMeshlets whether models of [[load]], [[build]], [[stand]] and [[world]] are cut into pieces, and the [[scene]] leaves out those that nobody sees: for meshes dense near the
 *                    eye (`docs/meshlets.md`). Prepared files are others than those without
 * @param shaders     texts in place of pieces of the engine's own, of [[EngineGlsl]], for all that is drawn; [[changeShaders]] gives others
 * @param compiling   whether the shaders of materials are made when a model, a [[Scene.change]] or a setting needs them for the first time, or all that may be needed with the models
 * @param executor    does all [[work]], reads the models of [[load]], fills the grid of many [[lights]], and makes what the first picture, other [[settings]] and [[changeShaders]] need
 * @param placeholder stands in the scene where a model is not loaded, and shines as [[ModelLoader]] says; null for nothing
 * @param cache       the folder of a [[ModelCache]]: models and images prepared by runs before; null for none
 * @param cacheBytes  how large it may grow: beyond it what was used longest ago goes, but nothing that this run has used
 * @param maxImageBytes of all images of one model, unpacked, 64 MB for each of 4096²: a model with more is refused
 * @param font        of [[text]], read when that is first asked for: `() => TextFont.of(Path.of("own.ttf"))`
 * @param tell        takes what the engine has to say, on the thread of the loop: a line that names the thing and the setting that changes it, once for each kind;
 *                    of a loop that stands [[watch]] tells from a thread of its own, and of the collector of garbage one more does, at the start */
final class ProstorApp(val title: String,
                       startWidth: Int,
                       startHeight: Int,
                       val headless: HeadlessRun | Null = null,
                       panels: Boolean = false,
                       inspector: Boolean = false,
                       val environment: Environment = ClearNoon(),
                       startWith: AppLimits => AppSettings = _ => AppSettings(),
                       validation: VulkanValidation = VulkanValidation.Off,
                       needs: VulkanNeeds = VulkanNeeds(),
                       card: VulkanInstance => VulkanPhysicalDevice | Null = _ => null,
                       windowHints: () => Unit = () => (),
                       hasDesktop: Boolean = true,
                       lods: LodRule[?] | Null = null,
                       val types: ArraySeq[MaterialType[?]] = ArraySeq.empty,
                       readers: ArraySeq[ModelReader] = ArraySeq.empty,
                       sceneLimits: VulkanDevice => (SceneLimits | Null) = _ => null,
                       hasRays: Boolean = false,
                       hasMeshlets: Boolean = false,
                       shaders: ArraySeq[GlslReplacement] = ArraySeq.empty,
                       compiling: ShaderCompiling = ShaderCompiling.WhenNeeded,
                       val executor: Executor = ForkJoinPool.commonPool,
                       placeholder: Model | Null = ModelLoader.magentaBox,
                       cache: Path | Null = UserFolders.ofEngine.cache,
                       cacheBytes: Long = ModelCache.defaultBytes,
                       maxImageBytes: Long = ImportSettings.defaultImageBytes,
                       font: () => TextFont = () => TextFont.inter(),
                       val tell: String => Unit = System.err.println(_)) extends AutoCloseable {
  /** of files, by the endings of their names: those that the app was given, then glTF; for a tool and a [[LeveledModel]] too */
  val modelReaders: ModelReaders = new ModelReaders(readers *)
  private val own = new CloseableScope
  /** a run without a window where all is there as soon as it is asked for, so two runs are the same */
  val isAtOnce: Boolean = headless != null && headless.loadsAtOnce
  private val works = new LoopWorks(executor, isAtOnce)
  /** helps the [[scene]] and its [[lights]] */
  private val ofScenes: Executor = if (isAtOnce) _.run() else executor
  /** without them there is no world to draw */
  private val ofWorld = ArrayBuffer[LoopWork[Unit]]()

  /** null without a window */
  val glfw: Glfw | Null = if (headless == null) own.addOrCloseScope(new Glfw(hasDesktop)) else null
  /** the first; null without one */
  val window: GlfwWindow | Null = newWindow(own, title, startWidth, startHeight)
  /** null where windows show nothing */
  private val desktop: Glfw | Null = if (hasDesktop) glfw else null
  val instance: VulkanInstance = own.addOrCloseScope(new VulkanInstance(title, validation, if (desktop == null) ArraySeq.empty else desktop.surfaceExtensions))
  if (instance.lessValidation != null) tell(s"$title: ${instance.lessValidation}")
  val device: VulkanDevice = own.addOrCloseScope(new VulkanDevice(instance,
    if (desktop == null) needs else needs.copy(features = needs.features + VulkanFeature.Swapchain), card(instance)))
  given VulkanDevice = device
  private var opened = ArraySeq(newAppWindow(own, window, title, if (headless != null && headless.isOverThree) 3 * startWidth else startWidth, startHeight))
  /** those the first window is on, and how far it goes over them */
  val monitors: AppMonitors = new AppMonitors(this)
  /** what [[settings]] may be here */
  val limits: AppLimits = new AppLimits(device.physical, choosesLods = lods == null, hasRays = hasRays && device.has(VulkanFeature.RayQuery), hasMeshlets = hasMeshlets)
  private val started = own.closeOnFailure {
    val chosen = startWith(limits)
    limits.require(chosen)
    chosen
  }
  /** for the passes of the program too */
  val glsl: ReplacingCompiler = new ReplacingCompiler(own.addOrCloseScope(new ShadercCompiler), ProstorApp.shadersFor(started.light, shaders))
  private[engine] val environments = own.addOrCloseScope(new EnvironmentStack(environment))
  if (environments.find[OpenableEnvironment] != null) own.closeOnFailure(prepareWorld("the sky")(environments.open(glsl)))
  // closed before what they open
  own(works)
  val frames: VulkanFrames = own.addOrCloseScope(new VulkanFrames)
  private[engine] val plainTone = own.addOrCloseScope(new PlainTone(glsl))
  opened(0).goOver(started)
  val canvas: DisplayCanvas = own.addOrCloseScope(new DisplayCanvas("main", plainTone, areasOfWindows, started.samples, started.color, started.scale, started.border))
  private val overlay = if (panels || inspector) own.addOrCloseScope(new WindowPanels(glsl, window)) else null
  if (overlay == null) ImGuiPanels.refuse("ImGui is called by a program without panels, make the app with `panels = true`")

  /** closed after what is the program's, which may use the windows still */
  private val ofAdded = own.addOrCloseScope(new CloseableScope)

  private val ofScene = own.addOrCloseScope(new CloseableScope)

  /** null where the program has a rule of its own */
  private[engine] val lodByError: LodByError | Null = if (lods == null) new LodByError(started.lodPixels, started.lodBand) else null
  private val change = own.addOrCloseScope(new SettingsChange(started, limits, canvas, () => opened, isSceneReady, imagesFor, lodByError, executor, isAtOnce))

  /** What the program closes with the app, and before all that is of the app. */
  val scope: CloseableScope = own.addOrCloseScope(new CloseableScope)

  private val shadersChange = own.addOrCloseScope(new ShadersChange(glsl, executor, isAtOnce))
  /** what [[shadersChange]] was last asked for by the settings */
  private var isPenumbraAsked = started.light.hasPenumbra

  /** how long the system has waited for an answer, from the first picture on; null without a window */
  val watch: LoopWatch | Null = if (glfw == null) null else own.addOrCloseScope(new LoopWatch(title, Thread.currentThread, tell))

  private val memoryWatch = new MemoryWatch(title, tell)
  private val shaderWatch = new ShaderWatch(title, tell)
  private val pipelineSaves = new PipelineSaves(device.pipelineCache, ofScenes, line => tell(s"$title: $line"))
  if (desktop != null) CollectorAdvice.tellBeside(title, tell)

  val input: FrameInput = new FrameInput
  private val clock = new FrameClock
  private val limit = new FrameLimit
  private var ofGlfw = windowsOfGlfw
  private var number = 0L
  private var passed = 0.0
  /** between [[nextFrame]] and [[draw]] */
  private var isTurn = false
  private var isSeen = false
  /** a window is on the desktop, and the system may ask it whether it lives */
  private var isShown = false
  private var turnBeganNs = 0L
  /** in the turn that goes on */
  private[engine] var waitedNs = 0L
  /** in the last whole turn, by the thread of the loop: without its waits for the card, the display and the limit of frames */
  private[engine] var workedNs = 0L
  private var drawnFor: Viewpoint | Null = null
  /** those that [[look]] was given last */
  private var lookedThrough: Displays | Null = null
  /** [[drawnFor]] without a border */
  private var shownFor: Viewpoint | Null = null
  private var drawnInto: HdrPicture | Null = null

  /** read by who makes what other settings need */
  @volatile private var madeScene: Scene | Null = null
  private var madeLoader: ModelLoader | Null = null
  private var madeWorld: WorldStreamer | Null = null
  private val layouts = ArrayBuffer[StandingLayout]()
  /** of [[load]], and for a [[LeveledModel]]; null without a folder */
  val modelCache: ModelCache | Null = if (cache == null) null else new ModelCache(cache, cacheBytes)
  /** these two come with the scene */
  private var madeLights: Lighting | Null = null
  private var madeRays: SceneRays | Null = null
  private var madeShadows: LightMaps | Null = null
  private var areLightsPrepared = false
  private var madeLines: Lines | Null = null
  private var madeText: ScreenText | Null = null
  private var overWindows: WindowText | Null = null
  private val viewed = new WindowView(make => { val _ = works.begin("the views of the scene")(_ => make()) })

  /** lines at each metre of the floor, for who builds or measures: `app.floorGrid.isShown = true` */
  val floorGrid: FloorGrid = own.addOrCloseScope(new FloorGrid(glsl, make => { val _ = works.begin("the grid of the floor")(_ => make()) }))

  /** null without `inspector = true` */
  val inspecting: AppInspector | Null = if (inspector) own.addOrCloseScope(new AppInspector(this)) else null

  /** Those that were asked for last: a [[nextFrame]] goes over to them, to all of them at once, when what they need is made beside the frames; till then
   * [[isChanging]]. What this card cannot do is refused here, with its name, and changes nothing. If they cannot be made, for lack of memory, frames go on as
   * they were, these are the ones before again and [[settingsFailure]] says why. */
  def settings: AppSettings = change.asked

  def settings_=(settings: AppSettings): Unit = change.ask(settings)

  /** what this frame is drawn by: from one [[nextFrame]] to the next, for tones and passes that have a setting among them */
  def drawnSettings: AppSettings = change.current

  /** Makes the shaders of the [[scene]] for these too, whatever comes into it later, beside the loop as [[loading]] tells: a change to them waits for images alone then. */
  def prepare(settings: AppSettings): Unit = {
    limits.require(settings)
    val made = scene
    val _ = works.begin("shaders of other settings")(_ => prepareScene(made, settings))
  }

  /** whether frames are drawn by other settings than [[settings]] yet */
  def isChanging: Boolean = settings != drawnSettings

  /** programs of shaders that are being made for the [[scene]], beside the loop: for models that are loaded and for other [[settings]] */
  def shadersInWork: Int = {
    val made = madeScene
    if (made == null) 0 else made.shadersInWork
  }

  /** why the last change was given up; null if it was not */
  def settingsFailure: Throwable | Null = change.failure

  /** Other texts in place of those of now, all of them: `app.glsl.replacements` and one more, or none. They are compiled beside the frames, and some
   * [[nextFrame]] goes over to all of them at once; the last call wins. If a text is wrong frames go on as they were, and [[shadersFailure]] says why.
   * A name that no shader has, or two texts for one, is refused here. */
  def changeShaders(replacements: ArraySeq[GlslReplacement]): Unit = {
    GlslReplacement.requireOneForName(replacements)
    requireKnown(replacements)
    shadersChange.ask(ProstorApp.shadersFor(drawnSettings.light, replacements))
  }

  /** whether [[changeShaders]] has asked for others than those that frames are drawn with */
  def isChangingShaders: Boolean = shadersChange.isGoingOn

  /** why the last [[changeShaders]] was given up, with the file and the line; null if it was not */
  def shadersFailure: Throwable | Null = shadersChange.failure

  /** What [[draw]] draws before the passes of the program, lit by [[environment]]. Made when it is first asked for: a program without a scene
   * pays nothing. Its pipelines are made beside the loop if nothing was drawn yet, and till then [[isWorldReady]] is false. */
  def scene: Scene = {
    var made = madeScene
    if (made == null) {
      val ofMemory = sceneLimits(device)
      val scene = ofScene(new Scene(glsl, environment, formats = null, if (lods == null) lodByError.nn else lods, types, lighting = LampLighting,
        reflections = if (hasRays) RayReflections else SkyReflections, room = if (ofMemory == null) SceneSizes() else ofMemory, executor = ofScenes, compiling = compiling,
        mirroring = drawnSettings.mirroring, hasMeshlets = hasMeshlets))
      val formats = ArraySeq(picture.formats, formatsOf(settings)).distinct
      madeScene = scene
      prepareWorld("the shaders of the scene")(formats.foreach(scene.prepare))
      madeLights = ofScene(new Lighting(glsl, scene, tell, ofScenes))
      madeShadows = ofScene(new LightMaps(madeLights.nn, drawnSettings.light))
      if (hasRays) {
        val rays = ofScene(new SceneRays(glsl, scene))
        madeRays = rays
        if (rays.refusal != null) tell(s"$title: no reflections by rays, the sky instead: ${rays.refusal}")
      }
      made = scene
      if (drawnSettings.light.sun != null) lights
    }
    made
  }

  /** The lamps of the [[scene]] and boxes with finer shadows. The brightest light of the [[environment]] casts shadows without a word; how well all do is
   * [[AppSettings.light]]. */
  def lights: Lighting = {
    if (!areLightsPrepared) {
      scene
      // the scene may have asked for them
      if (!areLightsPrepared) {
        areLightsPrepared = true
        prepareWorld("the shaders of shadows and lamps")(madeLights.nn.prepare())
      }
    }
    madeLights.nn
  }

  /** what the shadows of [[lights]] are drawn into, and what of them did not fit */
  def shadows: LightMaps = {
    scene
    madeShadows.nn
  }

  /** What rays meet in the [[scene]]; how they look is [[AppSettings.rays]]. null without `hasRays = true`. */
  def rays: SceneRays | Null = {
    if (hasRays) scene
    madeRays
  }

  /** [[lights]] for who does not mean to have any */
  private[engine] def lighting: Lighting = {
    scene
    madeLights.nn
  }

  /** For the next [[draw]] alone, which draws them over the world, its glass too, and forgets them. */
  def lines: Lines = {
    var made = madeLines
    if (made == null) {
      made = own(new Lines(glsl))
      madeLines = made
    }
    made
  }

  /** Lines of text over the picture and under the panels, for the frame between [[nextFrame]] and [[draw]] alone: `app.text.line("3 of 10", y = 0.1)`. The first call begins to make
   * the letters beside the loop, some tenths of a second, and till then no text is seen; a program that asks for it before its loop has it from the first picture on. */
  def text: ScreenText = {
    var made = madeText
    if (made == null) {
      val text = own(new ScreenText(glsl, font(), line => tell(s"$title: $line")))
      works.begin("the letters")(_ => text.prepare(WindowView.targets))
      overWindows = new WindowText(text)
      madeText = text
      made = text
    }
    made
  }

  /** What of the [[scene]] is painted over all that the windows show, with a legend: `app.view = SceneView.Overdraw`; null, as at first, for nothing. It costs a pass
   * while it is there. The first one is seen as soon as its shaders are made beside the frames, a second or so, any other in the next frame. What this scene or this
   * card cannot tell is refused with the reason, which `app.scene.views.refusal` gives too. No [[settings]] have it: they are kept for the next start. */
  def view: SceneView | Null = viewed.asked

  def view_=(view: SceneView | Null): Unit = {
    val why = if (view == null) null else scene.views.refusal(view)
    if (why != null) throw new IllegalArgumentException(s"$title: $view is not there to be seen: $why")
    viewed.asked = view
  }

  /** lines that show what has maps of shadows and what is not drawn: `app.marks.lamps = true` */
  val marks: SceneMarks = own.addOrCloseScope(new SceneMarks(this))

  /** of the [[view]], 0 to 1: at less than 1 the light is seen through it, and a colour is not a number any more */
  def viewOpacity: Double = viewed.opacity

  /** Has what any view needs made beside the frames, unless it was asked for before: whether it is there. */
  private[prostor] def prepareViews(): Boolean = viewed.prepare(scene)

  /** whether what is shown has the numbers of a view: they are needed till the next [[draw]] */
  private[engine] def isViewDrawn: Boolean = viewed.isDrawn

  def viewOpacity_=(share: Double): Unit = {
    if (!(share >= 0 && share <= 1)) throw new IllegalArgumentException(s"$title: an opacity of $share")
    viewed.opacity = share
  }

  /** A file of glTF, or of a format that the app was given one of its `readers` for: returns at once, and the model stands at zero of the [[scene]] from some [[nextFrame]] on, until then a placeholder.
   * What cannot be read is thrown by the next [[nextFrame]]. */
  def load(file: Path): LoadedModel = load(file, ProstorApp.atZero)

  /** a forest, as [[Scene.add]] makes it
   *
   * @param places belong to the scene from here on */
  def load(file: Path, places: FlatArray[Placement]): LoadedModel = loader.load(file, places)

  /** one, where it is to stand */
  def load(file: Path, place: Placement): LoadedModel = load(file, FlatArray.from(ArraySeq(place)))

  /** The same for a model that code of the program reads or makes, `ModelSource("track", version = 3, file)(read)`: prepared once, then found in the [[modelCache]]. */
  def load(source: ModelSource, places: FlatArray[Placement] = ProstorApp.atZero): LoadedModel = loader.load(source, places)

  def load(source: ModelSource, place: Placement): LoadedModel = load(source, FlatArray.from(ArraySeq(place)))

  /** A model that `make` makes, or reads and changes, on another thread, anew in each run. LODs and mips are made after it, then the memory is
   * freed. */
  def build(name: String, places: FlatArray[Placement] = ProstorApp.atZero)(make: Arena ?=> Model): LoadedModel = loader.build(name, places)(make)

  /** one, where it is to stand */
  def build(name: String, place: Placement)(make: Arena ?=> Model): LoadedModel = build(name, FlatArray.from(ArraySeq(place)))(make)

  /** What stands where by a file, `Layout.read(Path.of("yard.jsonl"))`: returns at once, and its models come as those of [[load]]. The hour of its sky is that of an [[EarthSky]] of the app
   * that has no clock. */
  def stand(layout: Layout): StandingLayout = {
    val stood = new StandingLayout(scene, () => lights, loader, environments, line => tell(s"$title: $line"), layout)
    layouts.filterInPlace(!_.isClosed)
    layouts += stood
    stood
  }

  /** A world that is larger than the memory, whose parts come and go within the `sceneLimits`: listed by `add`, then `world.follow(viewpoint)` in each frame. */
  def world: WorldStreamer = {
    var made = madeWorld
    if (made == null) {
      val limits = scene.limits
      if (limits == null) throw new IllegalStateException(s"$title: a world that comes and goes needs to know how much of the card it may take, make the app with `sceneLimits = SceneLimits.ofCard()`")
      made = ofScene(new WorldStreamer(scene, limits, modelCache, executor, isAtOnce, line => tell(s"$title: $line"), modelReaders, maxImageBytes))
      madeWorld = made
      if (!isAtOnce) WorldWarmth.warm(scene, executor)
    }
    made
  }

  /** Long work of the program, beside its loop: reading a map, building what physics needs, making pipelines. Its [[LoopWork.result]] is there from some
   * [[nextFrame]] on, and what goes wrong is thrown by that one. Not for what changes the scene.
   *
   * @param make on another thread, interrupted when the app is closed; it may tell how far it is, `progress(3, total = 10)` */
  def work[T](name: String)(make: WorkProgress => T): LoopWork[T] = works.begin(name)(make)

  /** of all that [[load]], [[build]] and [[work]] were asked for, and of what the app makes for its first picture */
  def loading: LoadingProgress = works.loading

  /** Whether [[draw]] draws the scene and calls its body, and not the panels alone: false until the shaders of the sky and of the scene are made, at the start of a
   * program with a window. */
  def isWorldReady: Boolean = {
    var i = 0
    while (i < ofWorld.length && ofWorld(i).isDone) i += 1
    i == ofWorld.length
  }

  /** from left to right, as they lie in the picture */
  def windows: ArraySeq[AppWindow] = opened

  /** of all windows together, the border, and to the right of them what the frames of monitors hide */
  def picture: HdrPicture = canvas.picture

  /** what is shown of [[picture]], in its pixels */
  def width: Int = canvas.images.shownWidth

  def height: Int = canvas.images.shownHeight

  /** per cd/m²; of the next [[draw]] */
  def exposure: Double = canvas.exposure

  def exposure_=(perNit: Double): Unit = canvas.exposure = perNit

  /** seconds for the motion of this frame: [[FrameClock]], or what the run without a window says */
  def dt: Double = if (headless == null) clock.dt else headless.dt

  /** the sum of [[dt]] */
  def time: Double = passed

  /** from 1 */
  def frameNumber: Long = number

  /** One more display window, to the right of those that are there; without windows a picture more. Between [[draw]] and [[nextFrame]], or
   * before the first of them. */
  def addWindow(width: Int, height: Int): AppWindow = {
    if (isTurn) throw new IllegalStateException(s"$title: a window is added between nextFrame and draw, and the viewpoint may be made already")
    val name = s"$title ${opened.length + 1}"
    val added = newAppWindow(ofAdded, newWindow(ofAdded, name, width, height), name, width, height)
    added.goOver(drawnSettings)
    opened :+= added
    ofGlfw = windowsOfGlfw
    added
  }

  /** Not the first. The displays that [[look]] is given are one fewer from here on. When it may be called: see [[addWindow]]. */
  def removeWindow(window: AppWindow): Unit = {
    if (isTurn) throw new IllegalStateException(s"$title: a window is removed between nextFrame and draw, and the viewpoint may be made already")
    if (!opened.drop(1).contains(window)) throw new IllegalArgumentException(s"$title: only a window that was added, and is there still, can be removed")
    opened = opened.filter(_ ne window)
    ofGlfw = windowsOfGlfw
    val (surface, shown) = (window.surface, window.window)
    if (surface != null) {
      ofAdded.detach(surface)
      surface.close()
    }
    if (shown != null) {
      ofAdded.detach(shown)
      shown.close()
    }
  }

  /** Waits for the GPU and the display, then takes the events and the time.
   *
   * @return false when the first window was asked to close, in the turn before or earlier, and was not kept, or the run without one is at its end */
  def nextFrame(): Boolean = {
    if (isTurn) throw new IllegalStateException(s"$title: nextFrame after nextFrame, without the draw that shows the frame and holds the loop back")
    if (opened(0).isCloseAsked) return false
    hideClosed()
    val beganNs = System.nanoTime()
    workedNs = if (number == 0) 0 else beganNs - turnBeganNs - waitedNs
    waitedNs = 0
    turnBeganNs = beganNs
    waiting(frames.await())
    // before the windows take their images, which may be of another signal then
    if (follow()) change.update(mayBegin = !shadersChange.isMaking)
    if (drawnSettings.light.hasPenumbra != isPenumbraAsked) {
      isPenumbraAsked = drawnSettings.light.hasPenumbra
      shadersChange.ask(ProstorApp.shadersFor(drawnSettings.light, shadersChange.wanted))
    }
    monitors.follow(drawnSettings)
    waiting { isSeen = acquire() && (headless == null || headless.draws(number + 1)) }
    if (headless == null) waiting(limit.await(FrameLimit.leastNs(drawnSettings, opened(0).refreshHz)))
    if (glfw != null) {
      glfw.poll()
      if (isShown) watch.nn.answered()
    }
    works.update()
    if (madeLoader != null) madeLoader.nn.update()
    memoryWatch.update()
    if (madeScene != null) shaderWatch.update(madeScene.nn.shaderHalt)
    pipelineSaves.update()
    if (headless != null && number >= headless.frames) return false
    // not before the passes of the program are made: they may have pieces of their own, and a mod may replace them
    if (number == 0) requireKnown(glsl.replacements)
    shadersChange.update(mayBegin = !change.isMaking)

    clock.tick(isEven = !drawnSettings.variableRate)
    number += 1
    passed += dt
    follow()
    if (madeText != null) madeText.nn.clear()
    if (overlay != null) overlay.begin(canvas.shown(0).info.width, canvas.shown(0).info.height, dt)
    if (headless == null) input.read(ofGlfw, overlay, canvas.images.scale) else headless.beforeFrame(number, input)
    input.needsPointer = inspecting != null && inspecting.isOpen
    isTurn = true
    true
  }

  /** A viewer who looks along +z of the pose with y up, through the window. While that lies over three monitors there are three displays, as they stand by [[rig]]: [[MonitorRig.displaysAt]].
   *
   * @param fovY of the picture, of the middle one of three, until the player has told another in the panel of the monitors
   * @param zoom so many times larger than by either */
  def look(pose: Pga3dMotor, fovY: Double = 1.0, zoom: Double = 1.0): Viewpoint = {
    val rig = this.rig
    val isByRig = opened.size == 1 && (monitors.areThree || rig.scaleOfOne != null)
    val viewpoint = look(pose, {
      if (isByRig) seenBy(rig).displaysAt(fovY, canvas.images.windows, monitors.isOverThree, zoom)
      else Displays.single(if (zoom == 1) fovY else 2 * Math.atan(Math.tan(fovY / 2) / zoom), canvas.areas(0).aspect)
    })
    monitors.canShowThree = true
    monitors.usualFovY = fovY
    viewpoint
  }

  /** In one window side by side, or each in a window of its own; with the border of the settings, and by it what the frames of monitors hide: when that
   * changes the [[picture]] is another one from here on. A viewpoint of one's own goes through `canvas.withBorder`. */
  def look(pose: Pga3dMotor, displays: Displays): Viewpoint = {
    lookedThrough = displays
    monitors.canShowThree = displays.screens.size == 3
    monitors.usualFovY = 0
    canvas.look(pose, displays)
  }

  /** with perspective or without, as [[OrbitCamera.isOrthographic]] says; one display, whatever the window lies over */
  def look(camera: OrbitCamera): Viewpoint = look(camera, Displays.single(camera.fovY, canvas.areas(0).aspect).copy(near = camera.near))

  /** @param displays [[OrbitCamera.fovY]] is to be the height of what they show, and `near` is theirs */
  def look(camera: OrbitCamera, displays: Displays): Viewpoint = {
    val viewpoint = look(camera.pose, displays)
    if (camera.isOrthographic && !camera.isFlying) canvas.fromAfar(viewpoint, camera.view.distance) else viewpoint
  }

  /** as the player sits before the monitors, at the true size of the world unless they have told another: `app.look(pose, app.rig)`; `pose` is of the eyes */
  def look(pose: Pga3dMotor, rig: MonitorRig): Viewpoint = {
    val viewpoint = look(pose, seenBy(rig).displays(canvas.images.windows, monitors.isOverThree))
    monitors.canShowThree = true
    viewpoint
  }

  /** the driver hides pixels of a full screen, not of a window beside others */
  private def seenBy(rig: MonitorRig): MonitorRig = {
    val desk = monitors.desk
    if (desk == null) rig else desk.shown(rig)
  }

  /** Where a point of the world is on the displays, as [[text]] takes it: a mark over a thing is `app.text.line("120 m", at.x, at.y, display = at.display)`, and stays at the edge when the
   * thing is beside the picture. Null for what is behind the viewer.
   *
   * @param viewpoint of [[look]] */
  def onDisplay(viewpoint: Viewpoint, point: Pga3dPoint): DisplayPlace | Null = canvas.withoutBorder(viewpoint).onDisplay(point)

  /** how the monitors stand before the player: [[AppMonitors.rig]] */
  def rig: MonitorRig = monitors.rig

  /** ImGui ends the process without them */
  private[engine] def requirePanels(who: String): Unit = {
    if (overlay == null) throw new IllegalStateException(s"$title: $who is drawn by ImGui, make the app with `panels = true`")
  }

  /** Pixels of a window for one of [[width]] and of `input.x`, which the scale of the settings changes: panels of ImGui go by those of the window. */
  def windowShare: Double = canvas.shown(0).info.height.toDouble / height

  /** Where in the first window panels go: the middle one of the displays that [[look]] was given last. In pixels of the window, which are the points of ImGui; those of `app.input.x` and
   * [[pick]] are [[windowShare]] times fewer. */
  def middleDisplay: DisplayArea = {
    val whole = DisplayArea(0, 0, canvas.shown(0).info.width, canvas.shown(0).info.height)
    val displays = lookedThrough
    if (displays == null || opened.length > 1) whole else displays.middleOf(ArraySeq(whole))
  }

  /** Records the frame and shows it: the [[scene]], then the passes of the program, then glass, over both, then the [[lines]]. While no window can be seen
   * `body` is not called, nor before [[isWorldReady]].
   *
   * @param body draws into `picture.kept`, over what is opaque in the scene */
  def draw(viewpoint: Viewpoint)(body: VulkanCommandList => Unit): Unit = {
    if (!isTurn) throw new IllegalStateException(s"$title: draw without a nextFrame before it")
    if (inspecting != null) inspecting.draw()
    isTurn = false
    if (overlay != null) overlay.end()
    if (madeScene != null) viewed.update(madeScene.nn)
    marks.update()
    floorGrid.update()

    if (isSeen) {
      frames.frame { list =>
        val isOverlayShown = !isWorldReady || !canvas.isShownKept
        if (isWorldReady) {
          drawWorld(list, viewpoint)(body)
          note(viewpoint)
          floorGrid.begin(list, picture, shownFor.nn, isFree = !viewed.isDrawn)
        } else canvas.blank(list)
        if (isOverlayShown) {
          if (isWorldReady) paintView(list)
          drawText(list)
          if (overlay != null) overlay.draw(list, canvas.shown(0), opened(0).shownOn)
        }
        show(list)
      }
    } else {
      // uploads go with it, and a window that never had a picture is black
      frames.frame(list => if (canvas.drawn == null) canvas.blank(list))
      if (headless == null) waiting(rest()) else note(viewpoint)
    }
    if (madeLines != null) madeLines.nn.clear()
    if (headless != null) headless.afterFrame(this)
  }

  /** what questions are answered for */
  private def note(viewpoint: Viewpoint): Unit = {
    drawnFor = viewpoint
    shownFor = canvas.withoutBorder(viewpoint)
    drawnInto = picture
  }

  /** the scene alone */
  def draw(viewpoint: Viewpoint): Unit = draw(viewpoint)(_ => ())

  /** What a window shows since the last [[draw]], in memory: for a test that compares, for a remote. It is sRGB of 8 bits whatever the window is sent: of any other signal the picture is drawn once
   * more, as an sRGB screen without corrections would show it. So it is without the overlay, and under the [[floorGrid]], which is not in it; the text and the panels are in such a one only until the
   * next [[nextFrame]]. Whoever asks closes it, and nobody waits before its `await()`.
   * It is there at any time after the first [[draw]], for a window that has got another size too: until something is drawn in that, this is the last picture, as large as it was.
   *
   * @param hasOverlay whether the lines of [[text]] and the panels are in it */
  def shownPixels(window: Int = 0, hasOverlay: Boolean = true): ShownPixels = {
    val shown = shownImages(window).shown(window)
    val pixels = new VulkanReadback("shown", shown.info.width * shown.info.height * 4L)
    pixels.closeOnFailure {
      val isOverlaid = overlay != null || overWindows != null
      val isPicture = shown.info.format == VulkanFormat.Rgba8 && !floorGrid.isOnlySeen
      if (isPicture && (hasOverlay || !isOverlaid)) device.queue.run("shown")(_.read(shown.whole, pixels))
      else canvas.shot(drawnFor, window, pixels)(drawOver(_, _, window, _, hasOverlay))
    }
    new ShownPixels(shown.info.width, shown.info.height, pixels)
  }

  /** [[shownPixels]] as a file */
  def savePng(file: Path, window: Int = 0, hasOverlay: Boolean = true): Unit =
    Using.resource(shownPixels(window, hasOverlay))(shown => VulkanPng.save(shown.width, shown.height, shown.await(), file))

  /** The light that the last [[draw]] has shown in a window, before the glare and the tone: what is linear and not encoded, for a file beside that of [[savePng]] or for numbers. It is as large as what
   * the scene is drawn into for this window, which [[AppSettings.scale]] says, without the border and what the frames of monitors hide. Whoever asks closes it, and nobody waits before its `await()`. */
  def hdrPixels(window: Int = 0): HdrPixels = {
    val images = lightImages(window)
    val area = images.areas(window)
    var pixels: HdrPixels | Null = null
    device.queue.run("light")(list => pixels = images.picture.pixels(list, area.x, area.y, area.width, area.height))
    pixels.nn
  }

  /** those with the last picture of a window: the [[canvas]] may have others by now, for another size, and nothing in them */
  private[prostor] def shownImages(window: Int): CanvasImages = {
    // the one before would be taken for it
    if (headless != null && number > 0 && !isSeen) throw new IllegalStateException(s"$title: frame $number has no picture, by `draws` of the HeadlessRun")
    val images = canvas.drawn
    if (images == null) throw new IllegalStateException(s"$title: a picture is asked for before the first draw, there is none yet")
    if (window >= images.windows.length) throw new IllegalStateException(s"$title: window $window has no picture yet, nothing is drawn since it was added")
    images
  }

  /** the same where light is asked for, and black windows have none */
  private def lightImages(window: Int): CanvasImages = {
    val images = shownImages(window)
    if (drawnFor == null) throw new IllegalStateException(s"$title: light is asked for and nothing is drawn yet")
    images
  }

  /** whether the last [[draw]] has shown something: a window that is minimized keeps what it had */
  def isDrawing: Boolean = isSeen

  /** of the last [[draw]]; `x` and `y` from the top left corner of what all windows show, up to [[width]] and [[height]] or what these were for it: [[shownPixels]] */
  def pixel(x: Int, y: Int): SeenPixel = {
    val images = lightImages(window = 0)
    var pixel: HdrPixel | Null = null
    device.queue.run("pixel")(list => pixel = images.picture.pixel(list, drawnFor.nn, x + images.margin, y + images.margin))
    Using.resource(pixel.nn)(_.await())
  }

  /** What the last [[draw]] shows at a point of the picture, and what is behind it: things of the scene as it is now, those in that pixel from front to back, then those up to 4 pixels beside it, the nearest
   * first. Empty for the sky, beside the displays, and before there is a picture. It waits for the GPU; [[beginPick]] does not.
   *
   * @param x, y as `app.input.x, app.input.y`, up to [[width]] and [[height]]
   * @param without they and all below them are looked through: what is dragged is not hit itself */
  def pick(x: Double, y: Double, without: ArraySeq[SceneNode] = ArraySeq.empty): ArraySeq[SceneHit] = Using.resource(beginPick(x, y, without))(_.await())

  /** [[pick]] that nobody waits for: its `ready` has the hits a frame or two later. Whoever asks closes it. */
  def beginPick(x: Double, y: Double, without: ArraySeq[SceneNode] = ArraySeq.empty): ScenePick = {
    val isInside = x >= 0 && y >= 0 && x < width && y < height
    if (isInside && isSceneDrawn) scene.pick(drawnFor.nn, x.toInt + canvas.images.margin, y.toInt + canvas.images.margin, without) else ScenePick.empty
  }

  /** The times of the last frame that is drawn, by the passes, then which replacements of shaders are not used, and [[shadersFailure]]; waits for the
   * frame. */
  def report: String = {
    device.queue.flush().await()
    reportOf(frames.history.completed)
  }

  private[prostor] def reportOf(last: VulkanFrame | Null): String = {
    val times = if (last == null) s"$title: no frame yet" else VulkanReport.of(last).text
    val unused = glsl.unused.map(replacement => s"not in any shader by now: $replacement")
    val failure = shadersFailure
    (times +: unused :++ Option.when(failure != null)(s"the shaders are as before: ${failure.nn.getMessage}")).mkString("\n")
  }

  /** Why a thing is seen by the last [[draw]] or not, in the scene as it is now; waits for the GPU. `println(app.explain(car.root))` is the short way, and
   * `app.scene.node("car/wheel_fl")` finds a node by its path.
   *
   * @param stand which of the places that its root was added at */
  def explain(node: SceneNode, stand: Int = 0): SceneExplanation = {
    val viewpoint = lastViewpoint("what is seen")
    val found = scene.explain(viewpoint, picture, node, stand, CanvasDisplays.of(canvas.images, viewpoint, shownFor.nn))
    val ofModels = if (madeLoader == null) ArraySeq.empty[String] else madeLoader.nn.notesOf(node) ++ layouts.flatMap(_.notesOf(node))
    val ofLamps = if (madeLights == null) ArraySeq.empty[String] else madeLights.nn.notesOf(node, stand)
    found.copy(notes = found.notes ++ ofModels ++ CoveringThings.notesOf(found, stand, viewpoint.position, pixel => pick(pixel.x, pixel.y)) ++ ofLamps)
  }

  /** what the scene as it is now draws for the last [[draw]], display by display and mirror by mirror; waits for the GPU */
  def counts: SceneCounts = Using.resource(beginCount())(_.await())

  /** [[counts]] that nobody waits for: its `ready` has them a frame or two later. Whoever asks closes it. */
  def beginCount(): SceneCounting = {
    val viewpoint = lastViewpoint("the scene")
    scene.count(viewpoint, picture, CanvasDisplays.of(canvas.images, viewpoint, shownFor.nn))
  }

  /** The eyes of the last [[draw]], by the pixels that [[pixel]] takes. */
  def shownEyes: Viewpoint = {
    lastViewpoint("its eyes")
    val margin = canvas.images.margin
    val shown = shownFor.nn
    shown.copy(groups = shown.groups.map(group => group.copy(x = group.x - margin, y = group.y - margin)), margin = 0)
  }

  /** whether there is something to be told by [[explain]] and [[counts]], which are refused else: a scene, and a frame of it in this picture */
  def isSceneDrawn: Boolean = madeScene != null && (drawnInto eq picture)

  /** The windows are gone at once, whatever is waited for after that: a work or a reading is interrupted, and ends soon. */
  override def close(): Unit = {
    try {
      opened.foreach { window =>
        if (window.window != null) window.window.hide()
      }
      works.close()
    } finally own.close()
  }

  /** for the first picture beside the loop, for one that is drawn already at once: it would go dark; without a window at once too */
  private def prepareWorld(name: String)(make: => Unit): Unit = {
    if (headless != null || drawnFor != null) make else ofWorld += works.begin(name)(_ => make)
  }

  private def drawWorld(list: VulkanCommandList, viewpoint: Viewpoint)(body: VulkanCommandList => Unit): Unit = {
    canvas.begin(list)
    val draws = if (madeScene == null) null else {
      if (madeLoader != null) madeLoader.nn.expose(exposure)
      shadows.settings = drawnSettings.light
      lighting.update()
      drawSolid(list, viewpoint, picture, shadows, exposure)
    }
    body(list)
    if (draws != null) {
      drawBlended(list, draws)
      viewed.draw(list, scene, draws, lighting.drawn)
      if (marks.isAny) marks.draw(list, viewpoint, picture)
    }
    if (madeLines != null) madeLines.nn.draw(list, viewpoint, picture)
    canvas.finish(list, viewpoint)
    if (inspecting != null) inspecting.record(list)
  }

  /** What is opaque in the scene, which is there, with its light.
   *
   * @param maps     of this viewpoint alone, or of the frame
   * @param exposure of this picture, per cd/m² */
  private[engine] def drawSolid(list: VulkanCommandList, viewpoint: Viewpoint, picture: HdrPicture, maps: LightMaps, exposure: Double): SceneDraws = {
    environments.expose(white = 1 / exposure)
    scene.cullsMeshlets = drawnSettings.cullsMeshlets
    val rays = madeRays
    if (rays != null) rays.settings = drawnSettings.rays
    val seen = scene.select(list, viewpoint)
    val light = lighting.draw(list, seen, maps)
    environments.drawLit(list, light.address)
    if (rays != null) rays.follow(list, seen)
    scene.mirrors.draw(list, seen, picture, light)(lighting.drawFar(list, _))
    scene.skipsCovered = drawnSettings.skipsCovered
    val draws = scene.prepass(list, seen, picture)
    scene.opaque(list, draws, light)
    draws
  }

  /** what goes over what [[drawSolid]] has drawn and over the passes of the program */
  private[engine] def drawBlended(list: VulkanCommandList, draws: SceneDraws): Unit = {
    lighting.drawFar(list, draws)
    environments.drawFar(list, draws.selection.sky, draws.selection.viewpoint.origin, draws.groups, draws.picture)
    scene.blended(list, draws, lighting.drawn)
  }

  /** the view, the text and the panels, over a picture that no window shows */
  private def drawOver(list: VulkanCommandList, into: VulkanImage, window: Int, screen: Screen, hasOverlay: Boolean): Unit = {
    val images = canvas.drawn.nn
    if (viewed.isDrawn) viewed.paint(list, madeScene.nn, into, window, images.areas(window), images.scale, screen)
    if (floorGrid.isInPictures) floorGrid.paint(list, images.picture, into, window, images.areas(window), images.scale, screen)
    if (hasOverlay && !isTurn) {
      if (overWindows != null) overWindows.nn.draw(list, into, window, images.windows.length, lookedThrough, screen)
      if (overlay != null && window == 0) overlay.draw(list, into, screen)
    }
  }

  private def paintView(list: VulkanCommandList): Unit = {
    var i = 0
    while (i < opened.length) {
      if (viewed.isDrawn) viewed.paint(list, madeScene.nn, canvas.shown(i), i, canvas.areas(i), canvas.images.scale, opened(i).shownOn)
      floorGrid.paint(list, picture, canvas.shown(i), i, canvas.areas(i), canvas.images.scale, opened(i).shownOn)
      i += 1
    }
    if (viewed.isDrawn) viewed.write(text)
  }

  private def drawText(list: VulkanCommandList): Unit = {
    val text = overWindows
    if (text != null) {
      var i = 0
      while (i < opened.length) {
        text.draw(list, canvas.shown(i), i, opened.length, lookedThrough, opened(i).shownOn)
        i += 1
      }
    }
  }

  private def lastViewpoint(what: String): Viewpoint = {
    if (drawnFor == null || !(drawnInto eq picture)) throw new IllegalStateException(s"$title: it is asked about $what, and nothing is drawn into this picture yet")
    drawnFor.nn
  }

  private def requireKnown(replacements: ArraySeq[GlslReplacement]): Unit = if (replacements.nonEmpty) {
    val ofApp = (environment.glsl +: types.flatMap(own => ArraySeq(own.surface, own.movedPlace))).flatMap(_.pieces) ++ EngineGlsl.pieces
    val known = (ofApp.map(_.name) ++ glsl.names).distinct.sorted
    for (replacement <- replacements if !known.contains(replacement.name)) {
      throw new IllegalArgumentException(s"$title: $replacement, and no shader has such a piece; there are ${known.mkString(", ")}")
    }
  }

  private def loader: ModelLoader = {
    var made = madeLoader
    if (made == null) {
      made = new ModelLoader(scene, works, placeholder, modelCache, tell, modelReaders, maxImageBytes)
      madeLoader = made
    }
    made
  }

  private def formatsOf(settings: AppSettings): VulkanTargetFormats = HdrPicture.formats(settings.samples, colorFormat = settings.color)

  private def prepareScene(scene: Scene, settings: AppSettings): Unit = {
    scene.prepare(formatsOf(settings))
    scene.prepare(settings.mirroring)
  }

  private def isSceneReady(settings: AppSettings): Boolean = {
    val made = madeScene
    made == null || made.isPrepared(settings.mirroring)
  }

  /** any thread */
  private def imagesFor(settings: AppSettings, signals: ArraySeq[VulkanSignal]): CanvasImages = {
    val shown = madeScene
    if (shown != null) prepareScene(shown, settings)
    canvas.make(settings.samples, settings.color, settings.scale, settings.border, signals)
  }

  private def newWindow(scope: CloseableScope, title: String, width: Int, height: Int): GlfwWindow | Null = if (glfw == null) null else {
    windowHints()
    scope.addOrCloseScope(new GlfwWindow(glfw, title, width, height, isShown = false))
  }

  private def newAppWindow(scope: CloseableScope, window: GlfwWindow | Null, title: String, width: Int, height: Int): AppWindow =
    new AppWindow(window, if (window == null || desktop == null) null else scope.addOrCloseScope(new VulkanWindowSurface(title, window)), title, width, height)

  private def windowsOfGlfw: ArraySeq[GlfwWindow] = opened.map(_.window).collect { case window: GlfwWindow => window }

  private def areasOfWindows: ArraySeq[DisplayArea] = DisplayArea.row(opened.map(window => (window.width, window.height)))

  private inline def waiting(inline body: Unit): Unit = {
    val from = System.nanoTime()
    body
    waitedNs += System.nanoTime() - from
  }

  /** the first that has an image is waited for, the others are not: they would add up */
  private def acquire(): Boolean = {
    var isAny = false
    var i = 0
    while (i < opened.length) {
      if (opened(i).acquire(drawnSettings, if (isAny) 0L else 100_000_000L)) isAny = true
      i += 1
    }
    isAny
  }

  /** a hidden window keeps its place in the picture, so the displays of the program fit as before */
  private def hideClosed(): Unit = {
    var i = 0
    while (i < ofGlfw.length) {
      if (ofGlfw(i).isCloseAsked) {
        ofGlfw(i).keepOpen()
        ofGlfw(i).hide()
      }
      i += 1
    }
  }

  /** The canvas goes after the windows: their sizes and what they are sent.
   *
   * @return whether it is for the windows there are: one more waits until it has an area */
  private def follow(): Boolean = {
    val (windows, screens) = (canvas.images.windows, canvas.screens)
    var isSame = windows.length == opened.length && screens.length == opened.length
    var i = 0
    while (isSame && i < opened.length) {
      val window = opened(i)
      isSame = windows(i).width == window.width && windows(i).height == window.height && screens(i) == window.shownOn
      i += 1
    }
    if (!isSame) {
      val shownOn = opened.map(_.shownOn)
      canvas.resize(areasOfWindows, shownOn)
      // a minimized one may have no area, and what is sent changes all the same
      if (canvas.images.windows.length == opened.length) canvas.screens = shownOn
    }
    canvas.images.windows.length == opened.length
  }

  private def show(list: VulkanCommandList): Unit = {
    var i = 0
    while (i < opened.length) {
      val surface = opened(i).surface
      if (surface == null || surface.image != null) appear(opened(i))
      if (surface != null) list.show(canvas.shown(i).whole, surface)
      i += 1
    }
  }

  /** just before its first picture is sent, for on X11 a hidden window keeps none */
  private def appear(window: AppWindow): Unit = {
    window.appear()
    if (!isShown && watch != null) {
      isShown = true
      watch.answered()
    }
  }

  /** nothing else holds the loop back */
  private def rest(): Unit = LockSupport.parkNanos(turnBeganNs + ProstorApp.unseenFrameNs - System.nanoTime())
}


private object ProstorApp {
  /** those of a program and what the settings of light need; a `sun_filter` of its own stays */
  private def shadersFor(light: LightSettings, replacements: ArraySeq[GlslReplacement]): ArraySeq[GlslReplacement] = {
    val ofProgram = replacements.filterNot(_ eq LightGlsl.penumbra)
    if (light.hasPenumbra && !ofProgram.exists(_.name == LightGlsl.sunFilter.name)) ofProgram :+ LightGlsl.penumbra else ofProgram
  }

  private inline val unseenFrameNs = 16_666_667L

  private def atZero: FlatArray[Placement] = FlatArray.from(ArraySeq(Placement.id))
}
