package me.kright.prostor.text

import me.kright.gametools.flatarray.{FlatBuffer, FlatDoubleSerializer}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.LineColor
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuTexture

import scala.collection.immutable.ArraySeq

/** Lines of text over a finished picture, sharp at any size, until [[clear]]. Nothing is seen of them before [[prepare]] has ended. One thread, but for that.
 *
 * @param tell takes what a program is to know, once for each kind: a line that did not fit, a letter that is not there */
final class ScreenText(compiler: ShaderCompiler, val font: TextFont = TextFont.inter(), tell: String => Unit = System.err.println(_))(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val lines = FlatBuffer[TextLine](64)
  private val letters = FlatBuffer[TextLetter](1024)
  private val linear = device.samplers(VulkanSamplerInfo(VulkanFilter.Trilinear, VulkanWrap.ClampToEdge, VulkanWrap.ClampToEdge))
  @volatile private var made: ScreenText.Made | Null = null
  private var hasToldOfWidth = false
  private var hasToldOfLetter = false

  /** Makes the letters and the shaders, 0.1 s and more, on any thread; once more it only compiles for other `targets`.
   *
   * @param targets of the passes it will draw in; for others the first [[draw]] compiles */
  def prepare(targets: ArraySeq[VulkanTargetFormats]): Unit = synchronized {
    val before = made
    val ready = if (before == null) make() else before
    targets.foreach(ready.program.pipeline(ScreenText.state, _))
    made = ready
  }

  private def make(): ScreenText.Made = {
    val program = scope(new VulkanProgram("text", ArraySeq(TextGlsl.vertex.compile(compiler, VulkanShaderStage.Vertex), TextGlsl.fragment.compile(compiler, VulkanShaderStage.Fragment))))
    val sheet = new LetterSheet(font)
    val image = scope(new VulkanImage(VulkanImageInfo("text/letters", VulkanFormat.R8, LetterSheet.width, sheet.height)))
    device.uploads.writeImage(image)(bytes => bytes.copyFrom(java.lang.foreign.MemorySegment.ofArray(sheet.texels)))
    new ScreenText.Made(program, sheet, image.whole.texture)
  }

  def isReady: Boolean = made != null

  /** A line, always whole on one display: a longer one than the display is drawn smaller, so that it fits, and one that would go over an edge is moved in.
   *
   * @param text  its letters are read at once, so a `StringBuilder` may be used again
   * @param x     a share of the width of the display, from the left: of the middle of the line, or by `align` of an end
   * @param y     a share of the height, from the top: of the middle of a capital letter
   * @param size  of the text, a share of the height; a capital letter is 0.73 of it
   * @param color its opacity fades the rim too
   * @param display from the left, 0 for the first; by default the one in the middle
   * @param edge  of a soft rim around the letters, which keeps them readable over any picture; `LineColor.black.withOpacity(0)` for none */
  def line(text: CharSequence, x: Double = 0.5, y: Double = 0.5, size: Double = 0.05, color: LineColor = LineColor.white, align: TextAlign = TextAlign.Middle,
           display: Int = ScreenText.middle, edge: LineColor = ScreenText.dark): Unit = {
    // `require` would make an object of its message for each line
    if (!(size > 0 && size < Double.PositiveInfinity && Math.abs(x) < Double.PositiveInfinity && Math.abs(y) < Double.PositiveInfinity) || display < ScreenText.middle) {
      throw new IllegalArgumentException(s"text `$text` at $x, $y of the size $size on display $display")
    }
    val first = letters.size
    val width = addLetters(text)
    lines += TextLine(first, letters.size - first, width, x, y, size, color.rgba, edge.rgba, align.ordinal, display)
  }

  def clear(): Unit = {
    lines.clear()
    letters.clear()
  }

  /** The lines of one display.
   *
   * @param x        with the three after it: the rectangle of the display in the pass, pixels from the top left
   * @param display  its number from the left
   * @param displays how many there are
   * @param signal   what the image holds
   * @param paper    how bright white is there, `Screen.paperLight` */
  def draw(list: VulkanCommandList, pass: VulkanRenderPass, x: Int, y: Int, width: Int, height: Int, display: Int = 0, displays: Int = 1,
           signal: VulkanSignal = VulkanSignal.Srgb8, paper: Double = 1): Unit = {
    val made = this.made
    if (made == null || !isAnyOn(display, displays)) return
    signal.requireIn(pass.targets, "text")
    list.render(pass, x, y, width, height) { render =>
      render.bind(made.program.pipeline(ScreenText.state, pass.targets))
      var i = 0
      while (i < lines.size) {
        if (isOn(i, display, displays)) draw(list, render, made, i, width, height, signal, paper)
        i += 1
      }
    }
  }

  override def close(): Unit = scope.close()

  /** @return the width of the line */
  private def addLetters(text: CharSequence): Double = {
    var width = 0.0
    var before = -1
    var i = 0
    while (i < text.length) {
      val code = Character.codePointAt(text, i)
      val letter = font.indexOf(code)
      if (letter == 0) tellOfLetter(code)
      if (before >= 0) width += font.kerning(before, letter)
      letters += TextLetter(letter, width)
      width += font.advance(letter)
      before = letter
      i += Character.charCount(code)
    }
    width
  }

  private def draw(list: VulkanCommandList, render: VulkanRenderCommands, made: ScreenText.Made, index: Int, width: Int, height: Int, signal: VulkanSignal, paper: Double): Unit = {
    // read at once: a line that lived through the calls below would be an object in each frame
    val line = lines(index)
    val (first, count, wide, x, y) = (line.first.toInt, line.count.toInt, line.width, line.x, line.y)
    val (asked, color, edge, align) = (line.size * height, line.rgba.toInt, line.edge.toInt, line.align)
    if (count == 0) return

    val size = if (wide * asked > width) width / wide else asked
    if (size < asked) tellOfWidth(index, size / height)
    val long = wide * size
    val left = Math.max(Math.min(x * width - long * 0.5 * align, width - long), 0)
    val ground = Math.max(Math.min(y * height + 0.5 * font.capitals * size, height - font.under * size), font.capitals * size)
    val scale = size / LetterField.size
    val sheet = made.sheet
    val written = list.write(count) { i =>
      val letter = letters(first + i)
      val at = letter.index.toInt
      GpuLetter(
        x = (left + (letter.x + font.startOf(at)) * size + sheet.left(at) * scale).toFloat,
        y = (ground + sheet.top(at) * scale).toFloat,
        corner = sheet.x(at) | sheet.y(at) << 16,
        size = sheet.width(at) | sheet.height(at) << 16)
    }
    render.push(TextPush(written, width.toFloat, height.toFloat, scale.toFloat, color, edge, made.texture, linear, signal.ordinal, paper.toFloat))
    render.draw(vertices = 6 * count)
  }

  private def isAnyOn(display: Int, displays: Int): Boolean = {
    var i = 0
    while (i < lines.size && !isOn(i, display, displays)) i += 1
    i < lines.size
  }

  private def isOn(line: Int, display: Int, displays: Int): Boolean = {
    val asked = lines(line).display.toInt
    if (asked >= displays) throw new IllegalArgumentException(s"text `${textOf(line)}` is for display $asked, and there are $displays, from 0")
    display == (if (asked == ScreenText.middle) displays / 2 else asked)
  }

  private def tellOfWidth(line: Int, size: Double): Unit = if (!hasToldOfWidth) {
    hasToldOfWidth = true
    tell(f"text `${textOf(line)}` of the size ${lines(line).size}%.3f is wider than its display and is drawn smaller, ${size}%.3f, to be whole; so are others from here on")
  }

  private def tellOfLetter(code: Int): Unit = if (!hasToldOfLetter) {
    hasToldOfLetter = true
    tell(f"text: the font has no letter `${Character.toString(code)}`, U+$code%04X, a box stands for it: another font, or its `letters`; so for others from here on")
  }

  private def textOf(index: Int): String = {
    val line = lines(index)
    val codes = for (i <- 0 until line.count.toInt) yield font.codeAt(letters(line.first.toInt + i).index.toInt)
    codes.map(code => if (code < 0) "□" else Character.toString(code)).mkString
  }
}


object ScreenText {
  /** the display in the middle; of an even number of them the one to the right of it */
  inline val middle = -1

  private val dark: LineColor = LineColor.black.withOpacity(0.7)

  private val state = VulkanPipelineState(VulkanCull.None, VulkanCompare.Always, depthWrite = false, blend = VulkanBlend.Alpha)

  private final class Made(val program: VulkanProgram, val sheet: LetterSheet, val texture: GpuTexture)
}

/** @param width of it, for a size of 1 */
private final case class TextLine(first: Double, count: Double, width: Double, x: Double, y: Double, size: Double, rgba: Double, edge: Double, align: Double,
                                  display: Double) derives FlatDoubleSerializer

/** @param x where it begins in its line, for a size of 1 */
private final case class TextLetter(index: Double, x: Double) derives FlatDoubleSerializer
