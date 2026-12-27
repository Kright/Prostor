package me.kright.prostor.scene.question

import me.kright.gametools.pga3d.geom.Pga3dSphere
import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import me.kright.prostor.view.{HdrPicture, Viewpoint}
import me.kright.prostor.scene.{CullView, SceneDraws, SceneMirrors, SceneSelection, SeenDisplay, ViewKind, given}
import me.kright.prostor.scene.cull.{ChosenVersion, DisplayCover, SceneCuller}
import me.kright.prostor.scene.gpu.{ObjectTable, PlacedPart}
import me.kright.prostor.scene.mirror.MirrorLayout
import me.kright.prostor.vulkan.struct.GpuArray
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** The scene as it is, looked at once more by a list of its own, which selects and culls as that of a frame does and draws nothing: what it has found comes to
 * the CPU. The next frame does not know of it.
 *
 * @param picture  whose samples and size the frames have
 * @param displays one for each group of `viewpoint`
 * @param cover    what frames of `viewpoint` leave out, null if nothing */
private[scene] final class SceneQuestion(val list: VulkanCommandList, culler: SceneCuller, objects: ObjectTable, mirrors: SceneMirrors,
                                         val viewpoint: Viewpoint, val picture: HdrPicture, displays: ArraySeq[SeenDisplay], cover: DisplayCover | Null)
                                        (using VulkanDevice) extends AutoCloseable {
  if (displays.length != viewpoint.groups.length) {
    throw new IllegalArgumentException(s"${displays.length} displays are named, and the viewpoint has ${viewpoint.groups.length} groups")
  }

  /** for what else is made for the answer */
  val scope: CloseableScope = new CloseableScope
  /** good in [[list]] alone, as [[draws]] are */
  val seen: SceneSelection = culler.select(list, viewpoint, isFrame = false)
  seen.leaveDark()
  val samples: Int = picture.samples
  val bucketCount: Int = seen.bucketCount
  val parts: ArraySeq[PlacedPart] = objects.placedParts

  /** of the groups of [[viewpoint]] */
  val draws: SceneDraws = culler.cull(list, seen, CullView.ofDisplays(viewpoint), samples, viewpoint.groups, countsMeshlets = true)

  private val chosen: VulkanReadback | Null = if (seen.objectCount == 0) null else scope.closeOnFailure {
    val part = seen.chosen.buffer.slice(0, seen.objectCount)
    val to = scope(new VulkanReadback("scene/question", part.bytes))
    list.read(part, to)
    to
  }
  private lazy val versions = GpuArray[ChosenVersion](chosen.nn.await())

  /** as those of [[viewpoint]] */
  val displayViews: ArraySeq[AskedView] = scope.closeOnFailure {
    val lists = new AskedLists(scope, list, draws)
    val shown = if (cover == null || seen.objectCount == 0) lists
      else new AskedLists(scope, list, culler.cullShown(list, seen, CullView.ofDisplays(viewpoint), samples, cover, viewpoint.groups, isAsked = true), isOfDepth = true)
    displays.zipWithIndex.map { (display, i) =>
      new AskedView(display.name, ViewKind.Display, viewpoint.groups(i), display.group, viewpoint.origin, lists, i, shown)
    }
  }

  val views: ArraySeq[AskedView] = displayViews ++ scope.closeOnFailure(mirrorViews)

  def isReady: Boolean = chosen == null || chosen.ready != null

  def await(): Unit = if (chosen != null) chosen.await()

  /** as it is drawn, once [[isReady]] */
  def shownAt(slot: Int): ChosenVersion = versions(slot).shownWith(samples)

  /** where it is now, as far as its vertices reach */
  def ballOf(placed: PlacedPart, slot: Int): Pga3dSphere = objects.ballOf(placed, slot)

  override def close(): Unit = scope.close()

  private def mirrorViews: ArraySeq[AskedView] = {
    val layout = new MirrorLayout
    val groups = mirrors.placed(layout, seen, picture, isFrame = false)
    if (groups.isEmpty) return ArraySeq.empty

    val lists = new AskedLists(scope, list, culler.cull(list, seen, CullView.of(groups, viewpoint.origin, ViewKind.Mirror), samples, groups, countsMeshlets = true))
    groups.zipWithIndex.map { (group, i) =>
      val node = seen.mirrors.find(_.shape eq layout.views(i).glass).get.node
      new AskedView(s"the mirror $node", ViewKind.Mirror, group, screen = null, viewpoint.origin, lists, i, shown = lists)
    }
  }
}
