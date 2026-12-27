package me.kright.prostor.gltf

import me.kright.prostor.model.ModelException

import scala.collection.immutable.ArraySeq

/** Where in a file something is, `node 12 'wheel_fl' / mesh 3`: errors and notes begin with it. */
final case class GltfPlace(file: String, path: String = "") {
  def /(part: String): GltfPlace =
    copy(path = if (path.isEmpty) part else s"$path / $part")

  def refuse(problem: String, cause: Throwable | Null = null): Nothing =
    throw ModelException(file, path, problem, cause)

  def note(text: String): String =
    if (path.isEmpty) text else s"$path: $text"

  /** what the constructors of the model, the paths and the limit of bytes refuse, is refused with this place */
  inline def checked[T](inline action: T): T =
    try action
    catch case e: IllegalArgumentException => refuse(String.valueOf(e.getMessage).nn.stripPrefix("requirement failed: "), e)

  def element[T](all: ArraySeq[T], index: Int, kind: String): T = {
    if (index < 0 || index >= all.size) refuse(s"there is no $kind $index, the file has ${all.size}")
    all(index)
  }

  def finite(value: Double, what: String): Double =
    if (value.isFinite) value else refuse(s"$what is $value")

  def numbers(values: ArraySeq[Double], count: Int, what: String): ArraySeq[Double] = {
    if (values.size != count) refuse(s"$what has ${values.size} numbers, not $count")
    values.foreach(finite(_, what))
    values
  }
}

object GltfPlace {
  private inline val longestName = 80

  def label(kind: String, index: Int, name: Option[String]): String =
    name match {
      case Some(text) => s"$kind $index '${if (text.length > longestName) s"${text.take(longestName)}…" else text}'"
      case None => s"$kind $index"
    }
}
