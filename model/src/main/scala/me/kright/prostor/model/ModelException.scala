package me.kright.prostor.model

/**
 * A file or a model that is refused, by a reader or by the import.
 *
 * @param place within the file, empty when the problem is of the whole: "node 12 'wheel_fl' / mesh 3"
 */
final class ModelException(val file: String, val place: String, val problem: String, cause: Throwable | Null = null)
  extends RuntimeException(Iterator(file, place, problem).filter(_.nonEmpty).mkString(": "), cause)
