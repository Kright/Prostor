package me.kright.prostor.glsl

import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq

/** A text of a program that stands in place of the [[GlslPiece]] of that name, in every shader. It has what the lines `// gives:` at the head of
 * that piece say; the structures and the pieces that one uses are before it still.
 *
 * @param file what errors call it, `shaders/lit.glsl:3: error: …` */
final class GlslReplacement(val name: String, val text: String, val file: String) {
  /** errors call it `own lit:3` */
  def this(name: String, text: String) = this(name, text, s"own $name")

  require(!file.exists(c => c == '"' || c == '\n' || c == '\\'), s"a compiler cannot call a text $file in its errors")

  override def toString: String = s"$file for `$name`"
}


object GlslReplacement {
  given CanEqual[GlslReplacement | Null, Null] = CanEqual.derived

  /** throws if two stand for one name */
  def requireOneForName(replacements: ArraySeq[GlslReplacement]): Unit = for (same <- replacements.groupBy(_.name).values if same.size > 1) {
    throw new IllegalArgumentException(s"`${same(0).name}` is replaced by ${same.map(_.file).mkString(" and by ")}: only one can stand in its place")
  }

  /** reads it now */
  def read(name: String, file: Path): GlslReplacement =
    new GlslReplacement(name, Files.readString(file), file.toString.replace('\\', '/').replace('"', '\''))
}
