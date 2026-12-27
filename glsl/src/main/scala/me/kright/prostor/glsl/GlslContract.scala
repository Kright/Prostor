package me.kright.prostor.glsl

import scala.collection.immutable.ArraySeq
import scala.util.matching.Regex

/** What a piece gives to others, as its text says: [[GlslPiece.gives]]. */
private[glsl] object GlslContract {
  private val line = """(?m)^// gives: (.+)$""".r
  private val comment = """(?s)//[^\n]*|/\*.*?\*/""".r
  private val function = """(\w+) (\w+)\((.*)\)""".r
  private val qualifiers = Set("const", "in", "out", "inout", "highp", "mediump", "lowp")

  def of(text: String): ArraySeq[String] = line.findAllMatchIn(text).flatMap(_.group(1).nn.split("; ")).to(ArraySeq)

  /** Which of `declarations` a text has not. It is read by its look alone, so it explains an error of the compiler and is no reason for one: a function
   * may come out of a macro. */
  def missing(declarations: ArraySeq[String], text: String): ArraySeq[String] = {
    val code = comment.replaceAllIn(text, " ")
    declarations.filterNot {
      case function(result, name, parameters) =>
        s"\\b$result\\s+$name\\s*\\(([^)]*)\\)".r.findAllMatchIn(code).exists(found => typesOf(found.group(1).nn) == typesOf(parameters.nn))
      case other => s"\\b${Regex.quote(other.split("\\W+").last)}\\b".r.findFirstIn(code).nonEmpty
    }
  }

  private def typesOf(parameters: String): ArraySeq[String] =
    parameters.split(",").to(ArraySeq).flatMap(_.trim.split("\\s+").find(word => word.nonEmpty && word != "void" && !qualifiers(word)))
}
