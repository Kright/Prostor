package me.kright.prostor.glsl

/** A number that takes a few bits of an `Int` of a record. */
final case class PackedBits(name: String, shift: Int, count: Int) derives CanEqual {
  val largest: Int = (1 << count) - 1

  /** the bits of `number` in their place, to be joined with others by `|` */
  def apply(number: Int): Int = {
    if ((number & ~largest) != 0) throw new IllegalArgumentException(s"$name is $number, a record has room for 0 to $largest")
    number << shift
  }

  def of(word: Int): Int = (word >>> shift) & largest

  /** [[of]] in GLSL, an `int` */
  def glsl(word: String): String = s"int(bitfieldExtract(uint($word), $shift, $count))"
}
