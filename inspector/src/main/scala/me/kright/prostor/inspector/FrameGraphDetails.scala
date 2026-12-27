package me.kright.prostor.inspector

import imgui.ImGui
import me.kright.prostor.vulkan.{VulkanRecord, sizeText}

/** What is known of the card that is chosen, and a large picture of an image. A name in it is a way to another card. */
private[inspector] final class FrameGraphDetails(viewer: FrameImage, pictures: FrameGraphPictures) {
  /** the card that was clicked in the last [[draw]]; null for none */
  var clicked: FrameGraphCard | Null = null

  /** an image out of many in a card; null for the first */
  private var inside: FrameGraphState | Null = null

  /** what [[draw]] shows of the card in the viewer; null for a card without images */
  def imageOf(card: FrameGraphCard): FrameGraphState | Null = {
    val one = inside
    if (one != null && card.states.contains(one)) one
    else if (card.states.length == 1 && card.states(0).view != null) card.states(0)
    else null
  }

  def draw(card: FrameGraphCard, layout: FrameGraphLayout): Unit = {
    clicked = null
    ImGui.textWrapped(card.title)
    if (card.passes.nonEmpty) drawPasses(card, layout) else drawStates(card, layout)
  }

  private def drawPasses(card: FrameGraphCard, layout: FrameGraphLayout): Unit = {
    card.lines.foreach(ImGui.textUnformatted)
    drawPictures(card, layout)
    if (card.isGroup) {
      ImGui.separatorText("passes, ms of the GPU")
      for (pass <- card.passes) ImGui.textUnformatted(s"${NumberText.ms(pass.gpuNs)}  ${pass.path}")
    } else {
      val pass = card.passes(0)
      if (pass.name != pass.path) ImGui.textWrapped(pass.path)
      if (pass.triangles == VulkanRecord.unknown) ImGui.textUnformatted("the triangles of indirect draws are not known")
    }
    // what a group writes and reads itself is its own affair
    drawUses("reads", card.passes.iterator.flatMap(_.reads).filter(use => use.state.writer == null || !card.passes.contains(use.state.writer)))
    drawUses("leaves", card.passes.iterator.flatMap(_.writes))
  }

  /** what the passes have painted, side by side; a click on one goes to its card, where it is large */
  private def drawPictures(card: FrameGraphCard, layout: FrameGraphLayout): Unit = {
    val left = ImGui.getCursorPosX
    val room = ImGui.getContentRegionAvailX
    var x = 0f
    for (painted <- layout.cards; state <- Option(painted.picture) if card.passes.contains(state.writer)) {
      val place = pictures.of(state)
      if (place != null && place.isPainted && place.fault == null) {
        val (wide, high) = (pictures.pixels.toFloat, pictures.rows.toFloat)
        if (x > 0 && x + place.width <= room) ImGui.sameLine(left + x) else x = 0
        ImGui.image(pictures.texture, place.width.toFloat, place.height.toFloat,
          place.left / wide, place.top / high, (place.left + place.width) / wide, (place.top + place.height) / high)
        if (ImGui.isItemClicked) clicked = painted
        ImGui.setItemTooltip(s"${state.resource.label}: a click shows it large")
        x += place.width + ImGui.getStyle.getItemSpacingX
      }
    }
  }

  private def drawUses(title: String, uses: Iterator[FrameGraphUse]): Unit = {
    ImGui.separatorText(title)
    for (use <- uses.distinctBy(use => (use.use, use.state.resource))) {
      ImGui.textUnformatted(s"${FrameGraphText.wordOf(use.use)} ${use.state.resource.label}")
      if (ImGui.isItemHovered) ImGui.setTooltip(s"${use.state}\n${use.state.resource.resource.shape}")
    }
  }

  private def drawStates(card: FrameGraphCard, layout: FrameGraphLayout): Unit = {
    val one = card.states(0)
    if (card.states.length > 1) {
      card.lines.foreach(ImGui.textUnformatted)
      if (ImGui.beginChild("states", 0f, 12 * ImGui.getTextLineHeightWithSpacing, true)) {
        for (state <- card.states) {
          if (ImGui.selectable(s"${sizeText(state.resource.bytes)}  ${state.resource.label}", state eq inside)) inside = state
        }
      }
      ImGui.endChild()
    }
    val shown = imageOf(card)
    if (shown == null && card.states.length == 1) ImGui.textUnformatted(s"${one.resource.resource.shape}, ${sizeText(one.resource.bytes)}")
    if (one.resource.resource.isClosed) ImGui.textUnformatted("it is closed")
    val writer = one.writer
    if (writer == null) ImGui.textUnformatted("no pass of this frame has written it before it is read")
    else drawWay(s"written by ${writer.path}", layout, pass = writer)
    for (wire <- layout.wires if wire.from eq card; (reader, _) <- wire.ends) drawWay(s"read by ${reader.title}", layout, reader.passes(0))
    if (shown != null) {
      ImGui.separator()
      viewer.drawChosen()
    }
  }

  private def drawWay(text: String, layout: FrameGraphLayout, pass: FrameGraphPass): Unit = {
    ImGui.pushID(text)
    if (ImGui.selectable(text)) clicked = layout.cards.find(_.passes.contains(pass)).orNull
    ImGui.popID()
  }
}
