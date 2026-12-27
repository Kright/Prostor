package me.kright.prostor.scene.question

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.view.ViewGroup
import me.kright.prostor.scene.{MaterialCoverage, ViewVerdict, given}
import me.kright.prostor.scene.cull.{DrawnObject, SceneCuller}
import me.kright.prostor.scene.gpu.PlacedPart
import me.kright.prostor.scene.pipeline.SceneDrawer
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** Draws some parts into a depth of their own, twice: each alone, then each once more over all that the scene has. So it is known which of them leave pixels,
 * and which are behind other things. In the list of `question`.
 *
 * @param parts those that are not hidden */
private[scene] final class DepthTest(question: SceneQuestion, parts: ArraySeq[PlacedPart], culler: SceneCuller, drawer: SceneDrawer)(using VulkanDevice) {
  import question.{draws, list, picture, scope, seen}

  private val views = question.displayViews
  private val groups = question.viewpoint.groups
  private val (alone, amongAll) = {
    def questions(name: String): VulkanSamplesPassed =
      scope(new VulkanSamplesPassed(s"scene/question/$name", list, Math.max(parts.length * views.length, 1), picture.layers))

    (questions("alone"), questions("among_all"))
  }
  private val coverages = parts.map(part => seen.bucket(part.bucket).coverage)
  record()
  private lazy val leavesPixels = alone.await()
  private lazy val isBefore = amongAll.await()

  /** for a part that is drawn on the screen of `view` */
  def verdictOf(part: Int, view: Int): ViewVerdict = {
    if (!leavesPixels(part * views.length + view)) ViewVerdict.Pixelless
    else if (coverages(part) == MaterialCoverage.Marking) ViewVerdict.Drawn
    else if (isBefore(part * views.length + view)) ViewVerdict.Seen
    else ViewVerdict.Covered
  }

  private def record(): Unit = {
    val info = picture.depth.info
    val depth = scope(new VulkanImage(info.copy(label = "scene/question/depth")))
    val cleared = new VulkanRenderPass("question/cleared", ArraySeq.empty, VulkanAttachment(depth.whole, VulkanLoad.ClearDepth(0f)))
    val kept = new VulkanRenderPass("question/kept", ArraySeq.empty, VulkanAttachment(depth.whole, VulkanLoad.Keep))

    val firsts = parts.scanLeft(0)(_ + _.count)
    val slots = parts.flatMap(part => part.firstSlot until part.firstSlot + part.count)
    val commands = scope(new VulkanBuffer[DrawIndexed]("scene/question/commands", groups.length * slots.length))
    val drawn = list.write(groups.length * slots.length)(i => DrawnObject(slots(i % slots.length), eighths = 0))
    culler.commandsFor(list, draws, drawn, slots.length, commands)
    draws.drawInto(list, picture, groups)

    def ask(pass: VulkanRenderPass, passed: VulkanSamplesPassed, isAlone: Boolean): Unit = for (view <- FastRange(groups.length)) {
      val screen = views(view).screen
      if (screen != null) {
        val group = groups(view)
        val shown = DepthTest.within(group, screen)
        seen.buffers.declareReads(list)
        list.reads(commands)
        list.render(pass, group.x, group.y, group.width, group.height) { render =>
          for (k <- FastRange(parts.length)) {
            if (isAlone) render.clearDepth(0f)
            render.within(shown.x, shown.y, shown.width, shown.height)
            val bucket = seen.bucket(parts(k).bucket)
            val solid = if (bucket.coverage.isSolid) bucket else bucket.copy(coverage = MaterialCoverage.Opaque)
            drawer.bindDepth(render, seen, solid, picture.colorOverDepth.targets, draws.views(view), drawn, draws.samples)
            render.asking(passed, k * views.length + view) {
              render.drawIndirect(commands.slice(view * slots.length + firsts(k), parts(k).count))
            }
          }
        }
      }
    }

    ask(cleared, alone, isAlone = true)
    drawer.depth(list, draws, cleared)
    ask(kept, amongAll, isAlone = false)
  }
}


private[scene] object DepthTest {
  /** the pixels of `group` that `screen` shows: the same eye looks through both */
  def within(group: ViewGroup, screen: ViewGroup): (x: Int, y: Int, width: Int, height: Int) = {
    val (whole, part) = (group.cameras(0).window, screen.cameras(0).window)
    val (acrossPixel, upPixel) = (whole.width / group.width, whole.height / group.height)
    val left = Math.clamp(Math.round((part.left - whole.left) / acrossPixel), 0, group.width - 1)
    val top = Math.clamp(Math.round((whole.top - part.top) / upPixel), 0, group.height - 1)
    (x = group.x + left,
      y = group.y + top,
      width = Math.clamp(Math.round(part.width / acrossPixel), 1, group.width - left),
      height = Math.clamp(Math.round(part.height / upPixel), 1, group.height - top))
  }
}
