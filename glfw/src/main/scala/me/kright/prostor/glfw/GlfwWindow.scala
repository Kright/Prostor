package me.kright.prostor.glfw

import me.kright.gametools.util.closeOnFailure
import me.kright.prostor.vulkan.{VulkanCall, VulkanWindow}
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.glfw.GLFWVulkan.glfwCreateWindowSurface
import org.lwjgl.glfw.{Callbacks, GLFWDropCallback}
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil.NULL
import org.lwjgl.vulkan.VkInstance

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** A window with its keys and its mouse. Its size and its input are those of the last [[Glfw.poll]].
 *
 * @param title       at first
 * @param startWidth  at first, on a desktop of scale 1: with another it is so many times as large, as far as the work area of its monitor lets it, and in the same shape
 * @param isShown     false for one that waits for its [[show]], when there is something to see in it */
final class GlfwWindow(val glfw: Glfw, val title: String, startWidth: Int, startHeight: Int, isShown: Boolean = true) extends VulkanWindow with AutoCloseable {
  glfw.requireThread()

  val handle: Long = {
    glfwWindowHint(GLFW_CLIENT_API, GLFW_NO_API)
    glfwWindowHint(GLFW_AUTO_ICONIFY, GLFW_FALSE)
    if (!isShown) glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
    val made = glfwCreateWindow(startWidth, startHeight, title, NULL, NULL)
    if (!isShown) glfwWindowHint(GLFW_VISIBLE, GLFW_TRUE)
    made
  }
  if (handle == NULL) throw GlfwException.ofLastError(s"no window \"$title\" of ${startWidth}x$startHeight")

  /** by `GLFW_KEY_…` */
  val keys: GlfwButtons = new GlfwButtons(GLFW_KEY_LAST + 1)
  val mouse: GlfwMouse = new GlfwMouse(this)

  private var pixelWidth, pixelHeight, unitWidth = 0
  private var currentScale = 1.0
  private var focused, minimized = false
  private var hidden = !isShown
  /** full screen that was asked for while it is hidden */
  private var atShow: (() => Unit) | Null = null
  private var letters = ""
  private var files = ArraySeq.empty[String]
  private var placeBefore: GlfwWindowPlace | Null = null
  /** the monitors it is full screen on, by their handles */
  private var covered = ArraySeq.empty[Long]
  private var spanning: X11Span | Null = null
  private var placeChangeCount = 0
  private var closed = false

  this.closeOnFailure {
    readState()
    // while all monitors are asleep there may be none
    if (currentScale > 1 && glfwGetPlatform() != GLFW_PLATFORM_WAYLAND && glfwGetWindowAttrib(handle, GLFW_MAXIMIZED) == GLFW_FALSE && glfw.monitors.nonEmpty) growByScale()
    listen()
    glfw.add(this)
  }

  /** in pixels, 0 while it is minimized on Windows */
  override def width: Int = pixelWidth

  override def height: Int = pixelHeight

  /** of fonts: 2 on a display of twice the usual density */
  def scale: Double = currentScale

  def isFocused: Boolean = focused

  /** put away by the user: on X11 it keeps its size, and nobody sees what is shown in it */
  def isMinimized: Boolean = minimized

  /** The user wants it gone, by a click on the cross or a key of the desktop. Nothing else has happened to it. */
  def isCloseAsked: Boolean = {
    requireOpen()
    glfwWindowShouldClose(handle)
  }

  /** the answer no to [[isCloseAsked]] */
  def keepOpen(): Unit = {
    requireOpen()
    glfwSetWindowShouldClose(handle, false)
  }

  def isHidden: Boolean = hidden

  /** It leaves the desktop with its size and its surface, and full screen for good. */
  def hide(): Unit = {
    atShow = null
    // GLFW hides none that covers a monitor
    leaveFullScreen()
    glfwHideWindow(handle)
    hidden = true
  }

  def show(): Unit = {
    requireOpen()
    glfwShowWindow(handle)
    hidden = false
    val covering = atShow
    atShow = null
    if (covering != null) covering()
  }

  /** the letters typed since the frame before, for text fields; [[keys]] are for all else */
  def typed: String = letters

  /** the paths of the files dropped onto the window since the frame before */
  def dropped: ArraySeq[String] = files

  /** It grows when [[monitor]] may be another: the window has moved, has another size, covers a monitor or does so no more, or the monitors have changed. */
  def placeChanges: Int = placeChangeCount

