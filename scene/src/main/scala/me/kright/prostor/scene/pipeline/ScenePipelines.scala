package me.kright.prostor.scene.pipeline

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.{MaterialType, SceneLighting, SceneMirroring, SceneReflections, ShaderCompiling, ShaderHalt, SkyReflections}
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanDevice, VulkanTargetFormats}

import java.util.concurrent.atomic.AtomicInteger
import scala.collection.immutable.ArraySeq

/** All that draws a scene, for every kind of things it has met and every picture it was prepared for. Any thread; in whatever order
 * kinds, pictures and what is mirrored come, each is made for each of the others. What makes pipelines returns when they are there, and how many programs had some to be made.
 *
 * @param mirroring what traced materials mirror at first */
private[scene] final class ScenePipelines(compiler: ShaderCompiler, environment: GlslPiece, lighting: SceneLighting, reflections: SceneReflections, types: ArraySeq[MaterialType[?]],
                                          helpers: SideBySide, compiling: ShaderCompiling = ShaderCompiling.WhenNeeded, mirroring: SceneMirroring = SceneMirroring.World)
                                         (using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val materials: MaterialPipelines = scope.addOrCloseScope(new MaterialPipelines(compiler, environment, lighting, types, reflections, helpers))
  val background: SceneBackground = scope.addOrCloseScope(new SceneBackground(compiler, environment))

  // under the lock, which is not held while pipelines are made
  private var met = MetByScene(kinds = asked(ArraySeq(DrawKind.first)), formats = ArraySeq.empty, hasViews = false, hasPicks = false,
    mirroring = if (compiling == ShaderCompiling.Beforehand) SceneMirroring.values.toSet else Set(mirroring))
  private var mirroringMade = met.mirroring
  private val left = new AtomicInteger
  @volatile private var halt: ShaderHalt | Null = null

  /** programs that are being made or wait for that, for whoever has asked */
  def inWork: Int = left.get

  /** the last one, or null */
  def lastHalt: ShaderHalt | Null = halt

  def prepare(formats: VulkanTargetFormats): Int = {
    val now = meet(met => met.copy(formats = (met.formats :+ formats).distinct))
    make(now.copy(formats = ArraySeq(formats)), if (formats.colors.isEmpty) ArraySeq.empty else ArraySeq(() => background.prepare(formats)))
  }

  /** The first kind is not waited for: [[prepare]] of the formats has it always, and is over before a frame draws into them. */
  def prepare(kinds: ArraySeq[DrawKind]): Int = {
    val more = asked(kinds).filterNot(_ == DrawKind.first)
    val known = synchronized(met.kinds)
    val now = meet(met => met.copy(kinds = (met.kinds ++ more).distinct))
    try make(now.copy(kinds = more)) catch {
      case e: Throwable =>
        // one whose text is wrong would fail every `prepare` after this
        meet(met => met.copy(kinds = met.kinds.filter(kind => known.contains(kind) || !more.contains(kind))))
        throw e
    }
  }

  /** as for a picture of other formats */
  def prepare(mirroring: SceneMirroring): Int = {
    val count = make(meet(met => met.copy(mirroring = met.mirroring + mirroring)))
    synchronized(mirroringMade += mirroring)
    count
  }

  def isReady(mirroring: SceneMirroring): Boolean = (reflections eq SkyReflections) || synchronized(mirroringMade.contains(mirroring))

  /** Makes what a frame cannot go on without, and tells of it if that has taken time. */
  def halting(cause: => String)(prepare: => Int): Unit = {
    val begun = System.nanoTime()
    val count = prepare
    if (count > 0) halt = ShaderHalt(cause, count, (System.nanoTime() - begun) / 1e9)
  }

  /** for every [[SceneView]]: what comes later has them from the start */
  def prepareViews(): Int = run(questionsOf(meet(_.copy(hasViews = true)).copy(hasPicks = false)))

  /** for every [[ScenePick]]: what comes later has them from the start */
  def preparePicks(): Int = run(questionsOf(meet(_.copy(hasPicks = true)).copy(hasViews = false)))

  def requirePrepared(formats: VulkanTargetFormats): Unit = {
    if (!synchronized(met).formats.contains(formats)) {
      throw new IllegalStateException(s"the scene is not prepared for a picture of $formats: call `Scene.prepare` before the first frame that draws into it")
    }
  }

  override def close(): Unit = scope.close()

  private def asked(kinds: ArraySeq[DrawKind]): ArraySeq[DrawKind] =
    if (compiling == ShaderCompiling.Beforehand) kinds.map(_.materialType).distinct.flatMap(DrawKind.allOf) else kinds.distinct

  private def meet(more: MetByScene => MetByScene): MetByScene = synchronized {
    met = more(met)
    met
  }

  private def make(now: MetByScene, others: ArraySeq[() => Unit] = ArraySeq.empty): Int = {
    val wanted = (for (kind <- now.kinds; formats <- now.formats) yield materials.wanted(kind, formats, now.mirroring)).flatten.distinct
    run(WantedPipeline.jobsOf(wanted) ++ others ++ questionsOf(now))
  }

  private def run(jobs: ArraySeq[() => Unit]): Int = {
    val done = new AtomicInteger
    left.addAndGet(jobs.size)
    try helpers.run(jobs.map { job => () =>
      job()
      done.incrementAndGet()
      left.decrementAndGet()
    }) finally left.addAndGet(done.get - jobs.size)
    jobs.size
  }

  private def questionsOf(now: MetByScene): ArraySeq[() => Unit] = {
    val types = now.kinds.map(_.materialType).distinct
    val views = if (now.hasViews) for (typeName <- types; formats <- now.formats if formats.colors.nonEmpty) yield () => materials.prepareViews(typeName, formats) else ArraySeq.empty[() => Unit]
    val picks = if (now.hasPicks) types.map(typeName => () => materials.preparePicks(typeName)) else ArraySeq.empty[() => Unit]
    views ++ picks
  }
}
