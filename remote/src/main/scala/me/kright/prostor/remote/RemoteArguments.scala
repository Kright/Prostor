package me.kright.prostor.remote

import scala.collection.immutable.ArraySeq

/** What a question tells a [[RemoteTool]]. Each refusal is an `IllegalArgumentException` whose text goes to who asks. */
final class RemoteArguments private[remote](tool: String, known: ArraySeq[RemoteParameter[?]], values: Json) {
  values match {
    case Json.Fields(fields) => fields.map(_._1).find(name => !known.exists(_.name == name)).foreach { name =>
      throw new IllegalArgumentException(s"$tool: it has no `$name`; ${if (known.isEmpty) "it takes nothing" else s"it takes ${known.map(_.name).mkString(", ")}"}")
    }
    case _ => throw new IllegalArgumentException(s"$tool: its arguments are an object of JSON, not $values")
  }
  for (parameter <- known if parameter.isRequired) apply(parameter)

  /** of one that is required */
  def apply[T](parameter: RemoteParameter[T]): T =
    get(parameter).getOrElse(throw new IllegalArgumentException(s"$tool: it needs `${parameter.name}`, ${parameter.wanted}: ${parameter.about}"))

  /** None if it is not told */
  def get[T](parameter: RemoteParameter[T]): Option[T] = {
    val value = values.get(parameter.name)
    if (value == null || value == Json.Empty) None
    else Some(parameter.read(value).getOrElse(throw new IllegalArgumentException(s"$tool: `${parameter.name}` is ${parameter.wanted}, not $value")))
  }
}