  /** the one that shows the most of the window, of a [[span]] the one in the middle; on Wayland, which does not tell, the first. Asks the system: not for every frame. */
  def monitor: GlfwMonitor = {
    requireOpen()
    val all = glfw.monitors
    if (all.isEmpty) throw new GlfwException("no monitor")
    val own = if (covered.length > 1) covered(covered.length / 2) else glfwGetWindowMonitor(handle)
    if (own != NULL) all.find(_.handle == own).getOrElse(all.head)
    else {
      val place = GlfwWindowPlace.of(handle)
      all.maxBy(place.areaOn)
    }
  }

  /** false again after the `Glfw.poll` that finds a monitor of it gone */
  def isFullScreen: Boolean = placeBefore != null

  /** how many monitors it is full screen on: 0 for a plain window, more than 1 after a [[span]] */
  def monitorsCovered: Int = covered.length

  /** the whole of one monitor, in the mode of the desktop; of a hidden window from its [[show]] on */
  def fullScreen(on: GlfwMonitor = monitor): Unit = whenShown {
    val now = asTheyAre(ArraySeq(on)).head
    cover(ArraySeq(now))
    glfwSetWindowMonitor(handle, now.handle, 0, 0, now.width, now.height, now.refreshHz)
    // without a desktop GLFW tells nobody of the new size
    if (!glfw.hasDesktop) readState()
  }

  /** one window over several monitors, which show it as one picture; of a hidden window from its [[show]] on. Over a single one it is [[fullScreen]]. */
  def span(over: ArraySeq[GlfwMonitor] = glfw.monitors): Unit = {
    require(over.nonEmpty, "a window over no monitors")
    if (over.length == 1) {
      fullScreen(over.head)
      return
    }
    if (!glfw.canSpan) {
      throw new GlfwException("Wayland lets no window span several monitors: make a window for each and `fullScreen` them, or start GLFW on X11")
    }
    whenShown(spanOver(over))
  }

  private def spanOver(over: ArraySeq[GlfwMonitor]): Unit = {
    val now = asTheyAre(over)
    cover(now)
    val place = GlfwWindowPlace.over(now)
    glfwSetWindowAttrib(handle, GLFW_DECORATED, GLFW_FALSE)
    glfwSetWindowMonitor(handle, NULL, place.x, place.y, place.width, place.height, GLFW_DONT_CARE)
    if (glfwGetPlatform() == GLFW_PLATFORM_X11) spanning = new X11Span(handle, place)
  }

  /** back to where it was, or onto the first monitor if nothing shows that place any more */
  def leaveFullScreen(): Unit = {
    requireOpen()
    atShow = null
    val before = placeBefore
    if (before != null) {
      val place = before.shownOn(glfw.monitors)
      leaveSpan()
      covered = ArraySeq.empty
      glfwSetWindowAttrib(handle, GLFW_DECORATED, if (place.isDecorated) GLFW_TRUE else GLFW_FALSE)
      glfwSetWindowMonitor(handle, NULL, place.x, place.y, place.width, place.height, GLFW_DONT_CARE)
      placeBefore = null
      placeChangeCount += 1
    }
  }

  override def createSurface(instance: VkInstance): Long = {
    requireOpen()
    VulkanCall.handle("glfwCreateWindowSurface")((_, made) => glfwCreateWindowSurface(instance, handle, null, made))
  }

  /** after its surface, else it is refused */
  override def close(): Unit = {
    glfw.requireThread()
    if (!closed) {
      val shown = surface
      if (shown != null) throw new IllegalStateException(s"$this is closed before its surface ${shown.label}, which goes first")
      closed = true
      glfw.remove(this)
      // a callback is held until it is freed, and holds the window with all it reaches
      Callbacks.glfwFreeCallbacks(handle)
      glfwDestroyWindow(handle)
    }
  }

  override def toString: String = s"the window \"$title\""

  /** Throws by the name of the window if it is closed, or if the caller is not the thread of GLFW: a call of GLFW on the [[handle]] would end the process. */
  def requireOpen(): Unit = {
    glfw.requireThread()
    if (closed) throw new IllegalStateException(s"$this is closed")
  }

  /** GLFW has made the window a plain one of the size of the monitor by now, which a window manager may take for full screen on another; it knows nothing of a span */
  private[glfw] def leaveMonitorsBut(present: ArraySeq[GlfwMonitor]): Unit = {
    if (!covered.forall(handle => present.exists(_.handle == handle))) {
      if (glfwGetPlatform() == GLFW_PLATFORM_X11) X11Span.changeState(new X11Library, handle, X11Span.remove)
      leaveFullScreen()
    }
  }

  /** of the pixels of the mouse */
  private[glfw] def pixelsPerUnit: Double = if (unitWidth == 0) 1.0 else pixelWidth.toDouble / unitWidth

