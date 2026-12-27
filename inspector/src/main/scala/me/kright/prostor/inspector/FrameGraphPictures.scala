package me.kright.prostor.inspector

import me.kright.prostor.imgui.ImGuiTexture
import me.kright.prostor.vulkan.*

import scala.collection.mutable

/** Small pictures of the images of a graph, each taken right after the pass that has written it, while the lists are recorded. A few are taken a
 * frame, in turns, so a program with the graph open is not much slower.
 *
 * It leaves the queue by itself a second after the last [[ask]], and gives its images and those of the viewer back.
 *
 * @param viewer paints the small ones too, and is told to take the picture of [[viewed]] at its moment */
private[inspector] final class FrameGraphPictures(graph: FrameGraph, history: VulkanFrameHistory, viewer: FrameImage)
                                                (using device: VulkanDevice) extends VulkanListObserver, AutoCloseable {
  private val target = new ImageTarget("inspector/pictures")
  private val places = mutable.HashMap[String, FrameGraphPicture]()
  private val paths = new FrameRowPaths
  private var number = 0L
  private var turn = 0
  private var turns = 1
  private var askedNs = 0L
  /** the frame that draws the panels of the last [[ask]], however long it takes */
  private var askedNumber = 0L

  private var viewedName: String | Null = null
  /** what the viewer looks at after [[onlyIn]], and the image it was copied from */
  private var kept, keptFrom: VulkanImage | Null = null

  /** All pictures are taken in this frame, and none after it but the large one of an image chosen later: it is of the next frame that has its pass.
   * The viewer looks at a copy then. 0 while pictures are taken in turns. */
  var onlyIn = 0L

  /** the state in the viewer, by its name; null for none */
  def viewed: String | Null = viewedName

  def view(name: String | Null): Unit = {
    viewedName = name
    closeKept()
  }

  /** the image of the program that `image` is, or is a copy of */
  def originalOf(image: VulkanImage): VulkanImage = {
    val from = keptFrom
    if (from != null && (image eq kept)) from else image
  }

  /** Somebody looks.
   *
   * @return whether the queue is observed from now on: the first whole frame is the one after that which is open */
  def ask(): Boolean = {
    askedNs = System.nanoTime()
    askedNumber = history.openNumber
    val begins = device.queue.observer ne this
    if (begins) device.queue.observer = this
    begins
  }

  /** 0 for no texture */
  def texture: Long = {
    val image = target.image
    if (image == null) ImGuiTexture.none else ImGuiTexture.of(image.whole)
  }

  def pixels: Int = {
    val image = target.image
    if (image == null) 1 else image.info.width
  }

  def rows: Int = {
    val image = target.image
    if (image == null) 1 else image.info.height
  }

  def of(state: FrameGraphState): FrameGraphPicture | Null = places.getOrElse(state.name, null)

  /** Those that are shown now, [[FrameGraphPictures.most]] at most. Others that were taken before stay while there is room, and all of them while
   * the frame is kept. */
  def show(states: collection.Seq[FrameGraphState]): Unit = {
    val shown = states.take(FrameGraphPictures.most)
    val isTaken = onlyIn != 0 && number >= onlyIn
    val hasAll = shown.forall(state => FrameGraphPictures.fits(places.getOrElse(state.name, null), state))
    if (!isTaken && (onlyIn != 0 || !hasAll || places.size > 2 * shown.length + 16)) {
      places.clear()
      for ((state, i) <- shown.zipWithIndex) places(state.name) = FrameGraphPictures.placeOf(state, i)
      turns = Math.max(Math.ceilDiv(shown.length, FrameGraphPictures.aFrame), 1)
      if (shown.nonEmpty) target.fit(FrameGraphPictures.inRow * FrameGraphPictures.wide, Math.ceilDiv(shown.length, FrameGraphPictures.inRow) * FrameGraphPictures.high)
    }
  }

  override def rowRecorded(list: VulkanCommandList, row: Int): Unit = {
    if (Thread.currentThread() eq device.queue.owner) {
      if (history.openNumber > askedNumber && System.nanoTime() - askedNs > FrameGraphPictures.keptNs) {
        close()
        return
      }
      if (history.openNumber != number) beginFrame()
      if (kept != null) viewer.record(list)
      val path = paths.pathOf(list.record, row)
      val pass = graph.passAt(path)
      if (pass != null && target.pass != null) take(list, row, pass)
    }
  }

  /** the next [[ask]] and [[show]] begin again */
  override def close(): Unit = {
    if (device.queue.observer eq this) device.queue.observer = null
    viewer.rest()
    target.close()
    closeKept()
    places.clear()
    paths.clear()
  }

  private def beginFrame(): Unit = {
    number = history.openNumber
    turn = (turn + 1) % turns
    paths.begin()
    viewer.closeUnused(since = System.nanoTime() - FrameGraphPictures.keptNs)
  }

  private def take(list: VulkanCommandList, row: Int, pass: FrameGraphPass): Unit = {
    val uses = list.record.uses
    // it grows by what is recorded here
    var i = uses.length - 1
    while (i >= 0 && uses.rowOf(i) >= row) {
      val view = uses.viewOf(i)
      if (view != null) {
        val use = uses.useOf(i)
        val state = FrameGraphPictures.stateIn(if (use.writes) pass.leaves else pass.finds, view.image)
        if (state != null && (use.writes || state.writer == null)) take(list, state, view)
      }
      i -= 1
    }
  }

  private def take(list: VulkanCommandList, state: FrameGraphState, view: VulkanImageView): Unit = {
    if (viewedName == state.name) { if (onlyIn == 0 || number < onlyIn) viewer.record(list) else if (kept == null) keep(list, view) }
    val place = places.getOrElse(state.name, null)
    if (place != null && isTime(place)) {
      val push = viewer.look.pushOf(view.image, view.firstMip, view.firstLayer, place.left, place.top, place.width, place.height, taps = 3)
      place.fault = viewer.painterNow().paint(list, target.pass.nn, place.left, place.top, place.width, place.height, view.image, push)
      place.isPainted = true
    }
  }

  private def isTime(place: FrameGraphPicture): Boolean =
    if (onlyIn == 0 || number < onlyIn) place.turn % turns == turn else number == onlyIn

  private def keep(list: VulkanCommandList, view: VulkanImageView): Unit = {
    val from = view.image
    if (viewer.painterNow().faultOf(list, from, view.firstMip, view.firstLayer) != null) viewer.record(list)
    else {
      val copy = new VulkanImage(from.info.copy(label = "inspector/kept", storage = false))
      kept = copy
      keptFrom = from
      list.copy(from.whole, copy.whole)
      viewer.choose(copy, view.firstMip, view.firstLayer)
    }
  }

  private def closeKept(): Unit = {
    val copy = kept
    if (copy != null) copy.close()
    kept = null
    keptFrom = null
  }
}


