package me.kright.prostor.inspector

import me.kright.prostor.vulkan.*

import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer

/** Which pass of a frame has written what and who has read it: what happened, out of the records of frames the GPU is done with, not what
 * somebody has configured. They are recorded with their uses while the queue has an observer; [[FrameGraph.recorder]] is one that does no more.
 *
 * It is gathered over frames: a pass, an image and a buffer keep their objects, and a pass that is not in every frame stays for
 * [[FrameGraph.keptNs]]. Rows of the inspector itself are left out. The owner of the queue. */
final class FrameGraph {
  private val inOrder = ArrayBuffer[FrameGraphPass]()
  private val byPath = mutable.HashMap[String, FrameGraphPass]()
  private val byLabel = mutable.LinkedHashMap[String, FrameGraphResource]()
  private val paths = new FrameRowPaths

  private var frames = 0
  private var gpuSum, cpuSum = 0L
  private var meanGpuNs, meanCpuNs = 0L
  private var lastNumber, lastNs = 0L
  private var usesSeen = false
  private var passOfRow = new Array[FrameGraphPass | Null](16)

  /** in the order of the frame */
  def passes: collection.IndexedSeq[FrameGraphPass] = inOrder

  /** all that the passes use, in the order they were met */
  def resources: Iterable[FrameGraphResource] = byLabel.values

  /** of a mean frame, without the inspector's own; [[VulkanRecord.unknown]] if nobody knows */
  def gpuNs: Long = meanGpuNs

  /** in `VulkanFrames.frame` */
  def cpuNs: Long = meanCpuNs

  /** the number of the last frame added */
  def number: Long = lastNumber

  /** some frame has told what its rows use */
  def hasUses: Boolean = usesSeen

  def passAt(path: String): FrameGraphPass | Null = byPath.getOrElse(path, null)

  /** @param frame later than those before */
  def add(frame: VulkanFrame): Unit = {
    val record = frame.record
    frames += 1
    lastNumber = frame.number
    lastNs = frame.cpuBeginNs
    paths.begin()
    val ownNs = addPasses(record)
    gpuSum = VulkanRecord.sum(gpuSum, if (frame.gpuNs < 0) VulkanRecord.unknown else frame.gpuNs - ownNs)
    cpuSum += frame.cpuNs

    val uses = record.uses
    if (uses.length > 0) usesSeen = true
    var i = 0
    while (i < uses.length) {
      val pass = passOfRow(uses.rowOf(i))
      val resource = uses.resourceOf(i)
      if (pass != null && !FrameGraph.isOwn(resource.label)) link(pass, uses.useOf(i), resource, uses.viewOf(i))
      i += 1
    }
  }

  /** The times are now the means of the frames added since the last call, one at least; what was not met for long is forgotten. */
  def refresh(): Unit = {
    meanGpuNs = if (gpuSum < 0) VulkanRecord.unknown else gpuSum / frames
    meanCpuNs = cpuSum / frames
    val since = lastNs - FrameGraph.keptNs
    var i = 0
    while (i < inOrder.length) {
      val pass = inOrder(i)
      pass.refresh(frames, gpuSum)
      if (pass.seenNs < since) {
        inOrder.remove(i)
        byPath.remove(pass.path)
        byLabel.values.foreach(_.forget(pass))
      } else {
        pass.index = i
        i += 1
      }
    }
    byLabel.filterInPlace((_, resource) => resource.seenNs >= since)
    frames = 0
    gpuSum = 0
    cpuSum = 0
  }

  /** The same for one that reads: a line a pass, with its times, what it reads and what it leaves, and the largest of what they use. */
  def text: String = FrameGraphText.of(this)

  def clear(): Unit = {
    inOrder.clear()
    byPath.clear()
    byLabel.clear()
    paths.clear()
    frames = 0
    gpuSum = 0
    cpuSum = 0
    usesSeen = false
  }

  /** @return the time of the inspector's own */
  private def addPasses(record: VulkanRecord): Long = {
    if (passOfRow.length < record.rowCount) passOfRow = new Array[FrameGraphPass | Null](record.rowCount * 2)
    var ownNs = 0L
    var last = -1
    var row = 0
    while (row < record.rowCount) {
      val main = FrameRowPaths.passOf(record, row)
      passOfRow(row) = null
      if (main >= 0 && main != row) passOfRow(row) = passOfRow(main)
      else if (main == row && FrameGraph.isOwn(record.labelOf(row))) ownNs += Math.max(record.gpuNsOf(row), 0L)
      else if (main == row || FrameGraph.isOfCommands(record, row)) {
        val pass = passFor(record, row, after = last)
        pass.beginFrame(lastNs)
        pass.timed(record.cpuNsOf(row), FrameGraph.ownNsOf(record, row))
        passOfRow(row) = pass
        last = pass.index
      }
      val pass = passOfRow(row)
      if (pass != null) FrameGraph.count(record, row, pass)
      row += 1
    }
    ownNs
  }