  private[glfw] def monitorsHaveChanged(): Unit = placeChangeCount += 1

  private[glfw] def beginInput(): Unit = {
    keys.begin()
    mouse.begin()
    letters = ""
    files = ArraySeq.empty
  }

  /** Wayland does it itself. GLFW_SCALE_TO_MONITOR is not for this: it goes on when the window is on another monitor, see `glfw/DESIGN.md`. */
  private def growByScale(): Unit = {
    val made = GlfwWindowPlace.of(handle)
    // what is asked for and not what is there: the hint of GLFW may have been set by the program
    val place = made.copy(width = startWidth, height = startHeight).grown(currentScale, GlfwWindowPlace.roomOn(monitor, handle))
    glfwSetWindowSize(handle, place.width, place.height)
    if (place.x != made.x || place.y != made.y) glfwSetWindowPos(handle, place.x, place.y)
    // on X11 the window manager does it, when it gets to it, or never
    val until = System.nanoTime() + 200_000_000L
    while ({ readState(); (pixelWidth != place.width || pixelHeight != place.height) && System.nanoTime() < until }) Thread.sleep(1)
  }

  private def readState(): Unit = Using.resource(MemoryStack.stackPush()) { stack =>
    val (x, y) = (stack.mallocInt(1), stack.mallocInt(1))
    glfwGetFramebufferSize(handle, x, y)
    pixelWidth = x.get(0)
    pixelHeight = y.get(0)
    glfwGetWindowSize(handle, x, y)
    unitWidth = x.get(0)
    val (scaleX, scaleY) = (stack.mallocFloat(1), stack.mallocFloat(1))
    glfwGetWindowContentScale(handle, scaleX, scaleY)
    currentScale = scaleX.get(0)
    focused = glfwGetWindowAttrib(handle, GLFW_FOCUSED) == GLFW_TRUE
  }

  private def listen(): Unit = {
    glfwSetFramebufferSizeCallback(handle, (_, width, height) => {
      pixelWidth = width
      pixelHeight = height
    })
    glfwSetWindowSizeCallback(handle, (_, width, _) => {
      unitWidth = width
      placeChangeCount += 1
    })
    glfwSetWindowPosCallback(handle, (_, _, _) => placeChangeCount += 1)
    glfwSetWindowContentScaleCallback(handle, (_, scale, _) => currentScale = scale)
    glfwSetWindowFocusCallback(handle, (_, isFocused) => focused = isFocused)
    glfwSetWindowIconifyCallback(handle, (_, isIconified) => minimized = isIconified)

    glfwSetKeyCallback(handle, (_, key, _, action, _) => if (key != GLFW_KEY_UNKNOWN) keys.set(key, isDown = action != GLFW_RELEASE))
    glfwSetCharCallback(handle, (_, codePoint) => letters += Character.toString(codePoint))
    glfwSetMouseButtonCallback(handle, (_, button, action, _) => mouse.buttons.set(button, isDown = action != GLFW_RELEASE))
    glfwSetCursorPosCallback(handle, (_, x, y) => mouse.moveTo(x, y))
    glfwSetCursorEnterCallback(handle, (_, isInside) => mouse.enter(isInside))
    glfwSetScrollCallback(handle, (_, x, y) => mouse.scroll(x, y))
    glfwSetDropCallback(handle, (_, count, names) => {
      files ++= (0 until count).map(GLFWDropCallback.getName(names, _))
      // X11 and Windows have told its place, though the mouse was never let in: it is held by where the drag came from
      if (glfwGetPlatform() != GLFW_PLATFORM_WAYLAND) mouse.enter(isInside = true)
    })
  }

  /** those of now: GLFW dies of a monitor that is gone, and an old mode would become that of the desktop */
  private def asTheyAre(monitors: ArraySeq[GlfwMonitor]): ArraySeq[GlfwMonitor] = {
    val all = glfw.monitors
    monitors.map(monitor => all.find(_.handle == monitor.handle).getOrElse {
      throw new GlfwException(s"$this: the monitor \"${monitor.name}\" is gone, `glfw.monitors` are those there are")
    })
  }

  private def cover(monitors: ArraySeq[GlfwMonitor]): Unit = {
    if (placeBefore == null) placeBefore = GlfwWindowPlace.of(handle)
    leaveSpan()
    covered = monitors.map(_.handle)
    placeChangeCount += 1
  }

  private def whenShown(covering: => Unit): Unit = {
    requireOpen()
    if (hidden) atShow = () => covering else covering
  }

  private def leaveSpan(): Unit = {
    val span = spanning
    if (span != null) span.close()
    spanning = null
  }
}
