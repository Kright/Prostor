package me.kright.prostor.inspector

import imgui.ImGui
import imgui.flag.ImGuiWindowFlags
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** The passes of a frame with what they read and leave, for a panel of the program: times, pictures of images right after the pass that has written
 * them, memory. While it is drawn the queue of the device is observed; a second after the last [[draw]] nothing of it goes on. The owner of the queue.
 *
 * @param scaleOf what cd/m² are multiplied by in the texels of an image; 0 when it holds something else */
final class FrameGraphPanel(compiler: ShaderCompiler, history: VulkanFrameHistory, scaleOf: VulkanImage => Double = _ => 0.0)
                           (using device: VulkanDevice) extends AutoCloseable {
  val graph: FrameGraph = new FrameGraph
  /** the large picture; its ranges are those of the small ones too */
  val viewer: FrameImage = new FrameImage(compiler, image => scaleOf(pictures.originalOf(image)))

  private[inspector] val pictures: FrameGraphPictures = new FrameGraphPictures(graph, history, viewer)
  /** by the group, for what somebody has said */
  private val folded = mutable.HashMap[String, Boolean]()
  private val strip = new FrameGraphStrip(graph)
  private[inspector] val canvas = new FrameGraphCanvas(pictures)
  private val details = new FrameGraphDetails(viewer, pictures)

  private[inspector] var layout: FrameGraphLayout | Null = null
  private var isStale = false
  /** frames were added since the last refresh */
  private var isNew = false
  private var addedNumber = 0L
  private var refreshedNs = 0L
  private val resources = new LiveResources(device.lifetimes)
  private var live = ArraySeq.empty[VulkanResource]
  private var sums, largest, unseen = ""
  private var isLarge = false
  /** the last frame of which nothing or a part was observed */
  private var unseenNumber = 0L
  /** the number of the frame that is kept; 0 when frames go on */
  private var frozen = 0L
  private var isFreezeAsked = false

  /** one of whole frames: its times and its pictures are of the same */
  def isFrozen: Boolean = isFreezeAsked || frozen != 0

  /** One of the next frames stays until [[resume]] or until the panel is closed for a second; it is there once the GPU is done with it. */
  def freeze(): Unit = if (!isFrozen) isFreezeAsked = true

  private def keepNext(): Unit = {
    isFreezeAsked = false
    // a part of the frame that is recorded now may be behind already
    frozen = history.openNumber + 1
    pictures.onlyIn = frozen
    // what is folded may be opened later
    pictures.show(graph.passes.flatMap(_.writes).map(_.state).distinct.filter(state => state.resource.isDrawn && state.view != null))
  }

  def resume(): Unit = {
    isFreezeAsked = false
    frozen = 0
    pictures.onlyIn = 0
    pictures.view(null)
    addedNumber = history.openNumber
  }

  /** The passes of the scopes with this path, `scene/cull`, or in a row with labels that begin so, `sky/`, are one node. What nobody has folded or
   * unfolded is folded when it has many passes. */
  def fold(group: String): Unit = turn(group, isFolded = true)

  def unfold(group: String): Unit = turn(group, isFolded = false)

  /** every group that is there now, those inside others too */
  def foldAll(): Unit = turnAll(isFolded = true)

  def unfoldAll(): Unit = turnAll(isFolded = false)

  /** between `ImGui.begin` and `ImGui.end` */
  def draw(): Unit = {
    if (pictures.ask()) begin()
    addFrames()
    // which images are to be taken is known by a frame before
    if (isFreezeAsked && addedNumber > unseenNumber) keepNext()
    if (layout == null || isStale) arrange()
    drawBar()
    val shown = layout
    if (shown == null || shown.cards.isEmpty) ImGui.textUnformatted("the first frames are on their way")
    else drawParts(shown)
  }

  override def close(): Unit = {
    pictures.close()
    viewer.close()
  }

  /** nothing was observed till now, and the pictures of a frame that was kept are gone */
  private def begin(): Unit = {
    val isAwaited = isFreezeAsked || addedNumber < frozen
    if (isFrozen) resume()
    unseenNumber = history.openNumber
    addedNumber = unseenNumber
    isFreezeAsked = isAwaited
  }

  private def turn(group: String, isFolded: Boolean): Unit = {
    folded(group) = isFolded
    isStale = true
  }

  private def turnAll(isFolded: Boolean): Unit = {
    // each group is asked about when all is open
    new FrameGraphLayout(graph, (scope, _) => { turn(scope.group, isFolded); false })
  }

  private def isFolded(scope: FrameGraphScope, passes: Int): Boolean =
    folded.getOrElse(scope.group, passes > FrameGraphPanel.mostOpen && (scope.isAlike || scope.parent != null))

  private def addFrames(): Unit = {
    if (frozen != 0) addFrozen()
    else {
      var i = 0
      var added = 0
      while (i < history.length) {
        val frame = history(i)
        if (frame.number > addedNumber) {
          graph.add(frame)
          addedNumber = frame.number
          added += 1
        }
        i += 1
      }
      val now = System.nanoTime()
      isNew ||= added > 0
      if (isNew && (layout == null || now - refreshedNs > FrameGraphPanel.refreshNs)) refresh(now)
    }
  }

  private def addFrozen(): Unit = if (addedNumber < frozen) {
    var i = 0
    while (i < history.length) {
      val frame = history(i)
      if (frame.number == frozen) {
        graph.clear()
        graph.add(frame)
        addedNumber = frozen
        refresh(System.nanoTime())
      }
      i += 1
    }
  }

  private def refresh(now: Long): Unit = {
    graph.refresh()
    refreshedNs = now
    isNew = false
    isStale = true
    val (images, buffers) = graph.resources.partition(_.image != null)
    sums = s"GPU ${NumberText.ms(graph.gpuNs)} ms  CPU ${NumberText.ms(graph.cpuNs)} ms  ${graph.passes.length} passes  images ${FrameGraphText.sumOf(images)}  buffers ${FrameGraphText.sumOf(buffers)}"
    largest = graph.resources.toArray.sortBy(-_.bytes).take(3).map(resource => s"${resource.label} ${sizeText(resource.bytes)}").mkString("the largest: ", ", ", "")
    unseen = unseenImages()
  }

  /** textures of materials above all: shaders read their indices out of buffers */
  private def unseenImages(): String = {
    val now = resources.poll()
    if (now != null) live = now
    val seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap[VulkanResource, java.lang.Boolean]())
    for (resource <- graph.resources) seen.add(resource.resource)
    var (count, bytes) = (0, 0L)
    for (resource <- live) resource match {
      case image: VulkanImage if !seen.contains(image) && !image.isClosed && !FrameGraph.isOwn(image.label) =>
        count += 1
        bytes += image.allocatedBytes
      case _ => ()
    }
    if (count == 0) "" else s"; no pass is known to use ${NumberText.counted(count, "image", "images")} of ${sizeText(bytes)}"
  }

  private def arrange(): Unit = {
    isStale = false
    val made = new FrameGraphLayout(graph, isFolded)
    layout = made
    pictures.show(made.cards.iterator.flatMap(card => Option(card.picture)).filter(_.view != null).toArray)
  }

  private def drawBar(): Unit = {
    if (ImGui.button("fold")) foldAll()
    ImGui.sameLine()
    if (ImGui.button("unfold")) unfoldAll()
    ImGui.sameLine()
    if (ImGui.button("fit")) canvas.fit()
    ImGui.sameLine()
    if (ImGui.button(if (isFrozen) "go on" else "freeze")) { if (isFrozen) resume() else freeze() }
    ImGui.sameLine()
    ImGui.textUnformatted(if (addedNumber == frozen) s"frame $frozen  $sums" else sums)
    val hint = "the wheel: nearer; drag: move; a click on a card: what is in it"
    ImGui.sameLine()
    val free = ImGui.getContentRegionAvailX - ImGui.calcTextSizeX(hint)
    if (free > 0) {
      ImGui.setCursorPosX(ImGui.getCursorPosX + free)
      ImGui.textDisabled(hint)
    } else ImGui.newLine()
    ImGui.textUnformatted(largest)
    ImGui.sameLine(0f, 0f)
    ImGui.textUnformatted(unseen)
  }

  private def drawParts(shown: FrameGraphLayout): Unit = {
    val name = canvas.chosen
    val card = if (name == null) null else shown.cardNamed(name)
    val state = if (card == null) null else details.imageOf(card)
    view(state)
    val pass = strip.draw(card)
    if (pass != null) goTo(shown, pass)
    val (wide, high) = (ImGui.getContentRegionAvailX, ImGui.getContentRegionAvailY)
    val isWhole = isLarge && card != null
    // a graph is wide and low: under it is room in a large window
    val isBelow = high >= FrameGraphPanel.highLetters * ImGui.getFontSize
    if (!isWhole) {
      if (card == null) canvas.draw(shown, wide, high)
      else if (isBelow) canvas.draw(shown, wide, high * FrameGraphPanel.shareAbove)
      else canvas.draw(shown, wide * FrameGraphPanel.shareAside, high)
      val turned = canvas.turned
      if (turned != null) turn(turned, isFolded = shown.bands.exists(_.scope.group == turned))
    }
    if (card != null) {
      if (!isWhole && !isBelow) ImGui.sameLine()
      if (ImGui.beginChild("details", 0f, 0f, true, ImGuiWindowFlags.HorizontalScrollbar)) {
        if (ImGui.smallButton(if (isLarge) "back to the graph" else "larger")) isLarge = !isLarge
        details.draw(card, shown)
        val clicked = details.clicked
        if (clicked != null) canvas.goTo(clicked)
      }
      ImGui.endChild()
    }
  }

  private def goTo(shown: FrameGraphLayout, pass: FrameGraphPass): Unit = {
    val card = shown.cards.find(_.passes.contains(pass)).orNull
    if (card != null) canvas.goTo(card)
  }

  private def view(state: FrameGraphState | Null): Unit = {
    val view = if (state == null) null else state.view
    if (state == null || view == null) { if (pictures.viewed != null) pictures.view(null) }
    else if (pictures.viewed != state.name) {
      pictures.view(state.name)
      viewer.choose(view.image, view.firstMip, view.firstLayer)
    }
  }
}


private object FrameGraphPanel {
  /** faster than this nobody reads */
  private inline val refreshNs = 500_000_000L
  /** passes in a group that is open at first; an outermost scope is open always */
  private inline val mostOpen = 8
  /** of the room, for the graph when a card is chosen */
  private inline val shareAside = 0.68f
  private inline val shareAbove = 0.42f
  private inline val highLetters = 55
}
