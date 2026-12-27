package me.kright.prostor.vulkan

/** What a list did, a row a scope or a copy, in the order of their beginning. A list fills its record again without allocation; the
 * arrays grow to the longest list.
 *
 * @param stamps null on a device without [[VulkanFeature.Timestamps]] */
final class VulkanRecord private[vulkan](stamps: VulkanStamps | Null) {
  import VulkanRecord.{Column, unknown}

  private var kinds = new Array[VulkanRowKind](16)
  private var labels = new Array[String](16)
  private var cells = new Array[Long](16 * Column.count)
  private var open = new Array[Int](16)
  private var rows = 0
  private var depth = 0

  /** empty while nobody observes the queue */
  val uses: VulkanRowUses = new VulkanRowUses

  def rowCount: Int = rows

  def kindOf(row: Int): VulkanRowKind = kinds(row)

  def labelOf(row: Int): String = labels(row)

  /** the row it is inside of, -1 for none */
  def parentOf(row: Int): Int = cell(row, Column.parent).toInt

  /** by `System.nanoTime` */
  def cpuBeginNsOf(row: Int): Long = cell(row, Column.cpuBeginNs)

  /** [[VulkanRecord.unknown]] for uploads, which many threads write, and for a row that has not ended */
  def cpuNsOf(row: Int): Long = cell(row, Column.cpuNs)

  /** There once the list is done and the owner of the queue has called `submit`, `flush` or `await` after it. [[VulkanRecord.unknown]]
   * before that, for a row that has not ended, and always on a device without [[VulkanFeature.Timestamps]]. */
  def gpuNsOf(row: Int): Long = cell(row, Column.gpuNs)

  /** copied by the row itself, without the rows inside */
  def bytesOf(row: Int): Long = cell(row, Column.bytes)

  def copiesOf(row: Int): Long = cell(row, Column.copies)

  /** calls inside the row, without the rows inside; an indirect one is one call, for the CPU does not know how many draws come of it */
  def drawsOf(row: Int): Long = cell(row, Column.draws)

  /** of direct draws, all instances; [[VulkanRecord.unknown]] once a draw is indirect */
  def trianglesOf(row: Int): Long = cell(row, Column.triangles)

  /** the same of dispatches */
  def dispatchesOf(row: Int): Long = cell(row, Column.dispatches)

  /** Right before the commands of the row, for what they use: one for each part of an image that changes its layout, one for all buffers.
   * Those that end a list are in no row. */
  def barriersOf(row: Int): Long = cell(row, Column.barriers)

  private[vulkan] def clear(): Unit = {
    if (stamps != null) stamps.reset(rows)
    uses.clear()
    rows = 0
    depth = 0
  }

  private[vulkan] def enter(kind: VulkanRowKind, label: String): Unit = {
    if (rows == kinds.length) growRows(atLeast = rows + 1)
    if (depth == open.length) open = java.util.Arrays.copyOf(open, depth * 2)

    kinds(rows) = kind
    labels(rows) = label
    set(rows, Column.parent, if (depth == 0) -1 else open(depth - 1))
    set(rows, Column.cpuBeginNs, System.nanoTime())
    set(rows, Column.cpuNs, unknown)
    set(rows, Column.gpuNs, unknown)
    set(rows, Column.bytes, 0)
    set(rows, Column.copies, 0)
    set(rows, Column.draws, 0)
    set(rows, Column.dispatches, 0)
    set(rows, Column.barriers, 0)
    set(rows, Column.triangles, 0)
    if (stamps != null) stamps.begin(rows)
    open(depth) = rows
    depth += 1
    rows += 1
  }

  private[vulkan] def leave(): Unit = {
    depth -= 1
    val row = open(depth)
    if (stamps != null) stamps.end(row)
    if (kindOf(row) != VulkanRowKind.Uploads) set(row, Column.cpuNs, System.nanoTime() - cpuBeginNsOf(row))
  }

