package me.kright.prostor.bench

import java.nio.file.Path
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer

/** What `tools/bench` gives: options with a value, flags, and names of scenes. */
final class BenchOptions(words: Seq[String]) {
  private val values = mutable.HashMap[String, String]()
  private val flags = mutable.HashSet[String]()
  private val names = ArrayBuffer[String]()

  locally {
    var i = 0
    while (i < words.length) {
      val word = words(i)
      if (BenchOptions.withValue.contains(word)) {
        if (i + 1 == words.length) throw new IllegalArgumentException(s"$word has no value")
        values(word) = words(i + 1)
        i += 1
      } else if (BenchOptions.flags.contains(word)) flags += word
      else if (word.startsWith("--")) throw new IllegalArgumentException(s"no option $word; there are ${(BenchOptions.withValue ++ BenchOptions.flags).toSeq.sorted.mkString(", ")}")
      else names += word
      i += 1
    }
  }

  def scenes: Seq[String] = names.toSeq

  def has(flag: String): Boolean = flags.contains(flag)

  def get(option: String): String | Null = values.getOrElse(option, null)

  def getOrElse(option: String, default: String): String = values.getOrElse(option, default)

  def apply(option: String): String = values.getOrElse(option, throw new IllegalArgumentException(s"no $option"))

  /** a part of the name of a device; empty for the first */
  def card: String = values.getOrElse("--card", "")

  /** where pictures and tables to look at go */
  def folder: Path = Path.of(values.getOrElse("--to", "target/bench"))
}


private object BenchOptions {
  private val withValue = Set("--tree", "--against", "--store", "--card", "--to", "--here", "--other", "--commit", "--pairs", "--folder", "--budget", "--radius", "--hz")
  private val flags = Set("--one-display", "--twice", "--png", "--settled", "--unheld", "--spoil", "--by-hand", "--meshlets")
}
