package me.kright.prostor.scene.cull

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.{HdrPicture, ViewGroup, Viewpoint}
import me.kright.prostor.scene.{CullView, LodRule, ReadyVersions, SceneDraws, SceneSelection, given}
import me.kright.prostor.scene.gpu.{ListOwnedPool, SceneTables}
import me.kright.prostor.vulkan.struct.GpuAddress
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** Chooses versions of objects and finds what is seen, on the GPU. What it hands out lives as long as its command list, so several
 * viewpoints and several sets of views stand side by side in one. */
private[scene] final class SceneCuller(tables: SceneTables, rule: LodRule[?], compiler: ShaderCompiler)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val selections = scope.addOrCloseScope(new ListOwnedPool(() => new SceneSelection(tables)))
  private val allDraws = scope.addOrCloseScope(new ListOwnedPool(() => new SceneDraws))
  private val versions = scope.addOrCloseScope(new VersionsPass(rule, compiler))
  private val culling = scope.addOrCloseScope(new CullPass(compiler))
  private val starts = scope.addOrCloseScope(new StartsPass(compiler))
  private val commands = scope.addOrCloseScope(new CommandsPass(compiler))
  private val blended = scope.addOrCloseScope(new BlendedPass(compiler))
  private val pyramids = scope.addOrCloseScope(new PyramidPass(compiler))
  private val hasMeshlets = tables.mostBatches > 0
  /** null until [[prepareMeshlets]] */
  @volatile private var meshlets: MeshletPasses | Null = null

  @volatile private var culledByPieces = hasMeshlets

  /** Whether a mesh that is cut is drawn by pieces where the eyes of the views are told, in a scene that has any. */
  def cullsMeshlets: Boolean = culledByPieces

  def cullsMeshlets_=(value: Boolean): Unit = if (hasMeshlets) culledByPieces = value

  private var ofReady: ReadyVersions | Null = null

  /** null: any version may be drawn */
  def ready: ReadyVersions | Null = ofReady

  def ready_=(value: ReadyVersions | Null): Unit = {
    if (value != null) versions.prepareReady()
    ofReady = value
  }

  /** Before the first [[select]] that finds a mesh of so many pieces that it goes by them, on any thread. What is there takes no time, and a scene without meshlets needs nothing. */
  def prepareMeshlets(): Unit = if (hasMeshlets && meshlets == null) scope.synchronized {
    if (meshlets == null) meshlets = scope(new MeshletPasses(compiler, starts))
  }

  /** Sends what has changed in the scene and chooses a version for every object. By the thread that changes the scene.
   *
   * @param isFrame as in [[SceneTables.update]] */
  def select(list: VulkanCommandList, viewpoint: Viewpoint, isFrame: Boolean = true): SceneSelection = {
    tables.update(list, isFrame)
    val seen = selections.take(list)
    seen.begin(list, viewpoint, cullsMeshlets)
    if (seen.objectCount > 0) {
      val ready = ofReady
      val ofFrame = if (ready == null) GpuAddress[ReadyVersionsFrame](0) else ready.prepare(list, seen, isFrame)
      if (ready == null || ofFrame.bits == 0) versions.record(list, seen)
      else {
        versions.recordReady(list, seen, ready, ofFrame)
        if (isFrame) ready.heard(list)
      }
      if (ready != null && isFrame && !ready.changed.isEmpty) tables.objects.changeVersions(ready.changed, viewpoint.position, ready.metres)
    }
    seen
  }

  /** Finds what each view sees, on the thread that records `list`.
   *
   * Culling of a selection goes before a later [[select]] of the same list that finds the scene changed.
   *
   * @param views from the origin of the viewpoint
   * @param samples of a pixel of the picture they are drawn into
   * @param groups  that `views` were made of; without them nothing goes by pieces
   * @param countsMeshlets see [[MeshletDraws.isCounted]] */
  def cull(list: VulkanCommandList, seen: SceneSelection, views: ArraySeq[CullView], samples: Int, groups: ArraySeq[ViewGroup] = ArraySeq.empty,
           countsMeshlets: Boolean = false): SceneDraws = {
    val listCount = SceneCuller.listsOf(views)
    SceneCuller.requireRoom(seen.objectCount, listCount)
    val draws = begin(list, seen, listCount, samples, hasDepthLists = false, groups, countsMeshlets)
    if (seen.objectCount > 0) {
      draws.clear(list)
      culling.record(list, draws, views)
      listUp(list, draws, views, pyramid = null)
    }
    draws
  }

  /** The first part of a frame that draws nothing behind other things: of what the displays see, what the last frame has shown. The other lists are empty.
   *
   * @param views  one list for each display, where [[SceneCuller.hasRoomForParts]]
   * @param groups as in [[cull]]
   * @param isAsked of a frame that is over, for a question: pieces are left out by the depth that `cover` has of it, and counted as in [[cull]] */
  def cullShown(list: VulkanCommandList, seen: SceneSelection, views: ArraySeq[CullView], samples: Int, cover: DisplayCover,
                groups: ArraySeq[ViewGroup] = ArraySeq.empty, isAsked: Boolean = false): SceneDraws = {
    val draws = begin(list, seen, SceneCuller.listsOf(views), samples, hasDepthLists = true, groups, countsMeshlets = isAsked)
    draws.clear(list)
    culling.recordShown(list, draws, views, cover)
    listUp(list, draws, views, if (isAsked) cover.pyramid else null)
    draws
  }

  /** The second part, once the depth of the first is drawn: all that is not behind it, and the depth lists have what was not drawn yet.
   *
   * @param draws of [[cullShown]] */
  def cullUncovered(list: VulkanCommandList, draws: SceneDraws, views: ArraySeq[CullView], cover: DisplayCover): Unit = {
    pyramids.record(list, cover.pyramid, draws.picture, draws.groups)
    draws.clear(list)
    culling.recordUncovered(list, draws, views, cover)
    listUp(list, draws, views, cover.pyramid)
    cover.keep(list, draws)
  }

  /** After [[cull]]: which picture and which part of it the lists are drawn into. What is blended is sorted from the eyes of `groups`. */
  def drawInto(list: VulkanCommandList, draws: SceneDraws, picture: HdrPicture, groups: ArraySeq[ViewGroup]): Unit = {
    draws.drawInto(list, picture, groups)
    blend(list, draws)
  }

  /** the commands of what is blended */
  def blend(list: VulkanCommandList, draws: SceneDraws): Unit = {
    if (draws.blended.size > 0) commandsFor(list, draws, draws.blended.drawn, draws.blended.size, draws.blended.commands.buffer)
  }

  /** After [[cull]]: a command for each of some objects, empty where a list does not see it. In the middle of a switch it is of the finer version.
   *
   * @param drawn  list after list
   * @param inList how many of them */
  def commandsFor(list: VulkanCommandList, draws: SceneDraws, drawn: GpuAddress[DrawnObject], inList: Int, commands: VulkanBuffer[DrawIndexed]): Unit =
    blended.record(list, draws, drawn, inList, commands)

  override def close(): Unit = scope.close()

  private def begin(list: VulkanCommandList, seen: SceneSelection, listCount: Int, samples: Int, hasDepthLists: Boolean, groups: ArraySeq[ViewGroup],
                    countsMeshlets: Boolean): SceneDraws = {
    requireUsable(list, seen)
    if (Integer.bitCount(samples) != 1 || samples > 8) {
      throw new IllegalArgumentException(s"a picture of $samples samples a pixel is culled for, 1, 2, 4 or 8 are possible")
    }
    val draws = allDraws.take(list)
    val eyes = if (seen.hasMeshlets) PyramidView.of(groups, seen.viewpoint.origin) else PyramidView.none
    draws.begin(seen, listCount, samples, hasDepthLists, eyes, countsMeshlets)
    draws
  }

  /** the commands of what is seen */
  private def listUp(list: VulkanCommandList, draws: SceneDraws, views: ArraySeq[CullView], pyramid: DepthPyramid | Null): Unit = {
    if (draws.hasMeshlets) meshlets.nn.record(list, draws, views, pyramid, tables.leastMeshlets)
    else {
      starts.record(list, draws.selection, draws)
      commands.record(list, draws)
    }
  }

  private def requireUsable(list: VulkanCommandList, seen: SceneSelection): Unit = {
    if (!seen.isOf(list)) {
      throw new IllegalStateException(s"the list \"${list.label}\" culls a selection of another list, or of one that is submitted or given up")
    }
    if (tables.isChangedAfter(seen.changesSent, list)) {
      throw new IllegalStateException(s"the list \"${list.label}\" culls a selection after a later one that has brought changes of the scene: " +
        "what looks at a selection is culled before the next `select`")
    }
  }
}


private[scene] object SceneCuller {
  def listsOf(views: ArraySeq[CullView]): Int = {
    var last = -1
    for (i <- FastRange(views.length)) {
      val list = views(i).list
      if (list < 0 || list >= SceneDraws.mostLists) {
        throw new IllegalArgumentException(s"a view goes into the list $list, and one set of draws has ${SceneDraws.mostLists}: " +
          "cull the rest by another call")
      }
      last = Math.max(last, list)
    }
    if (last < 0) throw new IllegalArgumentException("culling without a view")
    last + 1
  }

  def requireRoom(objects: Int, lists: Int): Unit = {
    if (!hasRoom(objects, lists)) {
      throw new IllegalArgumentException(s"$objects objects in $lists lists: one set of draws has ${SceneDraws.mostPlaces} places, cull the views by several calls")
    }
  }

  /** for twice as many lists as displays */
  def hasRoomForParts(objects: Int, displays: Int): Boolean = 2 * displays <= SceneDraws.mostLists && hasRoom(objects, 2 * displays)

  private def hasRoom(objects: Int, lists: Int): Boolean = ObjectGroups.countFor(objects).toLong * ObjectGroups.size * lists <= SceneDraws.mostPlaces
}
