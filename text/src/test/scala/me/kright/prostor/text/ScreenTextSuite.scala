package me.kright.prostor.text

import me.kright.prostor.view.LineColor
import me.kright.prostor.text.TextTestScreen.{isLit, lit}
import me.kright.prostor.vulkan.*
import org.lwjgl.stb.STBTTFontinfo
import org.lwjgl.stb.STBTruetype.*

import java.nio.ByteBuffer
import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.util.Using

class ScreenTextSuite extends VulkanGlslSuite {
  private val none = LineColor.black.withOpacity(0)

  /** the exact coverage of a line of capitals and digits alone, whose middle is that of the screen, by the rasteriser of stb; no pair of them may be kerned */
  private def covered(text: String, width: Int, height: Int, size: Double): Array[Int] = {
    val file = classOf[TextFont].getResourceAsStream("Inter-Medium.ttf").nn.readAllBytes().nn
    val bytes = ByteBuffer.allocateDirect(file.length).put(file).flip()
    val font = STBTTFontinfo.create()
    assert(stbtt_InitFont(font, bytes))
    val scale = stbtt_ScaleForMappingEmToPixels(font, size.toFloat)
    val (a, b, c, d) = (new Array[Int](1), new Array[Int](1), new Array[Int](1), new Array[Int](1))

    def advance(letter: Char): Double = {
      stbtt_GetCodepointHMetrics(font, letter, a, b)
      a(0) * scale
    }

    stbtt_GetCodepointBox(font, 'H', a, b, c, d)
    val ground = height / 2.0 + d(0) * scale / 2
    var at = width / 2.0 - text.map(advance).sum / 2
    val seen = new Array[Int](width * height)
    for (letter <- text) {
      val (left, under) = (Math.floor(at), Math.floor(ground))
      val bitmap = stbtt_GetCodepointBitmapSubpixel(font, scale, scale, (at - left).toFloat, (ground - under).toFloat, letter, a, b, c, d)
      if (bitmap != null) {
        for (y <- 0 until b(0); x <- 0 until a(0)) {
          val place = (under.toInt + d(0) + y) * width + left.toInt + c(0) + x
          seen(place) = Math.max(seen(place), bitmap.get(y * a(0) + x) & 0xff)
        }
        stbtt_FreeBitmap(bitmap)
      }
      at += advance(letter)
    }
    seen
  }

  deviceTest("letters of 20 to 180 pixels cover what those of the exact outline do, and stand where they do") {
    for ((size, most) <- Seq((20, 0.02), (30, 0.01), (60, 0.01), (180, 0.01))) {
      val (width, height) = (size * 6, size * 2)
      Using.resource(new TextTestScreen(width, height)) { screen =>
        val seen = screen.shown()(_.line("HЖЩ&Я", size = size.toDouble / height, edge = none)).save(s"letters $size")
        val expected = covered("HЖЩ&Я", width, height, size)
        val errors = seen.all.map((x, y) => Math.abs(seen.rgba(x, y)(0) - expected(y * width + x))).toSeq
        val inside = expected.count(_ > 0)
        info(f"$size pixels: rms ${Math.sqrt(errors.map(e => e * e).sum.toDouble / inside)}%.1f of 255, ${100.0 * errors.count(_ > 64) / inside}%.2f %% off by over 64")
        assert(errors.count(_ > 64) < most * inside)
        assert(Math.abs(seen.all.map((x, y) => seen.rgba(x, y)(0)).sum.toDouble / expected.sum - 1) < 0.02)
      }
    }
  }

  deviceTest("a line begins, stands in the middle or ends at its x, and its capitals are around its y") {
    Using.resource(new TextTestScreen(400, 200)) { screen =>
      def placeOf(align: TextAlign): (left: Int, right: Int, top: Int, bottom: Int) = screen.shown()(_.line("HHH", x = 0.5, y = 0.25, size = 0.2, align = align, edge = none)).lit

      val (left, middle, right) = (placeOf(TextAlign.Left), placeOf(TextAlign.Middle), placeOf(TextAlign.Right))
      assert(Math.abs(left.left - 200) < 6 && Math.abs(right.right - 200) < 6 && Math.abs(middle.left + middle.right - 399) <= 1)
      for (place <- Seq(left, middle, right)) assert(Math.abs(place.top + place.bottom - 99) <= 1 && Math.abs(place.bottom - place.top + 1 - 0.73 * 40) < 1.5)
    }
  }

