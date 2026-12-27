package me.kright.prostor.scene

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.view.{GpuView, HdrPicture, ViewGroup}
import me.kright.prostor.scene.cull.{BlendedDraws, DrawnObject, GroupOrder, MeshletBatch, MeshletDraws, ObjectGroups, PyramidView}
import me.kright.prostor.scene.gpu.{ListOwned, ScratchBuffer}
import me.kright.prostor.vulkan.struct.GpuAddress
import me.kright.prostor.vulkan.{DrawIndexed, VulkanCommandList, VulkanDevice, VulkanSlice, VulkanTargetFormats}

import scala.collection.immutable.ArraySeq

/** What a set of views shows, a list of draws for each display: indirect commands by buckets, plain ones and those of objects in the
 * middle of a switch. Made by [[Scene.prepass]], good in its command list alone. */
final class SceneDraws private[scene](using VulkanDevice) extends ListOwned {
  private var ofSelection: SceneSelection | Null = null
  private var lists = 0
  private var hasDepthLists = false
  private var ofPixel = 0
  private var ofPicture: HdrPicture | Null = null
  private var ofGroups = ArraySeq.empty[ViewGroup]
  private val viewsOfDisplays = new Array[Long](SceneDraws.mostLists)

  /** two words of bits for each 64 objects and list, of [[allLists]] */
  val seen: ScratchBuffer[Int] = new ScratchBuffer("scene/seen")
  /** for each list, row and 64 objects: where their commands begin in the row */
  val starts: ScratchBuffer[Int] = new ScratchBuffer("scene/starts")
  /** how many commands are written, for each list and row */
  val lengths: ScratchBuffer[Int] = new ScratchBuffer("scene/lengths")
  /** list after list, row after row */
  val commands: ScratchBuffer[DrawIndexed] = new ScratchBuffer("scene/commands")
  /** list after list, each with a place for every object; then the objects that go by pieces, for all lists together */
  val drawn: ScratchBuffer[DrawnObject] = new ScratchBuffer("scene/drawn")

  private[scene] val blended = new BlendedDraws
  private[scene] val meshlets = new MeshletDraws(this)
  /** [[MeshletDraws.isOn]]: a frame without pieces looks at nothing else of theirs */
  private[scene] var hasMeshlets = false

  def selection: SceneSelection = ofSelection.nn

  /** a list for each display */
  def listCount: Int = lists

  /** Where nothing is drawn that is behind other things, the depth goes in two parts, by lists of its own after those of the displays: as many again. */
  private[scene] def allLists: Int = if (hasDepthLists) 2 * lists else lists

  /** the next part of the depth of a display */
  private[scene] def depthListOf(display: Int): Int = if (hasDepthLists) lists + display else display

  /** of a pixel, that versions share */
  def samples: Int = ofPixel

  /** what [[Scene.prepass]] has drawn into */
  def picture: HdrPicture = {
    val picture = ofPicture
    if (picture == null) throw new IllegalStateException("these draws are culled and have no picture yet")
    picture
  }

  private[scene] def requireOf(list: VulkanCommandList): Unit = {
    if (!isOf(list)) throw new IllegalStateException(s"the list \"${list.label}\" draws what another list has culled, or one that is submitted or given up")
  }

  /** what the lists are drawn into, a rectangle of [[picture]] for each */
  def groups: ArraySeq[ViewGroup] = ofGroups

  /** of the pass of colour */
  private[scene] def formats: VulkanTargetFormats = picture.colorOverDepth.targets

  /** `views.at[gl_ViewIndex]` of shaders: the cameras of number `display` of [[groups]], for passes of one's own in the same list */
  def views(display: Int): GpuAddress[GpuView] = GpuAddress(viewsOfDisplays(display))

  /** The commands of a bucket that has objects. The first [[lengthOf]] of them are written, the rest are what `clearDraws` leaves.
   *
   * @param isSwitching two for each version, the finer and the coarser */
  def commandsOf(list: Int, bucket: Int, isSwitching: Boolean): VulkanSlice[DrawIndexed] = {
    val count = if (isSwitching) selection.objectCountOf(bucket) * GroupOrder.commandsOf(isSwitching) else roomOfPlain(bucket)
    commands.buffer.slice(list * roomOfList + firstOfRow(GroupOrder.rowOf(bucket, isSwitching)), count)
  }

  def lengthOf(list: Int, bucket: Int, isSwitching: Boolean): VulkanSlice[Int] = {
    lengths.buffer.slice(list * rowCount + GroupOrder.rowOf(bucket, isSwitching), 1)
  }

