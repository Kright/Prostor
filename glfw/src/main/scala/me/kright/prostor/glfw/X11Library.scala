package me.kright.prostor.glfw

import org.lwjgl.glfw.GLFWNativeX11.{glfwGetX11Display, glfwGetX11Window}
import org.lwjgl.system.{MemoryStack, MemoryUtil}
import org.lwjgl.system.linux.X11.*
import org.lwjgl.system.linux.{XClientMessageEvent, XEvent}

import java.lang.foreign.ValueLayout.{JAVA_INT, JAVA_LONG, JAVA_SHORT}
import java.lang.foreign.{Arena, FunctionDescriptor, Linker, MemoryLayout, MemorySegment, SymbolLookup}
import java.lang.invoke.MethodHandle
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** What a window over several monitors needs of Xlib and GLFW does not do, on the connection of GLFW; those LWJGL lacks are bound here. A
 * `long` of C is taken for 64 bits. */
private[glfw] final class X11Library {
  private val linker = Linker.nativeLinker()
  private val x11 = SymbolLookup.libraryLookup("libX11.so.6", Arena.global())

  private val internAtom = function(x11, "XInternAtom", JAVA_LONG, JAVA_LONG, JAVA_LONG, JAVA_INT)
  private val changeProperty = function(x11, "XChangeProperty", JAVA_INT, JAVA_LONG, JAVA_LONG, JAVA_LONG, JAVA_LONG, JAVA_INT, JAVA_INT, JAVA_LONG, JAVA_INT)
  private val deleteProperty = function(x11, "XDeleteProperty", JAVA_INT, JAVA_LONG, JAVA_LONG, JAVA_LONG)
  private val flush = function(x11, "XFlush", JAVA_INT, JAVA_LONG)
  /** null on a system without the library, which GLFW does without too */
  private val queryScreens: MethodHandle | Null =
    try function(SymbolLookup.libraryLookup("libXinerama.so.1", Arena.global()), "XineramaQueryScreens", JAVA_LONG, JAVA_LONG, JAVA_LONG) catch {
      case _: IllegalArgumentException => null
    }

  private val display = glfwGetX11Display()

  def atom(name: String): Long = Using.resource(Arena.ofConfined()) { arena =>
    internAtom.invokeWithArguments(display, arena.allocateFrom(name).address, 0).asInstanceOf[Long]
  }

  /** the monitors by the numbers window managers know them by; none where Xinerama is off or not there */
  def screens(): ArraySeq[X11Screen] = Using.resource(Arena.ofConfined()) { arena =>
    val count = arena.allocate(JAVA_INT)
    val found = if (queryScreens == null) 0L else queryScreens.invokeWithArguments(display, count.address).asInstanceOf[Long]
    if (found == 0) ArraySeq.empty
    else {
      // int screen_number; short x_org, y_org, width, height
      val infos = MemorySegment.ofAddress(found).reinterpret(count.get(JAVA_INT, 0) * 12L)
      def short(screen: Int, index: Int): Int = infos.get(JAVA_SHORT, screen * 12L + 4 + index * 2)
      val screens = ArraySeq.tabulate(count.get(JAVA_INT, 0)) { i =>
        X11Screen(infos.get(JAVA_INT, i * 12L), x = short(i, 0), y = short(i, 1), width = short(i, 2), height = short(i, 3))
      }
      nXFree(found)
      screens
    }
  }

  /** asks the window manager, which listens at the root window
   *
   * @param window of GLFW
   * @param data   five numbers at most */
  def ask(window: Long, message: String, data: Long*): Unit = Using.resource(MemoryStack.stackPush()) { stack =>
    val event = XEvent.calloc(stack)
    event.xclient()
      .`type`(ClientMessage)
      .send_event(true)
      .display(display)
      .window(glfwGetX11Window(window))
      .message_type(atom(message))
      .format(32)
    // `data_l` of LWJGL 3.4.3 writes 40 bytes too far: it takes the union for a struct, and the window manager reads zeros
    for ((value, i) <- data.zipWithIndex) MemoryUtil.memPutLong(event.address + XClientMessageEvent.DATA + i * 8L, value)
    val root = XRootWindow(display, XDefaultScreen(display))
    if (XSendEvent(display, root, false, SubstructureNotifyMask | SubstructureRedirectMask, event) == 0) {
      throw new GlfwException(s"the X server did not take $message")
    }
    flush.invokeWithArguments(display)
  }

  /** a property of the type CARDINAL; null takes it away */
  def setProperty(window: Long, name: String, value: java.lang.Long | Null): Unit = Using.resource(Arena.ofConfined()) { arena =>
    val target = glfwGetX11Window(window)
    if (value == null) deleteProperty.invokeWithArguments(display, target, atom(name))
    else {
      val data = arena.allocateFrom(JAVA_LONG, value.longValue)
      changeProperty.invokeWithArguments(display, target, atom(name), X11Library.cardinal, 32, PropModeReplace, data.address, 1)
    }
    flush.invokeWithArguments(display)
  }

  private def function(library: SymbolLookup, name: String, result: MemoryLayout, arguments: MemoryLayout*): MethodHandle =
    linker.downcallHandle(library.findOrThrow(name), FunctionDescriptor.of(result, arguments*))
}


private object X11Library {
  /** XA_CARDINAL of Xatom.h */
  private inline val cardinal = 6L
}