  deviceTest("a line longer than its display is drawn smaller and whole, which is told once; one at an edge is moved in") {
    Using.resource(new TextTestScreen(300, 100)) { screen =>
      val long = screen.shown()(_.line("H" + "o" * 40 + "H", size = 0.3, edge = none)).lit
      assert(long.left < 8 && long.right > 291 && long.bottom - long.top < 12)
      assert(screen.told.size == 1 && screen.told(0).contains("Hooo") && screen.told(0).contains("0.300"))
      screen.shown()(_.line("o" * 80, size = 0.3))
      assert(screen.told.size == 1)

      for ((x, y) <- Seq((0.0, 0.0), (1.0, 1.0), (-3.0, 7.0))) {
        val whole = screen.shown()(_.line("Hg", size = 0.3, edge = none)).lit
        val moved = screen.shown()(_.line("Hg", x, y, size = 0.3, edge = none)).lit
        assert(Math.abs(moved.right - moved.left - whole.right + whole.left) <= 1 && Math.abs(moved.bottom - moved.top - whole.bottom + whole.top) <= 1)
      }
    }
  }

  deviceTest("a line is on the display in the middle, or on the one it is for, and never on two") {
    Using.resource(new TextTestScreen(120, 100, displays = 3)) { screen =>
      def seenOn(lines: ScreenText => Unit): Seq[Int] = {
        val seen = screen.shown()(lines)
        (0 until 3).filter(i => seen.all.exists((x, y) => x / 120 == i && isLit(seen)(x, y)))
      }

      assert(seenOn(_.line("wide " * 6)) == Seq(1))
      for (i <- 0 until 3; x <- Seq(0.0, 1.0)) assert(seenOn(_.line("Hello", x = x, size = 0.4, display = i)) == Seq(i))
      assert(seenOn(_ => ()).isEmpty && seenOn(_.line("  ")).isEmpty && seenOn(_.line("")).isEmpty)
      assert(intercept[IllegalArgumentException](seenOn(_.line("Hello", display = 3))).getMessage.nn.contains("`Hello` is for display 3, and there are 3"))
    }
  }

  deviceTest("a clock does not tremble: digits are of one width") {
    Using.resource(new TextTestScreen(300, 100)) { screen =>
      def shown(clock: String): VulkanTestPixels = screen.shown()(_.line(clock, size = 0.5, align = TextAlign.Left, edge = none))

      val (one, zero) = (shown("1:11"), shown("0:11"))
      assert(one.all.filter((x, _) => x >= 185).forall((x, y) => one.isSame(zero, x, y)) && !one.all.forall((x, y) => one.isSame(zero, x, y)))
      val font = TextFont.inter()
      def widthOf(text: String): Double = text.map(letter => font.advance(font.indexOf(letter))).sum
      assert(Set("1:11", "0:00", "7:47").map(widthOf).size == 1 && widthOf("i") < 0.5 * widthOf("m"))
      assert(screen.shown()(_.line("1", size = 0.5, x = 0.5, edge = none)).lit.left > screen.shown()(_.line("0", size = 0.5, x = 0.5, edge = none)).lit.left)
    }
  }

  test("pairs of letters are drawn together, in Cyrillic too, and digits are not") {
    val font = TextFont.inter()
    def kerning(pair: String): Double = font.kerning(font.indexOf(pair(0)), font.indexOf(pair(1)))
    for (pair <- Seq("AV", "To", "Га", "Ту")) assert(kerning(pair) < -0.05, pair)
    for (pair <- Seq("HH", "74", "7.", "ПН")) assert(kerning(pair) == 0, pair)
  }

  test("the font of the module has all usual letters; another file is read by its path, and what is no font is refused") {
    val font = TextFont.inter()
    assert(TextFont.usual.forall(font.indexOf(_) > 0) && font.letterCount == TextFont.usual.length + 1)
    val file = Files.write(Files.createTempFile("prostor", ".ttf"), classOf[TextFont].getResourceAsStream("Inter-Medium.ttf").nn.readAllBytes())
    try assert(TextFont.of(file, "aΩa").letterCount == 2) finally Files.delete(file)
    assert(intercept[IllegalArgumentException](new TextFont(new Array[Byte](1000))).getMessage.nn.contains("1000 bytes"))
  }

  deviceTest("a letter that the font does not have is a box, and is told of once by its name") {
    Using.resource(new TextTestScreen(200, 100)) { screen =>
      val box = screen.shown()(_.line("\uD83D\uDE00", size = 0.5)).lit
      assert(box.bottom - box.top > 20 && screen.told.toSeq.map(_.contains("U+1F600")) == Seq(true))
      screen.shown()(_.line("Ω"))
      assert(screen.told.size == 1)
    }
  }

