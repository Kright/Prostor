package me.kright.prostor.scene

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.matrix.Matrix4d
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.GpuPlaces.wholeMetres
import me.kright.prostor.view.{ClipMatrix, GpuView}
import me.kright.prostor.scene.caster.ShadowView
import me.kright.prostor.scene.cull.DrawnObject
import me.kright.prostor.scene.gpu.{ListOwned, ObjectBounds, ScratchBuffer}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.*

import java.lang.foreign.{MemorySegment, ValueLayout}
import scala.collection.mutable.ArrayBuffer

/** Maps of shadows that one list draws, of any owners, and what is seen in each. [[ShadowCuller.begin]] makes it, [[add]] fills it,
 * [[ShadowCuller.cull]] finds what to draw and [[draw]] draws it; good in its list alone. */
final class ShadowDraws private[scene](using VulkanDevice) extends ListOwned {
  private var ofSelection: SceneSelection | Null = null
  private var views = 0
  private val clips = new Array[ArrayView2dFlat[Double]](ShadowDraws.mostViews)
  private val kinds = new Array[ViewKind](ShadowDraws.mostViews)
  private val excepted = new Array[Int](ShadowDraws.mostViews)
  private val lensesCast = new Array[Boolean](ShadowDraws.mostViews)
  private val owners = new Array[ShadowMapOwner | Null](ShadowDraws.mostViews)
  private val tags = new Array[Int](ShadowDraws.mostViews)
  private val expected = new Array[Int](ShadowDraws.mostViews)

  private var rows = 0
  /** by bucket, -1 for those that cast nothing */
  private[scene] val rowOfBucket = new Array[Int](ObjectBounds.bucket.largest + 1)
  /** of each row, view after view, and the end of the last */
  private[scene] var firstCommands = new Array[Int](1)

  /** The commands each row has needed, view after view; then those of each view whose objects had no room; then all objects seen. */
  private[scene] val counts: ScratchBuffer[Int] = new ScratchBuffer("shadows/counts")
  private[scene] val commands: ScratchBuffer[DrawIndexed] = new ScratchBuffer("shadows/commands")
  private[scene] val drawn: ScratchBuffer[DrawnObject] = new ScratchBuffer("shadows/drawn")
  private var countsRead: VulkanReadback | Null = null
  /** null when nobody counts */
  private var commandsRead: VulkanReadback | Null = null
  /** of the list it is in, among those that have begun any */
  private[scene] var listNumber = 0

  private var maps = GpuAddress[GpuView](0)
  /** one of [[clips]] after another, for places from the origin of the frame */
  private val fromOrigin = Matrix4d(new Array[Double](16))
  private val fromOriginMat4 = Mat4(fromOrigin)

  private var isCulled = false
  /** its list was */
  private[scene] var isGivenUp = false
  /** the owners wait to be told */
  private[scene] var isUntold = false

  def selection: SceneSelection = ofSelection.nn

  /** of maps */
  def size: Int = views

  /** the next map goes into another `ShadowDraws` */
  def isFull: Boolean = views == ShadowDraws.mostViews

  /** @param clip     takes places of the world to the clip space of the map, what is before its near side casts too; it is read by
   *                 [[ShadowCuller.cull]] and not kept after that
   * @param tag      for `owner`
   * @param expected commands, as `owner` was told of this map or of one like it
   * @param except   the group left out, `scene.groupOf`; -1 for none
   * @param lensesCast false where the lenses of lamps are left out
   * @return the number of the map here */
  def add(clip: ArrayView2dFlat[Double], kind: ViewKind, owner: ShadowMapOwner, tag: Int, expected: Int = ShadowDraws.unknownCommands, except: Int = -1,
          lensesCast: Boolean = true): Int = {
    if (isCulled) throw new IllegalStateException("a map is added to draws that are culled already")
    if (isFull) throw new IllegalStateException(s"one `ShadowDraws` takes ${ShadowDraws.mostViews} maps: begin another")

    val number = views
    clips(number) = clip
    kinds(number) = kind
    excepted(number) = except
    this.lensesCast(number) = lensesCast
    owners(number) = owner
    tags(number) = tag
    this.expected(number) = expected
    views += 1
    number
  }

  /** the next bracket of `list` draws these */
  def declareReads(list: VulkanCommandList, scene: Scene): Unit = {
    scene.declareCasters(list, selection)
    if (rowCount > 0) list.reads(drawn.buffer).reads(commands.buffer).reads(counts.buffer)
  }

