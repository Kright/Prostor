package me.kright.prostor.vulkan

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** What a loop pays for the end of 1000 mapped buffers beside threads that make and close arenas, as those that prepare meshes do. */
object ClosingBenchmark {
  private val count = 1000

  def main(args: Array[String]): Unit = {
    val lent = Arena.global().allocate(64, 16)
    println(s"$count closes, ms: all, the longest")
    for (threads <- Seq(0, 8, 24, 48); isGuarded <- Seq(true, false)) {
      beside(threads) {
        for (isWarm <- Seq(false, true)) {
          var longest = 0L
          val begun = System.nanoTime()
          for (_ <- 0 until count) {
            val memory = new MappedMemory(lent.address, 64, isGuarded)
            val from = System.nanoTime()
            memory.close()
            longest = Math.max(longest, System.nanoTime() - from)
          }
          val all = System.nanoTime() - begun
          if (isWarm) println(f"$threads%3d threads, ${if (isGuarded) "a shared arena each" else "none          "}: ${all / 1e6}%9.2f ${longest / 1e6}%8.3f")
        }
      }
    }
  }

  private def beside(threads: Int)(body: => Unit): Unit = {
    @volatile var isOver = false
    val others = ArraySeq.fill(threads)(Thread.ofPlatform().daemon().start { () =>
      while (!isOver) {
        val arena = Arena.ofShared()
        val numbers = arena.allocate(1 << 16, 16)
        for (_ <- 0 until 20) numbers.fill(1)
        arena.close()
      }
    })
    Thread.sleep(200)
    try body finally {
      isOver = true
      others.foreach(_.join())
    }
  }
}
