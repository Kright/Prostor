package me.kright.prostor.inspector

import imgui.ImGui
import imgui.ImGuiListClipper
import imgui.`type`.ImString
import imgui.callback.ImListClipperCallback
import imgui.flag.{ImGuiTableColumnFlags, ImGuiTableFlags, ImGuiTreeNodeFlags}
import me.kright.prostor.vulkan.{VulkanDevice, VulkanMemoryHeap, sizeText}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer

/** What takes the memory of a device, by the names of the owners, for a panel of the program. */
final class DeviceMemory(using device: VulkanDevice) {
  private val tree = new MemoryTree(device.lifetimes)
  /** the paths that are open */
  private val opened = mutable.HashSet[String]()
  /** the lines of the table, those that are scrolled away too */
  private val rows = ArrayBuffer[MemoryNode]()
  private val labelPart = new ImString(64)
  private var part = ""

  private var heaps = ArraySeq.empty[(text: String, share: Float)]
  private var sums = ""
  private var askedNs = 0L

  private val drawRow = new ImListClipperCallback {
    override def accept(index: Int): Unit = draw(rows(index), index)
  }
  private var toggled: MemoryNode | Null = null

  /** between `ImGui.begin` and `ImGui.end` */
  def draw(): Unit = {
    val isNew = tree.grow(part, DeviceMemory.budgetNs)
    if (isNew) {
      opened.foreach(setOpen(_, isOpen = true))
      list()
    }
    if (isNew || System.nanoTime() - askedNs > DeviceMemory.periodNs) ask()

    var i = 0
    while (i < heaps.length) {
      ImGui.progressBar(heaps(i).share, -1f, 0f, heaps(i).text)
      i += 1
    }
    ImGui.textUnformatted(sums)
    ImGui.setNextItemWidth(-1f)
    if (ImGui.inputTextWithHint("##part", "a part of a label", labelPart)) part = labelPart.get
    drawTable()
  }

  /** a path of the tree is open or not */
  def open(path: String, isOpen: Boolean = true): Unit = {
    if (isOpen) opened += path else opened -= path
    setOpen(path, isOpen)
    list()
  }

  private def setOpen(path: String, isOpen: Boolean): Unit = {
    val node = tree.root.find(path)
    if (node != null) node.isOpen = isOpen
  }

  private def ask(): Unit = {
    val now = device.allocator.heaps
    heaps = now.map(DeviceMemory.lineOf)
    val total = tree.total
    val others = now.map(_.ownBytes).sum - total.imageBytes - total.bufferBytes
    sums = if (total.images + total.buffers == 0) "counting" else s"images: ${total.images}, ${sizeText(total.imageBytes)}; buffers: ${total.buffers}, ${sizeText(total.bufferBytes)}; " +
      s"uploads, lists: ${sizeText(Math.max(others, 0L))}"
    askedNs = System.nanoTime()
  }

  private def drawTable(): Unit = if (ImGui.beginTable("rows", 4, DeviceMemory.tableFlags)) {
    ImGui.tableSetupScrollFreeze(0, 1)
    ImGui.tableSetupColumn("label", ImGuiTableColumnFlags.WidthStretch, 3f)
    ImGui.tableSetupColumn("room", ImGuiTableColumnFlags.WidthFixed, ImGui.calcTextSizeX("000.0 MB"))
    ImGui.tableSetupColumn("inside", ImGuiTableColumnFlags.WidthFixed, ImGui.calcTextSizeX("000000"))
    ImGui.tableSetupColumn("what", ImGuiTableColumnFlags.WidthStretch, 2f)
    ImGui.tableHeadersRow()
    ImGuiListClipper.forEach(rows.length, drawRow)
    ImGui.endTable()

    val node = toggled
    if (node != null) {
      toggled = null
      open(node.path, isOpen = !node.isOpen)
    }
  }

  private def draw(node: MemoryNode, index: Int): Unit = {
    ImGui.tableNextRow()
    ImGui.tableNextColumn()
    val shift = node.depth * ImGui.getTreeNodeToLabelSpacing
    ImGui.pushID(index)
    if (shift > 0f) ImGui.indent(shift)
    if (!node.hasInside) ImGui.treeNodeEx(node.name, DeviceMemory.leaf)
    else {
      ImGui.setNextItemOpen(index + 1 < rows.length && (rows(index + 1).parent eq node))
      ImGui.treeNodeEx(node.name, DeviceMemory.branch)
      if (ImGui.isItemToggledOpen) toggled = node
    }
    if (shift > 0f) ImGui.unindent(shift)
    ImGui.popID()
    NumberText.drawRight(node.texts.room)
    NumberText.drawRight(node.texts.count)
    ImGui.tableNextColumn()
    ImGui.textUnformatted(node.texts.shape)
  }

  /** all that lies under a name that is open; when a part of a label is looked for, all are */
  private def list(): Unit = {
    rows.clear()
    add(tree.root)
  }

  private def add(node: MemoryNode): Unit = node.children.foreach { child =>
    rows += child
    if (child.hasInside && (child.isOpen || part.nonEmpty)) add(child)
  }
}


object DeviceMemory {
  /** of a frame, for counting */
  private inline val budgetNs = 200_000L
  private inline val periodNs = 500_000_000L

  private inline val tableFlags = ImGuiTableFlags.RowBg | ImGuiTableFlags.BordersInnerV | ImGuiTableFlags.ScrollY | ImGuiTableFlags.Resizable
  private inline val branch = ImGuiTreeNodeFlags.SpanAllColumns | ImGuiTreeNodeFlags.NoTreePushOnOpen
  private inline val leaf = ImGuiTreeNodeFlags.Leaf | ImGuiTreeNodeFlags.SpanAllColumns | ImGuiTreeNodeFlags.NoTreePushOnOpen

  private def lineOf(heap: VulkanMemoryHeap): (text: String, share: Float) = {
    val where = if (heap.deviceLocal) "device" else "system"
    val text = s"$where: ${sizeText(heap.usedBytes)} of ${sizeText(heap.budgetBytes)}, ours ${sizeText(heap.ownBytes)}"
    (text, (heap.usedBytes.toDouble / Math.max(heap.budgetBytes, 1L)).toFloat)
  }
}
