package me.kright.prostor.vulkan

import scala.collection.immutable.ArraySeq

/** Threads that make and close instances of their own: the trap of the README, for a try with a newer loader. The argument is how many
 * threads. It prints `alive`, or the JVM dies in libvulkan; beside a card of NVIDIA [[VulkanDriverKeeper]] prevents it. */
object LoaderThreads {
  private val rounds = 50

  def main(args: Array[String]): Unit = {
    val threads = ArraySeq.fill(args(0).toInt)(Thread.ofPlatform().start { () =>
      for (_ <- 0 until rounds) new VulkanInstance("loader", VulkanValidation.Off).close()
    })
    threads.foreach(_.join())
    println("alive")
  }
}