  /** what is solid first, for it hides what costs more
   *
   * @param formats the scene is prepared for */
  def draw(render: VulkanRenderCommands, scene: Scene, map: Int, formats: VulkanTargetFormats = ShadowImage.formats): Unit = {
    if (!isCulled) throw new IllegalStateException("maps are drawn before they are culled")
    drawAll(render, scene, map, formats, MaterialCoverage.Opaque)
    drawAll(render, scene, map, formats, MaterialCoverage.CutOut)
  }

  /** of a view, one for each bucket that casts */
  private[scene] def rowCount: Int = rows

  private[scene] def countsUsed: Int = views * rows + views + 1

  private[scene] def begin(seen: SceneSelection, listNumber: Int): Unit = {
    ofSelection = seen
    this.listNumber = listNumber
    closeCommandsRead()
    views = 0
    rows = 0
    isCulled = false
    isGivenUp = false
    isUntold = true
  }

  /** @param mostCommands maps have room for all things while it comes to no more than this, those after them for what is expected
   * @return whether there is anything to cull */
  private[scene] def layOut(objectRoom: Int, mostCommands: Int): Boolean = {
    isCulled = true
    val seen = selection
    rows = 0
    if (seen.objectCount == 0 || views == 0) return false

    rowOfBucket(0) = -1
    var casters = 0
    FastRange.cfor(1, _ < seen.bucketCount + 1, _ + 1) { bucket =>
      val casts = seen.bucket(bucket).coverage.isSolid && seen.objectCountOf(bucket) > 0
      rowOfBucket(bucket) = if (casts) rows else -1
      if (casts) {
        rows += 1
        casters += seen.objectCountOf(bucket)
      }
    }
    if (rows == 0) return false

    if (firstCommands.length < views * rows + 1) firstCommands = new Array[Int](2 * views * rows + 1)
    var next = 0
    for (view <- FastRange(views)) {
      // the maps of the sun come first
      val isForAll = next.toLong + casters <= mostCommands
      FastRange.cfor(1, _ < seen.bucketCount + 1, _ + 1) { bucket =>
        val row = rowOfBucket(bucket)
        if (row >= 0) {
          firstCommands(view * rows + row) = next
          val objects = seen.objectCountOf(bucket)
          next += (if (isForAll) objects else Math.min(objects, expected(view) + expected(view) / 4 + 16))
        }
      }
    }
    firstCommands(views * rows) = next
    commands.reserve(next)
    drawn.reserve(objectRoom)
    counts.reserve(countsUsed)
    true
  }

  /** @return for the culling; what the vertices go through is written too */
  private[scene] def writeViews(list: VulkanCommandList): GpuAddress[ShadowView] = {
    val origin = selection.viewpoint.origin
    maps = list.write(views) { map =>
      countFrom(origin, clips(map))
      GpuView(fromOriginMat4, origin.wholeMetres, scale = 1, eye = Pga3dVector.zero, near = 0,
        ray = Pga3dVector.zero, begins = 0, rayX = Pga3dVector.zero, far = 0, rayY = Pga3dVector.zero, shift = 1)
    }
    list.write(views) { map =>
      countFrom(origin, clips(map))
      ShadowView(
        left = ClipMatrix.side(fromOrigin, row = 0, sign = 1),
        right = ClipMatrix.side(fromOrigin, row = 0, sign = -1),
        bottom = ClipMatrix.side(fromOrigin, row = 1, sign = 1),
        top = ClipMatrix.side(fromOrigin, row = 1, sign = -1),
        far = ClipMatrix.side(fromOrigin, row = 2, sign = 1, shift = 0),
        kinds(map).bit, excepted(map), if (lensesCast(map)) 1 else 0)
    }
  }

  private def countFrom(origin: Pga3dPoint, clip: ArrayView2dFlat[Double]): Unit = {
    for (row <- FastRange(4)) {
      for (column <- FastRange(3)) fromOrigin(row, column) = clip(row, column)
      fromOrigin(row, 3) = clip(row, 0) * origin.x + clip(row, 1) * origin.y + clip(row, 2) * origin.z + clip(row, 3)
    }
  }

  /** what of the buffers these maps take: lists before have made them longer */
  private[scene] def clear(list: VulkanCommandList): Unit = {
    list.clearDraws(commands.buffer, firstDraw = 0, drawCount = firstCommands(views * rows), counts.buffer, firstCount = 0, countCount = countsUsed)
  }