private object FrameGraphPictures {
  private inline val keptNs = 1_000_000_000L
  /** pictures in one image */
  private inline val most = 120
  /** pictures taken a frame */
  private inline val aFrame = 6
  private inline val inRow = 10
  /** of the room for one, in pixels */
  private inline val wide = 224
  private inline val high = 164

  private def placeOf(state: FrameGraphState, index: Int): FrameGraphPicture = {
    val view = state.view.nn
    val width = Math.max(Math.min(wide.toLong, high.toLong * view.width / view.height).toInt, 1)
    val height = Math.max(Math.min(high.toLong, width.toLong * view.height / view.width).toInt, 1)
    new FrameGraphPicture(index, left = index % inRow * wide, top = index / inRow * high, width, height)
  }

  private def fits(place: FrameGraphPicture | Null, state: FrameGraphState): Boolean = {
    if (place == null) return false
    val now = placeOf(state, 0)
    now.width == place.width && now.height == place.height
  }

  private def stateIn(uses: collection.IndexedSeq[FrameGraphUse], image: VulkanImage): FrameGraphState | Null = {
    var alike: FrameGraphState | Null = null
    var i = 0
    while (i < uses.length) {
      val state = uses(i).state
      if (state.resource.resource eq image) return state
      if (state.resource.label == image.label) alike = state
      i += 1
    }
    alike
  }
}
