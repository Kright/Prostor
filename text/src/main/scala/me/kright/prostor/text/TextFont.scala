package me.kright.prostor.text

import me.kright.prostor.natives.LwjglNatives
import org.lwjgl.stb.STBTTFontinfo
import org.lwjgl.stb.STBTruetype.*

import java.lang.foreign.{Arena, MemorySegment, ValueLayout}
import java.lang.ref.Reference
import java.nio.ByteBuffer
import java.nio.file.{Files, Path}
import java.util.Arrays
import scala.collection.immutable.ArraySeq

/** The letters of a TrueType file and how they stand in a line. Lengths are shares of the size of a text. Any thread.
 *
 * @param file    all of a `.ttf`, of its usual weight if it has several
 * @param letters those that can be drawn, in any order; which of them the file lacks is told when one is drawn */
final class TextFont(file: Array[Byte], letters: String = TextFont.usual) {
  LwjglNatives.load("lwjgl-stb", classOf[STBTTFontinfo])

  // stb reads it as long as it reads letters
  private val bytes: ByteBuffer = {
    val copied = Arena.ofAuto().allocate(file.length)
    MemorySegment.copy(file, 0, copied, ValueLayout.JAVA_BYTE, 0, file.length)
    copied.asByteBuffer
  }
  private val font = STBTTFontinfo.create()
  if (!stbtt_InitFont(font, bytes)) throw new IllegalArgumentException(s"a font of ${file.length} bytes is not one that stb_truetype reads: it takes .ttf, and .otf without colours")

  private val scale = stbtt_ScaleForMappingEmToPixels(font, 1f)

  /** by the alphabet; the first is the box in place of a letter that is not there */
  private val codes: Array[Int] = TextFont.noLetter +: letters.codePoints.distinct.sorted.toArray.nn.filter(stbtt_FindGlyphIndex(font, _) != 0)
  private val glyphs: Array[Int] = codes.map(code => if (code == TextFont.noLetter) 0 else stbtt_FindGlyphIndex(font, code))
  private val advances: Array[Double] = glyphs.map(widthOf)

  // else a clock trembles
  private val widthOfDigit = advances.indices.filter(isDigit).map(advances(_)).maxOption.getOrElse(0.0)

  /** of a capital letter */
  val capitals: Double = {
    val (left, bottom, right, top) = (new Array[Int](1), new Array[Int](1), new Array[Int](1), new Array[Int](1))
    if (stbtt_GetCodepointBox(font, 'H', left, bottom, right, top)) scale * top(0) else 0.7
  }

  /** how far a letter goes under the line it stands on */
  val under: Double = {
    val (ascent, descent, gap) = (new Array[Int](1), new Array[Int](1), new Array[Int](1))
    stbtt_GetFontVMetrics(font, ascent, descent, gap)
    -scale * descent(0)
  }

  /** letters and the box */
  def letterCount: Int = codes.length

  private[text] def indexOf(code: Int): Int = Math.max(Arrays.binarySearch(codes, code), 0)

  private[text] def codeAt(index: Int): Int = codes(index)

  private[text] def advance(index: Int): Double = if (isDigit(index)) widthOfDigit else advances(index)

  /** a narrow digit stands in the middle of its place */
  private[text] def startOf(index: Int): Double = if (isDigit(index)) (widthOfDigit - advances(index)) / 2 else 0

  /** what the second of two letters is moved by; digits stand where they stand */
  private[text] def kerning(before: Int, after: Int): Double = if (isDigit(before) || isDigit(after)) 0 else {
    val moved = scale * stbtt_GetGlyphKernAdvance(font, glyphs(before), glyphs(after))
    Reference.reachabilityFence(bytes)
    moved
  }

  /** how far each point near a letter is from its edge; of a space it has no texels */
  private[text] def fieldOf(index: Int): LetterField = {
    val (width, height, left, top) = (new Array[Int](1), new Array[Int](1), new Array[Int](1), new Array[Int](1))
    val field = stbtt_GetGlyphSDF(font, scale * LetterField.size, glyphs(index), LetterField.reach, LetterField.edge.toByte, LetterField.steps.toFloat, width, height, left, top)
    Reference.reachabilityFence(bytes)
    if (field == null) LetterField(0, 0, 0, 0, Array.emptyByteArray) else {
      val copied = new Array[Byte](width(0) * height(0))
      field.get(copied)
      stbtt_FreeSDF(field.rewind())
      LetterField(width(0), height(0), left(0), top(0), copied)
    }
  }

  private def isDigit(index: Int): Boolean = codes(index) >= '0' && codes(index) <= '9'

  private def widthOf(glyph: Int): Double = {
    val (advance, left) = (new Array[Int](1), new Array[Int](1))
    stbtt_GetGlyphHMetrics(font, glyph, advance, left)
    scale * advance(0)
  }
}


object TextFont {
  private inline val noLetter = -1

  /** Of Latin those of Europe, of Cyrillic those of Belarusian, Bulgarian, Kazakh, Macedonian, Russian, Serbian, Tatar and Ukrainian, and signs: all that [[inter]] has. */
  val usual: String = {
    val ranges = ArraySeq(0x20 to 0x7e, 0xa0 to 0xac, 0xae to 0x148, 0x14a to 0x17f, 0x400 to 0x45f)
    ranges.flatten.map(_.toChar).mkString + "ҐґҒғҖҗҚқҢңҮүҰұҲҳҺһӘәӨө" + "‐‑‒–—‘’‚“”„†•…‰′″‹›€₴₸₽№™←↑→↓−≈≠≤≥■▲▶▼◀●★✓"
  }

  /** Inter Medium, which comes with the module */
  def inter(): TextFont = {
    val stream = classOf[TextFont].getResourceAsStream("Inter-Medium.ttf").nn
    new TextFont(try stream.readAllBytes().nn finally stream.close())
  }

  def of(file: Path, letters: String = usual): TextFont = new TextFont(Files.readAllBytes(file).nn, letters)
}