  /** what [[tell]] will need
   *
   * @param isCounting and [[addCounts]] */
  private[scene] def readCounts(list: VulkanCommandList, isCounting: Boolean): Unit = {
    val bytes = counts.buffer.all.bytes
    val before = countsRead
    val into =
      if (before != null && before.bytes == bytes) before
      else {
        val made = new VulkanReadback("shadows/counts", bytes)
        if (before != null) before.close()
        made
      }
    countsRead = into
    list.readFirst(counts.buffer, countsUsed, into)
    if (isCounting) {
      val written = commands.buffer.slice(0, firstCommands(views * rows))
      val ofCommands = new VulkanReadback("shadows/commands", written.bytes)
      commandsRead = ofCommands
      list.read(written, ofCommands)
    }
  }

  private[scene] def isCounted: Boolean = commandsRead != null && !isGivenUp

  /** Before [[tell]]. */
  private[scene] def addCounts(to: ArrayBuffer[ShadowMapCounts]): Unit = {
    val found = countsRead.nn.await()
    val drawn = GpuArray[DrawIndexed](commandsRead.nn.await())
    for (view <- 0 until views) {
      var (needed, objects, triangles) = (0, 0, 0L)
      for (row <- view * rows until (view + 1) * rows) {
        val first = firstCommands(row)
        needed += countIn(found, row)
        for (i <- first until Math.min(first + countIn(found, row), firstCommands(row + 1))) {
          objects += drawn(i).instanceCount
          triangles += drawn(i).indexCount.toLong / 3 * drawn(i).instanceCount
        }
      }
      val isWhole = isWholeIn(view, found)
      to += ShadowMapCounts(owners(view).nn.nameOf(tags(view)), kinds(view), objects, needed, triangles, isWhole)
    }
    closeCommandsRead()
  }

  private def closeCommandsRead(): Unit = {
    val read = commandsRead
    commandsRead = null
    if (read != null) read.close()
  }

  /** it is known what has become of the list, and [[tell]] may be called */
  private[scene] def isDecided(using VulkanDevice): Boolean = super.isFree

  /** To the owners. Once.
   *
   * @return how many objects all maps have needed */
  private[scene] def tell(): Int = {
    isUntold = false
    val found = if (rows > 0 && !isGivenUp) countsRead.nn.await() else null
    for (view <- FastRange(views)) {
      val owner = owners(view).nn
      owners(view) = null
      if (!isGivenUp && isCulled) {
        if (found == null) owner.drawn(tags(view), commands = 0, isWhole = true) else tellOf(owner, view, found)
      }
    }
    if (found == null) 0 else countIn(found, countsUsed - 1)
  }

  private def tellOf(owner: ShadowMapOwner, view: Int, found: MemorySegment): Unit = {
    var needed = 0
    FastRange.cfor(view * rows, _ < (view + 1) * rows, _ + 1)(row => needed += countIn(found, row))
    owner.drawn(tags(view), needed, isWholeIn(view, found))
  }

  /** all of it had room */
  private def isWholeIn(view: Int, found: MemorySegment): Boolean = {
    var isWhole = countIn(found, views * rows + view) == 0
    FastRange.cfor(view * rows, _ < (view + 1) * rows, _ + 1) { row =>
      if (countIn(found, row) > firstCommands(row + 1) - firstCommands(row)) isWhole = false
    }
    isWhole
  }

  private def countIn(found: MemorySegment, i: Int): Int = found.getAtIndex(ValueLayout.JAVA_INT, i)

  private def drawAll(render: VulkanRenderCommands, scene: Scene, map: Int, formats: VulkanTargetFormats, coverage: MaterialCoverage): Unit = {
    if (rows == 0) return

    FastRange.cfor(1, _ < selection.bucketCount + 1, _ + 1) { bucket =>
      if (rowOfBucket(bucket) >= 0 && selection.bucket(bucket).coverage == coverage) {
        val row = map * rows + rowOfBucket(bucket)
        val first = firstCommands(row)
        scene.bindCasters(render, selection, bucket, formats, GpuAddress(maps.bits + map * GpuStruct.sizeOf[GpuView]), drawn.buffer.address)
        render.drawIndirect(commands.buffer, first, most = firstCommands(row + 1) - first, counts.buffer, countAt = row)
      }
    }
  }

  override def isFree(using VulkanDevice): Boolean = !isUntold && super.isFree

  override def givenUp(list: VulkanCommandList): Unit = {
    isGivenUp = true
    super.givenUp(list)
  }

  override def close(): Unit = {
    counts.close()
    commands.close()
    drawn.close()
    val readback = countsRead
    if (readback != null) readback.close()
    closeCommandsRead()
  }
}


object ShadowDraws {
  /** two words each in the memory of a group of a shader */
  inline val mostViews = 256
  /** for a map nobody has drawn yet, where there is no room for all */
  inline val unknownCommands = 1000
}
