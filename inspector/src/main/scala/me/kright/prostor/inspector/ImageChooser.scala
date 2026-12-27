package me.kright.prostor.inspector

import imgui.ImGui
import imgui.ImGuiListClipper
import imgui.`type`.ImString
import imgui.callback.ImListClipperCallback
import imgui.flag.ImGuiComboFlags
import me.kright.prostor.vulkan.{VulkanDevice, VulkanImage}

import scala.collection.immutable.ArraySeq

/** An image by its label: when it is closed the last made of the same label takes its place, as after a resize. */
private[inspector] final class ImageChooser(device: VulkanDevice) {
  private var chosenLabel = ""
  private var found: VulkanImage | Null = null
  private var foundShape = ""
  private var soughtChanges = -1L

  private val resources = new LiveResources(device.lifetimes)
  private var all, listed = ArraySeq.empty[VulkanImage]
  private val labelPart = new ImString(64)
  private var isOpen = false

  private val drawRow = new ImListClipperCallback {
    override def accept(index: Int): Unit = {
      val image = listed(index)
      ImGui.pushID(index)
      if (ImGui.selectable(image.label, image eq found)) choose(image)
      ImGui.popID()
    }
  }

  def choose(label: String): Unit = {
    chosenLabel = label
    forget()
  }

  /** null when there is none of the label */
  def image: VulkanImage | Null = {
    val last = found
    if (last != null && last.isClosed) forget()
    if (found == null && chosenLabel.nonEmpty) seek()
    found
  }

  /** of the last [[image]] */
  def shape: String = foundShape

  def draw(): Unit = {
    ImGui.setNextItemWidth(-1f)
    if (ImGui.beginCombo("##image", if (chosenLabel.isEmpty) "choose an image" else chosenLabel, ImGuiComboFlags.HeightLarge)) {
      if (!isOpen) ImGui.setKeyboardFocusHere()
      ImGui.setNextItemWidth(-1f)
      val isTyped = ImGui.inputTextWithHint("##part", "a part of a label", labelPart)
      val live = resources.poll()
      if (live != null) all = live.collect { case image: VulkanImage => image }.sortBy(_.label)
      if (isTyped || live != null) {
        val part = labelPart.get
        listed = all.filter(_.label.contains(part))
      }
      ImGuiListClipper.forEach(listed.length, drawRow)
      ImGui.endCombo()
      isOpen = true
    } else if (isOpen) {
      isOpen = false
      all = ArraySeq.empty
      listed = ArraySeq.empty
      resources.forget()
    }
  }

  def choose(image: VulkanImage): Unit = {
    chosenLabel = image.label
    found = image
    foundShape = image.shape
  }

  private def forget(): Unit = {
    found = null
    foundShape = ""
    soughtChanges = -1L
  }

  private def seek(): Unit = {
    val changes = device.lifetimes.changes
    if (changes != soughtChanges) {
      soughtChanges = changes
      device.lifetimes.live.reverseIterator.collectFirst { case image: VulkanImage if image.label == chosenLabel => image }.foreach(choose)
    }
  }
}
