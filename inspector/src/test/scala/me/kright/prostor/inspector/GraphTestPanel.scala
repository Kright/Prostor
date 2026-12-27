package me.kright.prostor.inspector

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.*

/** the panel of a graph over the frames of [[GraphTestFrame]], in a picture of its own */
final class GraphTestPanel(width: Int = 2400, height: Int = 900)(using val device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val screen: PanelTestScreen = scope(new PanelTestScreen(width, height)(panel.draw()))
  val made: GraphTestFrame = scope(new GraphTestFrame(screen.screen.glsl))
  val frames: VulkanFrames = scope(new VulkanFrames(inFlight = 1))
  val panel: FrameGraphPanel = scope(new FrameGraphPanel(screen.screen.glsl, frames.history))

  /** @return the text of the panel, without that in the graph */
  def frame(isDrawn: Boolean = true, isLogged: Boolean = true): String = {
    frames.await()
    val text = if (isDrawn) screen.frame(isLogged) else ""
    made.run(frames)(after = list => if (isDrawn) screen.screen.record(list)).await()
    text
  }

  /** frames until `isThere`: the graph is made of frames that are done, and pictures are taken in turns */
  def frameUntil(what: String)(isThere: => Boolean): Unit = {
    val until = System.nanoTime() + 20_000_000_000L
    while (!isThere && System.nanoTime() < until) frame()
    assert(isThere, what)
  }

  /** until each picture that is shown has been taken */
  def settle(): this.type = {
    frameUntil("the pictures")(panel.layout != null && cards.exists(_.picture != null) && cards.forall(isPainted))
    this
  }

  /** frames until the panel says that it keeps one */
  def keptNumber(): Long = {
    frameUntil("the frame that is kept")(frame().contains(s"frame ${panel.graph.number}  GPU"))
    panel.graph.number
  }

  private def isPainted(card: FrameGraphCard): Boolean = {
    val picture = card.picture
    val place = if (picture == null) null else panel.pictures.of(picture)
    picture == null || (place != null && place.isPainted)
  }

  def cards: collection.IndexedSeq[FrameGraphCard] = panel.layout.nn.cards

  /** @param name of the card, or its end */
  def card(name: String): FrameGraphCard = cards.find(card => card.name == name).getOrElse(throw new AssertionError(s"no $name in ${cards.map(_.name)}"))

  /** the small picture of an image after a pass */
  def small(name: String): GraphTestPicture = {
    val place = panel.pictures.of(card(name).picture.nn).nn
    new GraphTestPicture(VulkanTestPixels.of(live("inspector/pictures").get.whole), place.left, place.top, place.width, place.height)
  }

  /** the one beside the graph */
  def large: GraphTestPicture = {
    val image = live("inspector/image").get
    new GraphTestPicture(VulkanTestPixels.of(image.whole), 0, 0, image.info.width, image.info.height)
  }

  def live(label: String): Option[VulkanImage] = device.lifetimes.live.collectFirst { case image: VulkanImage if image.label == label => image }

  def ownLeft: Seq[String] = device.lifetimes.live.map(_.label).filter(_.startsWith("inspector/")).toSeq

  /** @param x of the screen, as y is */
  def click(x: Float, y: Float, times: Int = 1): Unit = {
    val io = screen.screen.panels.io
    io.addMousePosEvent(x, y)
    frame()
    for (_ <- 0 until times; isDown <- Seq(true, false)) {
      io.addMouseButtonEvent(0, isDown)
      frame()
    }
    frame()
  }

  def click(card: FrameGraphCard): Unit = clickAt(card, times = 1)

  def clickTwice(card: FrameGraphCard): Unit = clickAt(card, times = 2)

  private def clickAt(card: FrameGraphCard, times: Int): Unit = {
    val canvas = panel.canvas

    def place: (Float, Float) = (canvas.toX(this.card(card.name).x + 1), canvas.toY(this.card(card.name).y + 0.7f))

    // cards move until the mouse is over them
    var (last, now) = ((0f, 0f), place)
    while (last != now) {
      screen.screen.panels.io.addMousePosEvent(now._1, now._2)
      frame()
      last = now
      now = place
    }
    click(now._1, now._2, times)
  }

  def picture: VulkanTestPixels = VulkanTestPixels.of(screen.screen.picture.whole)

  override def close(): Unit = scope.close()
}
