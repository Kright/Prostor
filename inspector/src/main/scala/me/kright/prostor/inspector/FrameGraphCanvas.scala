package me.kright.prostor.inspector

import imgui.flag.{ImGuiButtonFlags, ImGuiMouseButton}
import imgui.{ImDrawList, ImFont, ImGui, ImGuiIO}

/** Draws a layout by the lines and letters of ImGui, moved by dragging and scaled by the wheel under the mouse.
 *
 * Not by imnodes, which is in the binding: it has no scale, puts a wire where the pins are, over nodes, and wants every node moved by hand. */
private[inspector] final class FrameGraphCanvas(pictures: FrameGraphPictures) {
  /** pixels in the height of a letter */
  private var letter = 10f
  /** of the left top corner of the layout from that of the canvas, in pixels */
  private var left, top = 0f
  private var isFitted = true
  private var wasDragged = false
  private var last: FrameGraphLayout | Null = null
  /** the card under the mouse in the last [[draw]]; null for none */
  private var pointed: FrameGraphCard | Null = null
  /** the group that is folded or unfolded last, until it is seen so */
  private var turning: String | Null = null

  /** of the last [[draw]], in pixels */
  private var originX, originY, width, height = 0f
  private val draws = new ImDrawList(0L)
  private val font = new ImFont(0L)
  private var letterShare = 0.6f

  /** a name of a card; null for none */
  var chosen: String | Null = null

  /** the group whose name was clicked in this [[draw]], or whose card was clicked twice; null for none */
  var turned: String | Null = null

  /** all of it, small as it may get, until it is moved, and not while the mouse is over it */
  def fit(): Unit = isFitted = true

  /** a place of the layout on the screen, as it was drawn last */
  def toX(x: Float): Float = originX + left + x * letter

  def toY(y: Float): Float = originY + top + y * letter

  /** chooses the card and moves it into sight */
  def goTo(card: FrameGraphCard): Unit = {
    chosen = card.name
    val (x, y) = (left + card.x * letter, top + card.y * letter)
    if (x < 0 || x + FrameGraphCard.width * letter > width) left = width / 2 - card.x * letter
    if (y < 0 || y + 3 * letter > height) top = height / 4 - card.y * letter
    isFitted = false
  }

  def draw(layout: FrameGraphLayout, wide: Float, high: Float): Unit = {
    val io = ImGui.getIO
    width = Math.max(wide, 32f)
    height = Math.max(high, 32f)
    ImGui.invisibleButton("graph", width, height, ImGuiButtonFlags.MouseButtonLeft | ImGuiButtonFlags.MouseButtonMiddle)
    originX = ImGui.getItemRectMinX
    originY = ImGui.getItemRectMinY
    draws.ptr = ImGui.getWindowDrawList.ptr
    font.ptr = ImGui.getFont.ptr
    letterShare = ImGui.calcTextSizeX("0000000000") / 10f / ImGui.getFontSize
    turned = null
    val isHovered = ImGui.isItemHovered
    move(io, isHovered)
    if (last == null || (isFitted && !isHovered)) fitTo(layout) else holdStill(layout)
    last = layout

    draws.addRectFilled(originX, originY, originX + width, originY + height, FrameGraphColors.background)
    draws.pushClipRect(originX, originY, originX + width, originY + height, true)
    val (mouseX, mouseY) = ((ImGui.getMousePosX - originX - left) / letter, (ImGui.getMousePosY - originY - top) / letter)
    val hovered = if (isHovered) cardAt(layout, mouseX, mouseY) else null
    pointed = hovered
    layout.bands.foreach(drawBand)
    for (wire <- layout.wires) drawWire(wire, hovered, isBright = false)
    for (wire <- layout.wires) drawWire(wire, hovered, isBright = true)
    for (card <- layout.cards) drawCard(card, card eq hovered)
    draws.popClipRect()
    if (hovered != null && letter < FrameGraphCanvas.readable) ImGui.setTooltip((hovered.title +: hovered.lines).mkString("\n"))
    if (isHovered) click(layout, hovered, mouseX, mouseY)
  }

  private def move(io: ImGuiIO, isHovered: Boolean): Unit = {
    if (ImGui.isItemActivated) wasDragged = false
    if (ImGui.isItemActive && (ImGui.isMouseDragging(ImGuiMouseButton.Left, 4f) || ImGui.isMouseDragging(ImGuiMouseButton.Middle, 0f))) {
      left += io.getMouseDeltaX
      top += io.getMouseDeltaY
      wasDragged = true
      isFitted = false
    }
    val wheel = io.getMouseWheel
    if (isHovered && wheel != 0f) {
      val scaled = Math.clamp((letter * Math.pow(1.15, wheel)).toFloat, FrameGraphCanvas.leastLetter, 40f)
      val (x, y) = (ImGui.getMousePosX - originX, ImGui.getMousePosY - originY)
      left = x - (x - left) * scaled / letter
      top = y - (y - top) * scaled / letter
      letter = scaled
      isFitted = false
    }
  }

  private def fitTo(layout: FrameGraphLayout): Unit = {
    val font = ImGui.getFontSize.toFloat
    val whole = Math.min(width / layout.width, height / layout.height)
    letter = Math.clamp(whole, FrameGraphCanvas.leastLetter, font)
    left = Math.max((width - layout.width * letter) / 2, 0f)
    top = 0f
  }

  /** When passes come and go what is looked at stays where it is: the group that is turned, the card under the mouse, that which is chosen, or
   * the one in the middle. */
  private def holdStill(layout: FrameGraphLayout): Unit = {
    val before = last
    if (before != null && (before ne layout)) {
      val (group, middle) = (turning, (width / 2 - left) / letter)
      val (from, to) = if (group == null) (Float.NaN, Float.NaN) else (xOfGroup(before, group), xOfGroup(layout, group))
      if (!from.isNaN && !to.isNaN) left += (from - to) * letter
      else {
        def farness(card: FrameGraphCard): Float =
          if (card eq pointed) -2f else if (chosen == card.name) -1f else Math.abs(card.x + FrameGraphCard.width / 2 - middle)

        val held = before.cards.sortBy(farness).iterator
          .map(card => (card, layout.cardNamed(card.name))).find((_, now) => now != null).orNull
        if (held != null) left += (held._1.x - held._2.nn.x) * letter
      }
      turning = null
    }
  }

  /** NaN if it is not there */
  private def xOfGroup(layout: FrameGraphLayout, group: String): Float = {
    val band = layout.bands.find(_.scope.group == group).orNull
    val card = layout.cards.find(card => card.isGroup && card.group == group).orNull
    if (band != null) layout.cards.find(_.column == band.firstColumn).fold(Float.NaN)(_.x) else if (card != null) card.x else Float.NaN
  }

  private def click(layout: FrameGraphLayout, hovered: FrameGraphCard | Null, x: Float, y: Float): Unit = {
    val band = if (hovered == null) bandAt(layout, x, y) else null
    if (ImGui.isMouseReleased(ImGuiMouseButton.Left) && !wasDragged && ImGui.isItemDeactivated) {
      if (band != null) turned = band.scope.group
      else chosen = if (hovered == null) null else hovered.name
    }
    if (hovered != null && hovered.isGroup && ImGui.isMouseDoubleClicked(ImGuiMouseButton.Left)) turned = hovered.group
    if (turned != null || chosen != null) isFitted = false
    if (turned != null) turning = turned
  }

  private def cardAt(layout: FrameGraphLayout, x: Float, y: Float): FrameGraphCard | Null =
    layout.cards.find(card => x >= card.x && x <= card.x + FrameGraphCard.width && y >= card.y && y <= card.y + card.height).orNull

  private def bandAt(layout: FrameGraphLayout, x: Float, y: Float): FrameGraphBand | Null =
    layout.bands.find(band => x >= band.x && x <= band.x + band.width && y >= band.y && y <= band.y + FrameGraphLayout.bandHeight).orNull

  private def drawBand(band: FrameGraphBand): Unit = {
    val (x, y) = (toX(band.x), toY(band.y))
    val (right, bottom) = (toX(band.x + band.width), toY(band.y + FrameGraphLayout.bandHeight - 0.15f))
    draws.addRectFilled(x, y, right, bottom, FrameGraphColors.ofBand(band.scope.depth), 0.25f * letter)
    val start = drawMark(x, y, isOpen = true)
    // seen while any part of the group is
    write(Math.max(start, originX + 0.4f * letter), y + 0.15f * letter, right, band.scope.label, FrameGraphColors.text)
  }

  /** a triangle that tells whether a group is open; @return where its name begins */
  private def drawMark(x: Float, y: Float, isOpen: Boolean): Float = {
    val (a, b) = (0.4f * letter, 0.7f * letter)
    if (isOpen) draws.addTriangleFilled(x + a, y + a, x + a + b, y + a, x + a + b / 2, y + a + 0.8f * b, FrameGraphColors.text)
    else draws.addTriangleFilled(x + a, y + a, x + a + 0.8f * b, y + a + b / 2, x + a, y + a + b, FrameGraphColors.text)
    x + a + b + 0.35f * letter
  }

  private def drawCard(card: FrameGraphCard, isHovered: Boolean): Unit = {
    val (x, y) = (toX(card.x), toY(card.y))
    val (right, bottom) = (toX(card.x + FrameGraphCard.width), toY(card.y + card.height))
    if (right < originX || x > originX + width || bottom < originY || y > originY + height) return

    val isPass = card.passes.nonEmpty
    val titleBottom = y + FrameGraphCard.titleHeight * letter
    draws.addRectFilled(x, y, right, bottom, FrameGraphColors.card, 0.3f * letter)
    draws.addRectFilled(x, y, right, titleBottom, if (isPass) FrameGraphColors.ofShare(card.share) else FrameGraphColors.stateTitle, 0.3f * letter)
    if (chosen == card.name) draws.addRect(x - 1, y - 1, right + 1, bottom + 1, FrameGraphColors.chosen, 0.3f * letter, 0, 2.5f)
    else draws.addRect(x, y, right, bottom, if (isHovered) FrameGraphColors.hovered else FrameGraphColors.edge, 0.3f * letter)

    val start = if (card.isGroup) drawMark(x, y, isOpen = false) else x + FrameGraphCard.margin * letter
    write(start, y + 0.2f * letter, right, card.title, FrameGraphColors.text)
    var lineY = titleBottom + 0.1f * letter
    for (line <- card.lines) {
      write(x + FrameGraphCard.margin * letter, lineY, right, line, FrameGraphColors.dim)
      lineY += FrameGraphCard.lineHeight * letter
    }
    for (port <- card.ports) {
      val color = FrameGraphColors.ofWire(port.from, port.isContinued, isBright = true)
      draws.addCircleFilled(x, toY(port.y), 0.25f * letter, color)
      write(x + FrameGraphCard.margin * letter, toY(port.y - 0.5f), right, if (port.isMaybe) s"${port.from.title} ?" else port.from.title, color)
    }
    drawPicture(card, x + (FrameGraphCard.width - card.pictureWidth) / 2 * letter, lineY)
  }

  private def drawPicture(card: FrameGraphCard, x: Float, y: Float): Unit = {
    val state = card.picture
    if (state == null) return
    val (right, bottom) = (x + card.pictureWidth * letter, y + card.pictureHeight * letter)
    val place = pictures.of(state)
    if (place != null && place.isPainted && place.fault == null) {
      val (wide, high) = (pictures.pixels.toFloat, pictures.rows.toFloat)
      draws.addImage(pictures.texture, x, y, right, bottom,
        place.left / wide, place.top / high, (place.left + place.width) / wide, (place.top + place.height) / high)
    } else {
      draws.addRectFilled(x, y, right, bottom, FrameGraphColors.nothing)
      val why = if (place == null || !place.isPainted) "" else place.fault
      if (why != null) write(x + 0.2f * letter, y + 0.1f * letter, right, why, FrameGraphColors.dim, isStart = true)
    }
  }

  private def drawWire(wire: FrameGraphWire, hovered: FrameGraphCard | Null, isBright: Boolean): Unit = {
    val isAll = isLooked(wire.from, hovered)
    val thickness = if (isBright) Math.max(0.18f * letter, 2f) else Math.max(0.09f * letter, 1f)
    for ((card, port) <- wire.ends if (isAll || isLooked(card, hovered)) == isBright) {
      val color = FrameGraphColors.ofWire(wire.from, port.isContinued, isBright)
      wire.linesTo(card, port)((fromX, fromY, x, y) => draws.addLine(toX(fromX), toY(fromY), toX(x), toY(y), color, thickness))
    }
  }

  private def isLooked(card: FrameGraphCard, hovered: FrameGraphCard | Null): Boolean = (card eq hovered) || chosen == card.name

  /** What has no room loses its beginning, for the end of a label tells more.
   *
   * @param isStart it loses its end */
  private def write(x: Float, y: Float, right: Float, text: String, color: Int, isStart: Boolean = false): Unit = {
    val size = letter.toInt
    if (size < FrameGraphCanvas.drawn || y + letter < originY || y > originY + height || right < originX || x > originX + width) return
    val room = ((right - x - 0.2f * letter) / (letterShare * size)).toInt
    if (room > 2) {
      val seen = if (text.length <= room) text else if (isStart) s"${text.take(room - 1)}…" else s"…${text.takeRight(room - 1)}"
      draws.addText(font, size, x, y, color, seen)
    }
  }
}


private object FrameGraphCanvas {
  /** pixels: a card is some 30 wide then */
  private inline val leastLetter = 1.5f
  /** smaller ones are not drawn */
  private inline val drawn = 5
  /** smaller ones are told beside the mouse */
  private inline val readable = 8
}