  /** scopes left open inside of it stay without their times */
  private[vulkan] def leaveBracket(): Unit = {
    while (isInScope) depth -= 1
    leave()
  }

  /** the innermost row that is open is a scope */
  private[vulkan] def isInScope: Boolean = depth > 0 && kindOf(open(depth - 1)) == VulkanRowKind.Scope

  /** the row that was entered last and is not left */
  private[vulkan] def openRow: Int = open(depth - 1)

  /** the innermost open row that is no scope */
  private[vulkan] def bracketRow: Int = {
    var i = depth - 1
    while (kindOf(open(i)) == VulkanRowKind.Scope) i -= 1
    open(i)
  }

  /** the GPU is done with the list */
  private[vulkan] def readStamps(): Unit = if (stamps != null) stamps.readInto(this)

  private[vulkan] def measured(row: Int, gpuNs: Long): Unit = set(row, Column.gpuNs, gpuNs)

  private[vulkan] def copied(row: Int, bytes: Long): Unit = {
    set(row, Column.bytes, bytesOf(row) + bytes)
    set(row, Column.copies, copiesOf(row) + 1)
  }

  /** by a call in the row that was entered last
   *
   * @param triangles [[VulkanRecord.unknown]] when the GPU alone knows */
  private[vulkan] def drawn(triangles: Long): Unit = {
    add(Column.draws, 1)
    val row = openRow
    set(row, Column.triangles, VulkanRecord.sum(trianglesOf(row), triangles))
  }

  private[vulkan] def dispatched(): Unit = add(Column.dispatches, 1)

  /** by the row that was entered last */
  private[vulkan] def used(use: VulkanRowUse, target: VulkanImageView | VulkanResource): Unit = {
    if (depth > 0) uses.add(openRow, use, target)
  }

  /** the row that was entered last has uses, those of rows inside of it do not count */
  private[vulkan] def isUsing: Boolean = {
    var i = uses.length - 1
    while (i >= 0 && uses.rowOf(i) > openRow) i -= 1
    i >= 0 && uses.rowOf(i) == openRow
  }

  private[vulkan] def waited(barriers: Int): Unit = add(Column.barriers, barriers)

  /** the rows of another record after those that are here */
  private[vulkan] def append(other: VulkanRecord): Unit = {
    val first = rows
    uses.append(other.uses, firstRow = first)
    rows += other.rowCount
    if (rows > kinds.length) growRows(atLeast = rows)
    System.arraycopy(other.kinds, 0, kinds, first, other.rowCount)
    System.arraycopy(other.labels, 0, labels, first, other.rowCount)
    System.arraycopy(other.cells, 0, cells, first * Column.count, other.rowCount * Column.count)
    var row = first
    while (row < rows) {
      if (parentOf(row) >= 0) set(row, Column.parent, parentOf(row) + first)
      row += 1
    }
  }

  private def cell(row: Int, column: Int): Long = cells(row * Column.count + column)

  private def set(row: Int, column: Int, value: Long): Unit = {
    cells(row * Column.count + column) = value
  }

  private def add(column: Int, value: Long): Unit = {
    cells(openRow * Column.count + column) += value
  }

  private def growRows(atLeast: Int): Unit = {
    val room = Math.max(atLeast, kinds.length * 2)
    kinds = java.util.Arrays.copyOf(kinds, room)
    labels = java.util.Arrays.copyOf(labels, room)
    cells = java.util.Arrays.copyOf(cells, room * Column.count)
  }
}


object VulkanRecord {
  /** in place of a time */
  inline val unknown = -1L

  /** of two times, [[unknown]] if one of them is */
  def sum(a: Long, b: Long): Long = if (a < 0 || b < 0) unknown else a + b

  private object Column {
    inline val parent = 0
    inline val cpuBeginNs = 1
    inline val cpuNs = 2
    inline val gpuNs = 3
    inline val bytes = 4
    inline val copies = 5
    inline val draws = 6
    inline val dispatches = 7
    inline val barriers = 8
    inline val triangles = 9
    inline val count = 10
  }
}
