package me.kright.prostor.model

import java.lang.foreign.{Arena, MemorySegment}
import java.lang.foreign.ValueLayout.{JAVA_CHAR, JAVA_LONG_UNALIGNED}

/** 16 bytes a vertex: the numbers of four bones and their shares, 16 bits each. The shares of a vertex are 1 together, exactly. */
final class BoneStream(val memory: MemorySegment) {
  val size: Int = StreamMemory.count(memory, BoneStream.stride)

  /** @param k 0 to 3
   *  @return the number of a bone; says nothing where its share is 0 */
  def bone(i: Int, k: Int): Int = memory.get(JAVA_CHAR, i.toLong * BoneStream.stride + 2 * k)

  def share(i: Int, k: Int): Double = steps(i, k) / BoneStream.whole.toDouble

  def set(i: Int, bone: Int): Unit = set(i, bone, 1, bone, 0)

  def set(i: Int, bone0: Int, share0: Double, bone1: Int, share1: Double): Unit = set(i, bone0, share0, bone1, share1, 0, 0, 0, 0)

  /** the shares are divided by their sum */
  def set(i: Int, bone0: Int, share0: Double, bone1: Int, share1: Double, bone2: Int, share2: Double, bone3: Int, share3: Double): Unit = {
    val sum = share0 + share1 + share2 + share3
    if (!(share0 >= 0 && share1 >= 0 && share2 >= 0 && share3 >= 0 && sum > 0 && sum < Double.PositiveInfinity)) {
      throw new IllegalArgumentException(s"vertex $i: $share0, $share1, $share2, $share3 are no shares of its bones")
    }
    // each is the difference of two rounded sums, so they are the whole together
    val until0 = Math.round(share0 / sum * BoneStream.whole).toInt
    val until1 = Math.round((share0 + share1) / sum * BoneStream.whole).toInt
    val until2 = Math.round((share0 + share1 + share2) / sum * BoneStream.whole).toInt
    setOne(i, 0, bone0, until0)
    setOne(i, 1, bone1, until1 - until0)
    setOne(i, 2, bone2, until2 - until1)
    setOne(i, 3, bone3, BoneStream.whole - until2)
  }

  private[model] def isWhole(i: Int): Boolean = steps(i, 0) + steps(i, 1) + steps(i, 2) + steps(i, 3) == BoneStream.whole

  /** all that is said of a vertex is equal */
  private[prostor] def areEqual(a: Int, b: Int): Boolean =
    memory.get(JAVA_LONG_UNALIGNED, a.toLong * BoneStream.stride) == memory.get(JAVA_LONG_UNALIGNED, b.toLong * BoneStream.stride) &&
      memory.get(JAVA_LONG_UNALIGNED, a.toLong * BoneStream.stride + 8) == memory.get(JAVA_LONG_UNALIGNED, b.toLong * BoneStream.stride + 8)

  private def steps(i: Int, k: Int): Int = memory.get(JAVA_CHAR, i.toLong * BoneStream.stride + 8 + 2 * k)

  /** a bone without a share is 0: equal vertices have equal bytes */
  private def setOne(i: Int, k: Int, bone: Int, steps: Int): Unit = {
    if (steps > 0 && (bone < 0 || bone >= BoneStream.mostBones)) {
      throw new IllegalArgumentException(s"vertex $i: there is no bone $bone, they are 0 to ${BoneStream.mostBones - 1}")
    }
    memory.set(JAVA_CHAR, i.toLong * BoneStream.stride + 2 * k, (if (steps > 0) bone else 0).toChar)
    memory.set(JAVA_CHAR, i.toLong * BoneStream.stride + 8 + 2 * k, steps.toChar)
  }
}

object BoneStream {
  given CanEqual[BoneStream | Null, Null] = CanEqual.derived

  inline val stride = 16
  inline val mostBones = 65536
  private inline val whole = 65535

  def allocate(count: Int)(using Arena): BoneStream = BoneStream(StreamMemory.allocate(count, stride))
}
