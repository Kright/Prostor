package me.kright.prostor.view

/** The numbers of a case class as lines of a file, `gamma = 1.2`, and back. What a file does not name is as it is by default, and names that are unknown
 * are passed over: it may be of another version.
 *
 * @param what is told of a value that is none */
private[prostor] final class SavedFields private(values: Map[String, String], what: String, prefix: String) {
  def this(text: String, what: String) =
    this(text.linesIterator.map(_.split("=", 2)).collect { case Array(name, value) => (name.trim, value.trim) }.toMap, what, prefix = "")

  /** all there are, known or not */
  def names: Iterable[String] = values.keys.filter(_.startsWith(prefix)).map(_.drop(prefix.length))

  /** those whose names begin so, by the rest of the name */
  def under(prefix: String): SavedFields = new SavedFields(values, what, this.prefix + prefix)

  def read[T](name: String, default: T)(parse: String => Option[T]): T = values.get(prefix + name).fold(default) { value =>
    parse(value).getOrElse(throw new IllegalArgumentException(s"$what: $prefix$name = $value"))
  }
}


private[prostor] object SavedFields {
  /** the value of a field that is null */
  inline val none = "none"

  /** @param without fields that are no numbers */
  def textOf(fields: Product, without: String*): String = fields.productElementNames.zip(fields.productIterator).collect {
    case (name, value) if !without.contains(name) => s"$name = ${Option(value).getOrElse(none)}\n"
  }.mkString
}