  /** of a list */
  private[scene] def rowCount: Int = GroupOrder.rowOf(selection.bucketCount + 1, isSwitching = false)

  /** commands of a list, if all its objects are seen in the worst case of either row */
  private[scene] def roomOfList: Int = firstOfRow(rowCount)

  /** the first command of a row, among those of a list */
  private[scene] def firstOfRow(row: Int): Int = {
    val bucket = GroupOrder.bucketOf(row)
    val ofWhole = selection.objectsBefore(bucket) * SceneDraws.commandsOfObject + (if (GroupOrder.isSwitching(row)) selection.objectCountOf(bucket) else 0)
    if (hasMeshlets) ofWhole + meshlets.commandsBefore(row) else ofWhole
  }

  private def roomOfPlain(bucket: Int): Int = selection.objectCountOf(bucket) + (if (hasMeshlets) meshlets.commandsOf(bucket) else 0)

  /** what [[commands]] have room for
   *
   * @param batches of pieces, in each list */
  private[scene] def commandsWith(batches: Int): Int = allLists * (selection.objectRoom * SceneDraws.commandsOfObject + batches * MeshletBatch.mostRuns)

  /** elements of [[drawn]] before those of objects that go by pieces */
  private[scene] def drawnInLists: Int = allLists * ObjectGroups.countFor(selection.objectRoom) * ObjectGroups.size

  /** of [[seen]] */
  private[scene] def seenWords: Int = allLists * ObjectGroups.countFor(selection.objectCount) * 2

  /** the same for as many objects as the scene was made for */
  private[scene] def seenRoom: Int = allLists * ObjectGroups.countFor(selection.objectRoom) * 2

  /** @param eyes of the views, for pieces: without them all is drawn whole
   *  @param countsMeshlets see [[MeshletDraws.isCounted]] */
  private[scene] def begin(of: SceneSelection, listCount: Int, samples: Int, hasDepthLists: Boolean = false,
                           eyes: ArraySeq[PyramidView] = PyramidView.none, countsMeshlets: Boolean = false): Unit = {
    ofSelection = of
    lists = listCount
    this.hasDepthLists = hasDepthLists
    ofPixel = samples
    ofPicture = null
    if (of.objectRoom > 0) {
      if (hasMeshlets || eyes.nonEmpty) {
        meshlets.begin(eyes, countsMeshlets, mostPlaces = SceneDraws.mostPlaces - drawnInLists)
        hasMeshlets = meshlets.isOn
      }
      val batches = if (hasMeshlets) meshlets.roundedRoom else 0
      val groups = ObjectGroups.countFor(of.objectRoom)
      val rows = Math.max(rowCount, SceneDraws.leastRows)
      seen.fit(seenRoom)
      starts.fit(allLists * rows * groups)
      lengths.fit(allLists * rows)
      commands.fit(commandsWith(batches))
      drawn.fit(drawnInLists + batches)
    }
  }

  /** what of the buffers these lists take: another set of draws, of more views, may have made them larger */
  private[scene] def clear(list: VulkanCommandList): Unit =
    list.clearDraws(commands.buffer, firstDraw = 0, drawCount = allLists * roomOfList, lengths.buffer, firstCount = 0, countCount = allLists * rowCount)

  /** the lists go to the groups, one after another */
  private[scene] def drawInto(list: VulkanCommandList, into: HdrPicture, groups: ArraySeq[ViewGroup]): Unit = {
    ofPicture = into
    ofGroups = groups
    for (display <- FastRange(groups.length)) {
      viewsOfDisplays(display) = groups(display).write(list, selection.viewpoint.origin, into).bits
    }
    blended.sort(list, selection.blended, groups)
  }

  /** the next bracket of `list` draws these */
  private[scene] def declareReads(list: VulkanCommandList): Unit = {
    selection.buffers.declareReads(list)
    if (selection.objectCount > 0) list.reads(drawn.buffer).reads(commands.buffer).reads(lengths.buffer)
    if (blended.size > 0) list.reads(blended.commands.buffer)
  }

  override def close(): Unit = {
    seen.close()
    starts.close()
    lengths.close()
    commands.close()
    blended.close()
    meshlets.close()
    drawn.close()
  }
}


object SceneDraws {
  /** one bit each in a word of the shader */
  inline val mostLists = 32
  /** room for so many from the start: the kinds of materials come one by one */
  private inline val leastRows = 32
  /** of [[SceneDraws.drawn]] */
  private[scene] inline val mostPlaces = 1 << DrawnObject.placeBits
  /** at most, in both rows of its bucket */
  private val commandsOfObject = GroupOrder.commandsOf(isSwitching = false) + GroupOrder.commandsOf(isSwitching = true)
}
