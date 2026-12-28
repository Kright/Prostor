package me.kright.prostor.voices

import me.kright.prostor.sound.Directivity

import scala.collection.immutable.ArraySeq
import scala.compiletime.{constValueTuple, summonAll}
import scala.deriving.Mirror

/** The numbers of a value that says how something sounds, by names as `exhaust.silencer` or `exhaust.rings.0.hertz`: for sliders, a file, a line of commands. A class of yours has them by `derives SoundNumbers`. */
trait SoundNumbers[T] {
  /** in the order they are declared; the name of a number itself is empty */
  def of(sound: T): ArraySeq[SoundNumber]

  /** @return the same with another number, or null if there is none of that name */
  def changed(sound: T, name: String, value: Double): T | Null

  extension (sound: T) {
    def numbers: ArraySeq[SoundNumber] = of(sound)

    /** a number that cannot be is refused by an `IllegalArgumentException`, and so is a name that is not there */
    def withNumber(name: String, value: Double): T = {
      val made = changed(sound, name, value)
      if (made == null) throw new IllegalArgumentException(s"there is no number $name; there are ${of(sound).map(_.name).mkString(", ")}")
      made.asInstanceOf[T]
    }

    /** a line for each, `exhaust.silencer = 2200.0` */
    def text: String = of(sound).map(number => s"${number.name} = ${number.value}\n").mkString

    /** by lines as those of [[text]], a part of them or all; how many rings and cylinders there are they cannot change */
    def changedBy(lines: String): T = lines.linesIterator.map(_.trim).filter(_.nonEmpty).foldLeft(sound) { (now, line) =>
      line.split("=", 2) match {
        case Array(name, value) if value.trim.toDoubleOption.nonEmpty => now.withNumber(name.trim, value.trim.toDouble)
        case _ => throw new IllegalArgumentException(s"a line as `exhaust.silencer = 2200`, not `$line`")
      }
    }
  }
}


object SoundNumbers {
  given number: SoundNumbers[Double] {
    def of(sound: Double): ArraySeq[SoundNumber] = ArraySeq(SoundNumber("", sound))

    def changed(sound: Double, name: String, value: Double): Double | Null = if (name.isEmpty) value else null
  }

  given sequence: [T] => (parts: SoundNumbers[T]) => SoundNumbers[ArraySeq[T]] {
    def of(sound: ArraySeq[T]): ArraySeq[SoundNumber] = sound.zipWithIndex.flatMap((part, i) => within(i.toString, parts.of(part)))

    def changed(sound: ArraySeq[T], name: String, value: Double): ArraySeq[T] | Null = {
      val (first, rest) = split(name)
      val i = first.toIntOption.getOrElse(-1)
      if (!sound.indices.contains(i)) return null

      val made = parts.changed(sound(i), rest, value)
      if (made == null) null else sound.updated(i, made.asInstanceOf[T])
    }
  }

  given sides: SoundNumbers[Directivity] = derived

  inline def derived[T <: Product](using mirror: Mirror.ProductOf[T]): SoundNumbers[T] = {
    lazy val parts = summonAll[Tuple.Map[mirror.MirroredElemTypes, SoundNumbers]].toArray.map(_.asInstanceOf[SoundNumbers[Any]])
    ofFields(constValueTuple[mirror.MirroredElemLabels].toArray.map(_.toString), () => parts, mirror)
  }

  private def ofFields[T <: Product](names: Array[String], parts: () => Array[SoundNumbers[Any]], mirror: Mirror.ProductOf[T]): SoundNumbers[T] = new SoundNumbers[T] {
    def of(sound: T): ArraySeq[SoundNumber] = names.indices.to(ArraySeq).flatMap(i => within(names(i), parts()(i).of(sound.productElement(i))))

    def changed(sound: T, name: String, value: Double): T | Null = {
      val (first, rest) = split(name)
      val i = names.indexOf(first)
      if (i < 0) return null

      val made = parts()(i).changed(sound.productElement(i), rest, value)
      if (made == null) null else mirror.fromProduct(Tuple.fromArray(sound.productIterator.toArray.updated(i, made)))
    }
  }

  private def within(name: String, numbers: ArraySeq[SoundNumber]): ArraySeq[SoundNumber] =
    numbers.map(number => SoundNumber(if (number.name.isEmpty) name else s"$name.${number.name}", number.value))

  private def split(name: String): (String, String) = name.indexOf('.') match {
    case -1 => (name, "")
    case at => (name.take(at), name.drop(at + 1))
  }
}
