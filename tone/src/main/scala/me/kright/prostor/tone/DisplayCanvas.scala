package me.kright.prostor.tone

import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.view.{Camera, DisplayArea, Displays, Exposure, HdrPicture, ViewGroup, Viewpoint}
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** An HDR picture for one viewer and what each of the windows over it shows of it. The images are made again for other sizes and another kind of
 * picture; what is drawn into the old ones by lists begun already is not lost.
 *
 * @param tone         of the next [[finish]]; not closed with it, nor is one that is set later
 * @param startWindows side by side, in pixels of the screen
 * @param samples      of a pixel at first, as the rest is: [[make]] */
final class DisplayCanvas(val label: String, var tone: Tone, startWindows: ArraySeq[DisplayArea], samples: Int = 4,
                          colorFormat: VulkanFormat = VulkanFormat.Rgba16Float, scale: Double = 1, border: Int = 0)
                         (using VulkanDevice) extends AutoCloseable {
  /** other threads make the next ones like these */
  @volatile private var current = new CanvasImages(label, startWindows, samples, colorFormat, scale, border, Screen.allNeutral.map(_.signal), displays = null)

  private var currentScreens = Screen.allNeutral
  /** those of the groups of the last viewpoint */
  private var ofGroups = Screen.allNeutral

  /** what [[withBorder]] or [[look]] has made last, and of what */
  private var bordered: Viewpoint | Null = null
  private var unbordered: Viewpoint | Null = null

  /** what is drawn into now */
  def images: CanvasImages = current

  private var lastDrawn: CanvasImages | Null = null
  /** at the time of [[lastDrawn]] */
  private var drawnScreens = currentScreens

  /** With the last picture, null before the first: they stay till the next [[begin]] or [[blank]], while [[images]] may be others by then, with nothing in them. */
  private[prostor] def drawn: CanvasImages | Null = lastDrawn

  private var currentExposure = Exposure.ofEv100(15)
  /** those that the last [[finish]] has shown something in */
  private var shownIn: CanvasImages | Null = null
  private var keptInRow = 0

  /** per cd/m²; that of a sunny day until it is set. It holds for the next [[begin]]. */
  def exposure: Double = currentExposure

  def exposure_=(perNit: Double): Unit = {
    currentExposure = perNit
    keepsShown = false
  }

  /** The next [[finish]] leaves in [[shown]] what is there, and the [[meter]] sees the new picture: for a frame whose [[exposure]] is known to be wrong. Setting that takes it
   * back. Where nothing is shown yet, and after three frames in a row, the picture is shown as it is. */
  var keepsShown: Boolean = false

  private[prostor] def isShownKept: Boolean = keepsShown && (shownIn eq current) && keptInRow < DisplayCanvas.mostKept

  /** null for none; what it reads each [[finish]] is [[nits]]. Not closed with it. */
  var meter: Meter | Null = null

  /** cd/m² before the viewer, a few frames ago; 0 without a [[meter]] or before its first reading */
  def nits: Double = {
    val meter = this.meter
    if (meter == null) 0.0 else meter.poll()
  }

  /** Of each window in [[picture]], in its pixels: they are those of the window times [[CanvasImages.scale]]. A viewpoint made
   * for them by hand is given [[withBorder]] to the passes, [[look]] makes one with it. */
  def areas: ArraySeq[DisplayArea] = images.areas

  /** `viewpoint`, made for [[areas]], with what is drawn beyond them; the same without a [[CanvasImages.border]] */
  def withBorder(viewpoint: Viewpoint): Viewpoint = {
    val wider = if (images.margin == 0) viewpoint else viewpoint.withBorder(images.margin).copy(margin = images.margin)
    unbordered = viewpoint
    bordered = wider
    wider
  }

  /** Through displays, with all that is drawn and not shown: beyond them, and with a border what the frames of monitors hide between two of them. Before a
   * frame is recorded: the images are made again if the frames hide more than before. */
  def look(pose: Pga3dMotor, displays: Displays): Viewpoint = {
    val strips = images.hiddenBy(displays)
    if (!images.hasPlacesFor(strips)) replace(images.changed(displays = displays))
    val shown = withBorder(displays.viewpoint(pose, images.areasOf(displays)))
    if (strips.isEmpty) return shown

    val withStrips = shown.copy(groups = shown.groups ++ strips.indices.flatMap { i =>
      val (screen, place) = (pose.sandwich(strips(i).screen), images.stripAreas(i))
      // a head may be behind the plane between two displays
      if ((shown.position v screen.plane) <= 0) None
      else Some(ViewGroup(Camera.through(screen, shown.position).copy(near = displays.near), place.x, place.y, place.width, place.height)
        .widened(left = 0, top = images.margin, right = 0, bottom = images.margin))
    })
    bordered = withStrips
    withStrips
  }

  /** [[Viewpoint.fromAfar]] of what [[look]] or [[withBorder]] has made last */
  private[prostor] def fromAfar(viewpoint: Viewpoint, distance: Double): Viewpoint = {
    val shown = withoutBorder(viewpoint)
    val far = viewpoint.fromAfar(distance)
    unbordered = if (shown eq viewpoint) far else shown.fromAfar(distance)
    bordered = far
    far
  }

  /** what [[look]] or [[withBorder]] has made `viewpoint` of, if it is the last of theirs; any other is as it is */
  private[prostor] def withoutBorder(viewpoint: Viewpoint): Viewpoint = if (viewpoint eq bordered) unbordered.nn else viewpoint

  def picture: HdrPicture = images.picture

  /** what [[finish]] makes: encoded for the screen of each window, of its size */
  def shown: ArraySeq[VulkanImage] = images.shown

  /** of each window, or one for all */
  def screens: ArraySeq[Screen] = currentScreens

  /** Before a frame is recorded. It costs nothing, unless one is sent another signal: then the images are made again, and what draws into them compiles.
   * [[make]] and [[take]] do that beside the frames. */
  def screens_=(screens: ArraySeq[Screen]): Unit = follow(images.windows, screens)

  /** Before a frame is recorded; nothing if they are the same. A window without an area leaves all as it is: it is minimized.
   *
   * @param windows as at the start
   * @param screens of each of them, or one for all */
  def resize(windows: ArraySeq[DisplayArea], screens: ArraySeq[Screen] = this.screens): Unit = if (!windows.exists(_.isEmpty)) follow(windows, screens)

  /** for one window */
  def resize(width: Int, height: Int): Unit = resize(ArraySeq(DisplayArea(0, 0, width, height)))

  /** Another kind of picture, for [[take]]: its images, and the pipelines of all that has drawn into the picture there is now and into what is shown of it.
   * On any thread, while frames go on; where there is no memory for both it throws and nothing has changed.
   *
   * @param scale   pixels of the picture for one of a window, 0.25 to 2
   * @param border  pixels of a window beyond the edges of all of them, 0 to 256
   * @param signals of the screens that [[take]] will be given */
  def make(samples: Int, colorFormat: VulkanFormat = VulkanFormat.Rgba16Float, scale: Double = 1, border: Int = 0,
           signals: ArraySeq[VulkanSignal] = images.signals): CanvasImages = {
    val before = images
    HdrPicture.prepare(HdrPicture.formats(samples, colorFormat = colorFormat), like = before.picture.formats)
    for (shown <- before.signals.map(_.format).distinct; next <- signals.map(_.format).distinct if next != shown) {
      HdrPicture.prepare(VulkanTargetFormats(ArraySeq(next)), like = VulkanTargetFormats(ArraySeq(shown)))
    }
    before.changed(before.windows, samples, colorFormat, scale, border, signals)
  }

  /** Before a frame is recorded, all at once. The canvas closes them from here on; if the windows have changed since [[make]], or the screens have other
   * signals, it makes them anew. */
  def take(made: CanvasImages, screens: ArraySeq[Screen] = this.screens): Unit = {
    val signals = signalsOf(screens, images.windows)
    val isFitting = made.windows == images.windows && made.signals == signals
    val fitting = if (isFitting) made else Using.resource(made)(_.changed(images.windows, signals = signals))
    currentScreens = screens
    replace(fitting)
  }

  private def follow(windows: ArraySeq[DisplayArea], screens: ArraySeq[Screen]): Unit = {
    val signals = signalsOf(screens, windows)
    if (windows != images.windows || signals != images.signals) replace(images.changed(windows, signals = signals))
    currentScreens = screens
  }

  private def signalsOf(screens: ArraySeq[Screen], windows: ArraySeq[DisplayArea]): ArraySeq[VulkanSignal] = {
    if (screens.length != 1 && screens.length != windows.length) {
      throw new IllegalArgumentException(s"$label: ${screens.length} screens for ${windows.length} windows")
    }
    screens.map(_.signal)
  }

  private def replace(next: CanvasImages): Unit = {
    val before = images
    current = next
    if (before ne lastDrawn) before.close()
  }

  /** the last picture is that in [[images]] from here on */
  private def goOver(): Unit = {
    val before = lastDrawn
    lastDrawn = current
    drawnScreens = currentScreens
    if (before != null && (before ne current)) before.close()
  }

  /** the first step of a frame: after it passes draw into `picture.kept` */
  def begin(list: VulkanCommandList): Unit = {
    // and not in `finish`: a pass that still draws into the picture before is refused in this very frame
    goOver()
    picture.exposure = exposure
    list.render(picture.cleared)(_ => ())
  }

  /** in place of [[begin]] and [[finish]]: black windows, and the [[meter]] sees nothing */
  def blank(list: VulkanCommandList): Unit = {
    goOver()
    shown.foreach(blank(list, _))
  }

  private def blank(list: VulkanCommandList, image: VulkanImage): Unit =
    list.render(new VulkanRenderPass("blank", ArraySeq(VulkanAttachment(image.whole, VulkanLoad.Clear(0f, 0f, 0f, 1f)))))(_ => ())

  /** after the last pass into the picture */
  def finish(list: VulkanCommandList, viewpoint: Viewpoint): Unit = {
    picture.resolve(list)
    tone.prepare(list, viewpoint, picture, screensOf(viewpoint))
    val meter = this.meter
    if (meter != null) meter.measure(list, viewpoint, picture)
    if (isShownKept) keptInRow += 1
    else {
      showAll(list)
      keptInRow = 0
      shownIn = current
    }
    keepsShown = false
  }

  private def showAll(list: VulkanCommandList): Unit = {
    var i = 0
    while (i < areas.length) {
      val toned = images.toned(i)
      val onScreen = shown(i)
      tone.drawPart(list, picture, toned, areas(i).x, areas(i).y, screenOf(i))
      if (toned ne onScreen) list.blit(toned.whole, onScreen.whole)
      i += 1
    }
  }

  /** What the last [[finish]] has shown in a window, once more, from [[drawn]] and in sRGB of 8 bits: for the screen it was shown on if that has them, else for one that nobody has corrected. It waits for nothing.
   *
   * @param viewpoint of that picture; null after a [[blank]]
   * @param into      four bytes a pixel of the window
   * @param over      draws what goes over the picture, for this screen */
  private[prostor] def shot(viewpoint: Viewpoint | Null, window: Int, into: VulkanReadback)(over: (VulkanCommandList, VulkanImage, Screen) => Unit)(using device: VulkanDevice): Unit = {
    def imageLike(other: VulkanImage, name: String): VulkanImage =
      new VulkanImage(VulkanImageInfo(s"$label/$name", VulkanFormat.Rgba8, other.info.width, other.info.height, target = true))

    val drawn = lastDrawn.nn
    val isAsShown = drawn.shown(window).info.format == VulkanFormat.Rgba8
    val screen = if (isAsShown) screenOf(window) else Screen.neutral
    Using.resource(imageLike(drawn.toned(window), "shot/toned")) { toned =>
      Using.resource(imageLike(drawn.shown(window), "shot")) { image =>
        device.queue.run("shot") { list =>
          if (viewpoint == null) blank(list, image)
          else {
            tone.prepare(list, viewpoint, drawn.picture, if (isAsShown) screensOf(viewpoint) else Screen.allNeutral)
            tone.drawPart(list, drawn.picture, toned, drawn.areas(window).x, drawn.areas(window).y, screen)
            list.blit(toned.whole, image.whole)
          }
          over(list, image, screen)
          list.read(image.whole, into)
        }
      }
    }
  }

  override def close(): Unit = {
    val before = lastDrawn
    if (before != null && (before ne current)) before.close()
    current.close()
  }

  /** of [[drawn]], as those below are */
  private def screenOf(window: Int): Screen = drawnScreens(if (drawnScreens.length == 1) 0 else window)

  /** a window may hold several displays; a new list only when it differs, for a frame allocates nothing */
  private def screensOf(viewpoint: Viewpoint): ArraySeq[Screen] = if (drawnScreens.length == 1) drawnScreens else {
    val groups = viewpoint.groups
    var isSame = ofGroups.length == groups.length
    var i = 0
    while (isSame && i < groups.length) {
      isSame = ofGroups(i) eq screenOf(groups(i))
      i += 1
    }
    if (!isSame) ofGroups = groups.map(screenOf)
    ofGroups
  }

  /** a hidden strip has that of the display to the left of it */
  private def screenOf(group: ViewGroup): Screen = {
    val (strips, places) = (lastDrawn.nn.strips, lastDrawn.nn.stripAreas)
    var i = 0
    while (i < strips.length && places(i).x != group.x) i += 1
    screenAt(if (i < strips.length) strips(i).beside.x else group.x)
  }

  /** windows lie from left to right */
  private def screenAt(x: Int): Screen = {
    val areas = lastDrawn.nn.areas
    var window = areas.length - 1
    while (window > 0 && areas(window).x > x) window -= 1
    screenOf(window)
  }
}


object DisplayCanvas {
  /** a key held down would jump in every frame, and nobody would see anything */
  private inline val mostKept = 3

  /** for one window, or none */
  def apply(label: String, tone: Tone, width: Int, height: Int)(using VulkanDevice): DisplayCanvas =
    new DisplayCanvas(label, tone, ArraySeq(DisplayArea(0, 0, width, height)))
}
