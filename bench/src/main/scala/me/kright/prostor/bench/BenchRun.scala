package me.kright.prostor.bench

import me.kright.prostor.engine.*
import me.kright.prostor.view.{EnvironmentStack, Viewpoint}
import me.kright.prostor.scene.{CullView, CulledReadback}
import me.kright.prostor.smoke.Smoke
import me.kright.prostor.vulkan.*
import me.kright.gametools.util.CloseableScope

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** A scene that is open on a device, of one thread.
 *
 * @param card a part of its name; the first that will do if it is empty */
final class BenchRun(val scene: BenchScene, models: BenchModels, card: String) extends AutoCloseable {
  private val ofScene = if (scene.hasMeshlets) models.cut else models
  val app: ProstorApp = new ProstorApp(scene.name, scene.width, scene.height, new HeadlessRun(Int.MaxValue),
    environment = scene.environment(ofScene),
    startWith = _.nearest(scene.settings),
    card = _.devices.find(_.name.contains(card)).orNull,
    types = scene.types,
    sceneLimits = _ => scene.sceneLimits,
    hasRays = scene.hasRays,
    hasMeshlets = scene.hasMeshlets,
    shaders = scene.shaders,
    // an image prepared by another tree would hide what this one makes of it
    cache = if (scene.sceneLimits == null) null else models.cache)
  private val look = try scene.open(app, ofScene) catch {
    case e: Throwable =>
      app.close()
      throw e
  }
  private var last: Viewpoint | Null = null

  def draw(frames: Int): Unit = {
    for (_ <- 0 until frames) {
      app.nextFrame()
      val view = look()
      app.draw(view.viewpoint)(view.passes)
      last = view.viewpoint
    }
  }

  /** until the GPU is done with all that is drawn */
  def finish(): Unit = {
    import app.given
    app.device.queue.flush().await()
  }

  /** of the last frame that is drawn */
  def facts: FrameFacts = {
    finish()
    val frame = VulkanReport.of(app.frames.history.completed.nn)
    FrameFacts(culled ++ FrameFacts.ofPasses(frame) :+ (FrameFacts.memory, s"$memory bytes"))
  }

  override def close(): Unit = app.close()

  /** Of buffers the largest of each label: how many lists hold one of their own depends on how soon the GPU was done. So do the blocks of structures for rays, which are left out. */
  private def memory: Long = {
    val (images, buffers) = app.device.lifetimes.live.filterNot(_.isInstanceOf[VulkanStructureMemory]).partition(_.isInstanceOf[VulkanImage])
    images.map(_.allocatedBytes).sum + buffers.groupMapReduce(_.label)(_.allocatedBytes)(Math.max).values.sum
  }

  /** what the GPU has chosen to draw, told by the same viewpoint once more */
  private def culled: ArraySeq[(String, String)] = Using.resource(new CloseableScope) { scope =>
    import app.given
    var readback: CulledReadback | Null = null
    app.device.queue.run("bench/culled") { list =>
      val seen = app.scene.select(list, last.nn)
      val environments = new EnvironmentStack(app.environment)
      val smoke = environments.find[Smoke]
      // `app.lights` and `app.shadows` are made when somebody asks, and a scene with neither is measured without them
      if (smoke != null && smoke.lamps != null) environments.drawLit(list, app.lights.draw(list, seen, app.shadows).address)
      readback = new CulledReadback(scope, list, seen, app.scene.prepass(list, seen, app.picture), CullView.ofDisplays(last.nn))
    }
    val rows = readback.nn.await().rows.map(row => (row, row.shown(app.device.has(VulkanFeature.DrawIndirectCount))))
    val commands = rows.flatMap(_._2)
    ArraySeq(
      "triangles" -> commands.map(command => command.indexCount.toLong * command.instanceCount / 3).sum.toString,
      "objects" -> commands.map(_.instanceCount.toLong).sum.toString,
      "switching" -> rows.filter(_._1.isSwitching).flatMap(_._2).map(_.instanceCount.toLong / 2).sum.toString,
      "commands" -> commands.size.toString)
  }
}
