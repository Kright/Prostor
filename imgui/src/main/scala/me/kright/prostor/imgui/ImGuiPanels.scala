package me.kright.prostor.imgui

import imgui.flag.ImGuiBackendFlags
import imgui.internal.ImGuiContext
import imgui.{ImDrawData, ImFontAtlas, ImGui, ImGuiIO}
import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import me.kright.prostor.vulkan.*
import org.lwjgl.system.libc.LibCLocale

import java.nio.file.{Files, StandardCopyOption}
import scala.util.Using

/** A context of ImGui with its letters, drawn into pictures that are encoded for a display. The thread of `main`.
 *
 * @param targets  of the passes [[draw]] is called in, the image for a display first; a pass of others waits for a pipeline in its first [[draw]]
 * @param scale    of letters and paddings, `GlfwWindow.scale`
 * @param addFonts instead of [[ImGuiPanels.addDefaultFont]]; sizes are without the scale */
final class ImGuiPanels(val label: String, compiler: ShaderCompiler, targets: VulkanTargetFormats, val scale: Double = 1.0,
                        addFonts: ImFontAtlas => Unit = ImGuiPanels.addDefaultFont)(using VulkanDevice) extends AutoCloseable {
  ImGuiLibrary.load()

  private val scope = new CloseableScope
  private val renderer = scope(new ImGuiRenderer(label, compiler, targets))
  private val textures = scope(new ImGuiTextures(label))

  val context: ImGuiContext = ImGui.createContext()
  scope[AutoCloseable](() => ImGui.destroyContext(context))
  makeCurrent()
  /** of this context, whichever is current */
  val io: ImGuiIO = new ImGuiIO(ImGui.getIO.ptr)
  private val data = new ImDrawData(0L)

  scope.closeOnFailure(start())

  /** for calls of `ImGui` outside of [[frame]] when there are several contexts */
  def makeCurrent(): Unit = ImGui.setCurrentContext(context)

  /** The panels of a frame: `body` calls `ImGui`. Also when nothing will be drawn, for the panels hear the input here.
   *
   * @param width of the picture in pixels
   * @param dt    seconds since the frame before */
  inline def frame(width: Int, height: Int, dt: Double)(inline body: Unit): Unit = {
    begin(width, height, dt)
    try body finally end()
  }

  /** the step of [[frame]], which is inline; [[end]] goes after it whatever happens */
  def begin(width: Int, height: Int, dt: Double): Unit = {
    makeCurrent()
    io.setDisplaySize(width.toFloat, height.toFloat)
    // ImGui ends the process at a 0, the dt of a game on pause
    io.setDeltaTime(Math.max(dt.toFloat, 1e-6f))
    ImGui.newFrame()
  }

  def end(): Unit = {
    ImGui.render()
    data.ptr = ImGui.getDrawData.ptr
    textures.update(data)
  }

  /** The panels of the last [[frame]] over what is in the rectangle of the pass; a push and a draw for each part of a texture or of a clip.
   *
   * @param signal what the picture under them is encoded for
   * @param paper  how bright the white of the panels is: a share of the whole for sRGB, cd/m² for HDR. `Screen.paperLight` of `prostor-tone` */
  def draw(list: VulkanCommandList, render: VulkanRenderCommands, signal: VulkanSignal = VulkanSignal.Srgb8, paper: Double = 1): Unit =
    if (data.isValidPtr) renderer.draw(list, render, data, signal, paper.toFloat)

  /** the mouse is over a panel or has begun a drag there; of the last [[frame]] */
  def wantsMouse: Boolean = io.getWantCaptureMouse

  /** somebody types into a panel; of the last [[frame]] */
  def wantsKeys: Boolean = io.getWantCaptureKeyboard

  override def close(): Unit = scope.close()

  private def start(): Unit = {
    // numbers are printed and read by the C library, in the language Java has set for the process
    LibCLocale.setlocale(LibCLocale.LC_NUMERIC, "C")
    io.setIniFilename(null)
    // a `begin` without an `end` is mended and told on the screen instead of ending the process
    io.setConfigErrorRecoveryEnableAssert(false)
    io.addBackendFlags(ImGuiBackendFlags.RendererHasTextures | ImGuiBackendFlags.RendererHasVtxOffset)
    // its letters are sharper at these sizes than those of stb_truetype, which are smoothed sideways
    io.getFonts.setFreeTypeRenderer(true)
    addFonts(io.getFonts)
    val style = ImGui.getStyle
    style.scaleAllSizes(scale.toFloat)
    style.setFontScaleDpi(scale.toFloat)
  }
}


object ImGuiPanels {
  /** For a program that has no panels: a call of `ImGui`, which would end the process without a word, throws an `UnsatisfiedLinkError` that begins with `why`. Not once
   * any [[ImGuiPanels]] were made in this process.
   *
   * @param why is part of a path, so on Windows not all signs may be in it */
  def refuse(why: String): Unit = ImGuiLibrary.refuse(why)

  private inline val defaultFont = "JetBrainsMonoNL-SemiBold.ttf"

  /** JetBrains Mono with Cyrillic and Greek, 15 pixels */
  def addDefaultFont(atlas: ImFontAtlas): Unit = Using.resource(classOf[ImGuiPanels].getResourceAsStream(defaultFont).nn) { font =>
    // through a file: of an array the binding leaves ImGui a pointer that the collector may move
    val file = Files.createTempFile("prostor-", ".ttf")
    try {
      Files.copy(font, file, StandardCopyOption.REPLACE_EXISTING)
      atlas.addFontFromFileTTF(file.toString, 15f)
    } finally Files.delete(file)
  }
}