  deviceTest("a rim keeps white letters apart from a white picture, and the colour of a line is that of a page") {
    Using.resource(new TextTestScreen(200, 100)) { screen =>
      val orange = screen.shown()(_.line("■", size = 0.8, color = LineColor(1, 0.5, 0), edge = none))
      assert(orange.rgba(100, 50) == Seq(255, 128, 0, 255))
      val rimmed = screen.shown()(_.line("I", size = 0.8, color = LineColor.black, edge = LineColor.white))
      val plain = screen.shown()(_.line("I", size = 0.8, color = LineColor.black, edge = none))
      assert(rimmed.rgba(100, 50).take(3) == Seq(0, 0, 0) && rimmed.lit.left < 97 && !plain.all.exists((x, y) => isLit(plain)(x, y)))
    }
  }

  deviceTest("a line that fades takes its rim with it, and the rim is not seen through the letters") {
    Using.resource(new TextTestScreen(200, 100)) { screen =>
      def seen(opacity: Double): VulkanTestPixels = screen.shown()(_.line("■", size = 0.8, color = LineColor(1, 0, 0).withOpacity(opacity), edge = LineColor(0, 1, 0)))

      val (whole, half, none) = (seen(1), seen(0.5), seen(0))
      assert(half.rgba(100, 50).take(3) == Seq(128, 0, 0) && none.all.forall((x, y) => none.rgba(x, y).take(3) == Seq(0, 0, 0)))
      val rim = whole.all.filter((x, y) => whole.rgba(x, y)(1) > 100 && whole.rgba(x, y)(0) == 0).toSeq
      assert(rim.nonEmpty && rim.forall((x, y) => Math.abs(whole.rgba(x, y)(1) - 2 * half.rgba(x, y)(1)) <= 2))
    }
  }

  deviceTest("white is the paper on a screen of HDR; a pass that does not hold the signal is refused") {
    Using.resource(new TextTestScreen(100, 100, format = VulkanFormat.Rgb10A2)) { screen =>
      val seen = screen.shown(VulkanSignal.Hdr10, paper = 200)(_.line("■", size = 0.8, edge = none))
      val bits = Integer.reverseBytes(java.nio.ByteBuffer.wrap(seen.bytes).getInt((50 * 100 + 50) * 4))
      val power = Math.pow(200 / 10000.0, 2610.0 / 16384)
      val expected = 1023 * Math.pow((3424.0 / 4096 + 2413.0 / 128 * power) / (1 + 2392.0 / 128 * power), 2523.0 / 32)
      for (shift <- Seq(0, 10, 20)) assert(Math.abs((bits >> shift & 1023) - expected) <= 2)
      assert(intercept[IllegalArgumentException](screen.shown(VulkanSignal.ScRgb)(_.line("I"))).getMessage.nn.contains("ScRgb"))
    }
  }

  deviceTest("what is no place and no size is refused with the text") {
    Using.resource(new TextTestScreen(100, 100)) { screen =>
      for (wrong <- Seq[ScreenText => Unit](_.line("a", size = 0), _.line("a", x = Double.NaN), _.line("a", y = Double.PositiveInfinity), _.line("a", display = -2))) {
        assert(intercept[IllegalArgumentException](wrong(screen.text)).getMessage.nn.contains("text `a`"))
      }
    }
  }

  deviceTest("a second `prepare` keeps the letters and the picture of them") {
    Using.resource(new TextTestScreen(200, 60)) { screen =>
      def letters: Seq[VulkanResource] = device.lifetimes.live.filter(_.label == "text/letters")

      val before = letters
      val first = screen.shown()(_.line("before", size = 0.5)).bytes
      screen.text.prepare(ArraySeq(VulkanTargetFormats(ArraySeq(VulkanFormat.Rgba16Float))))
      assert(before.size == 1 && letters.sameElements(before) && screen.shown()(_.line("before", size = 0.5)).bytes.sameElements(first))
    }
  }

  test("the licence of the font lies beside it") {
    val licence = new String(classOf[TextFont].getResourceAsStream("Inter-LICENSE.txt").nn.readAllBytes())
    assert(licence.contains("SIL OPEN FONT LICENSE Version 1.1") && licence.contains("The Inter Project Authors"))
  }
}