  private def passFor(record: VulkanRecord, row: Int, after: Int): FrameGraphPass = {
    val path = paths.pathOf(record, row)
    val known = byPath.getOrElse(path, null)
    if (known != null && known.index > after) return known
    if (known != null) inOrder.remove(known.index)
    val pass = if (known != null) known else new FrameGraphPass(paths.scopeOf(record, row), record.labelOf(row), path, record.kindOf(row))
    byPath(path) = pass
    inOrder.insert(if (known != null) after else after + 1, pass)
    var i = 0
    while (i < inOrder.length) {
      inOrder(i).index = i
      i += 1
    }
    pass
  }

  private def link(pass: FrameGraphPass, use: VulkanRowUse, used: VulkanResource, view: VulkanImageView | Null): Unit = {
    val resource = resourceFor(used)
    if (view == null) linkPart(pass, use, resource, view, part = 0)
    else {
      var mip = view.firstMip
      while (mip < view.firstMip + view.mipCount) {
        var layer = view.firstLayer
        while (layer < view.firstLayer + view.layerCount) {
          linkPart(pass, use, resource, view, mip * view.image.arrayLayers + layer)
          layer += 1
        }
        mip += 1
      }
    }
  }

  private def linkPart(pass: FrameGraphPass, use: VulkanRowUse, resource: FrameGraphResource, view: VulkanImageView | Null, part: Int): Unit = {
    val last = resource.lastWriter(part)
    val isOwnState = last != null && (last.writer eq pass)
    if (use.reads || (use == VulkanRowUse.Writes && last != null)) {
      val found = if (last == null) resource.before else last
      if (last == null) found.seen = view
      if (!isOwnState) pass.add(pass.finds, found, use)
    }
    if (use.writes) {
      val state = resource.stateOf(pass)
      state.seen = view
      resource.written(part, state)
      pass.add(pass.leaves, state, use)
    }
  }

  private def resourceFor(used: VulkanResource): FrameGraphResource = {
    var label = used.label
    var count = 1
    var found = byLabel.getOrElse(label, null)
    while (found != null && found.frameNumber == lastNumber && (found.resource ne used)) {
      count += 1
      label = s"${used.label} #$count"
      found = byLabel.getOrElse(label, null)
    }
    if (found == null) {
      found = new FrameGraphResource(label, used)
      byLabel(label) = found
    }
    if (found.frameNumber != lastNumber) found.beginFrame(lastNumber, lastNs, used)
    found
  }
}


object FrameGraph {
  /** of frames, not of a clock: a program that stands still forgets nothing */
  inline val keptNs = 3_000_000_000L

  /** of one frame alone */
  def of(frame: VulkanFrame): FrameGraph = {
    val graph = new FrameGraph
    graph.add(frame)
    graph.refresh()
    graph
  }

  /** makes the queue record what rows use, and does nothing */
  val recorder: VulkanListObserver = (_, _) => ()

  /** shorter than this is a scope with nothing in it */
  private inline val shortestNs = 2000L

  private[inspector] def isOwn(label: String): Boolean = label.startsWith("inspector/")

  /** A scope with commands of one's own: it has named what they use, or it takes time and has no rows inside. */
  private[inspector] def isOfCommands(record: VulkanRecord, row: Int): Boolean = {
    val isLeaf = row + 1 == record.rowCount || record.parentOf(row + 1) != row
    hasUses(record, row) || (isLeaf && (record.gpuNsOf(row) < 0 || record.gpuNsOf(row) >= shortestNs))
  }

  private def hasUses(record: VulkanRecord, row: Int): Boolean = {
    val uses = record.uses
    var i = 0
    while (i < uses.length && uses.rowOf(i) != row) i += 1
    i < uses.length
  }

  /** a scope around commands and passes too has the time of the commands alone */
  private def ownNsOf(record: VulkanRecord, row: Int): Long = {
    var ns = record.gpuNsOf(row)
    if (record.kindOf(row) == VulkanRowKind.Scope && ns >= 0) {
      var inside = row + 1
      while (inside < record.rowCount && record.parentOf(inside) >= row) {
        if (record.parentOf(inside) == row) ns -= Math.max(record.gpuNsOf(inside), 0L)
        inside += 1
      }
    }
    if (ns == VulkanRecord.unknown) ns else Math.max(ns, 0L)
  }

  private def count(record: VulkanRecord, row: Int, pass: FrameGraphPass): Unit = {
    pass.drawCount += record.drawsOf(row)
    pass.triangleCount = VulkanRecord.sum(pass.triangleCount, record.trianglesOf(row))
    pass.dispatchCount += record.dispatchesOf(row)
    pass.byteCount += record.bytesOf(row)
  }
}
