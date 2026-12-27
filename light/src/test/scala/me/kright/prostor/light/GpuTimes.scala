package me.kright.prostor.light

import me.kright.prostor.vulkan.{VulkanCommandList, VulkanDevice}

import scala.collection.immutable.ArraySeq

/** Times of the GPU for benchmarks. */
object GpuTimes {
  private val rounds = 1000

  /** Medians in us, each in a list of its own, with the barriers before it and those that bring all to rest. Ways go in turn, so a clock that changes or other
   * programs disturb all alike. */
  def of(ways: ArraySeq[VulkanCommandList => Unit])(using device: VulkanDevice): ArraySeq[Double] = {
    val times = ArraySeq.fill(rounds)(ways.map { way =>
      val list = device.queue.record("bench") { list =>
        list.scope("measured") {
          way(list)
          list.compute("rest")(_ => ())
        }
      }
      device.queue.submit(list).await()
      device.queue.flush()
      list.record.gpuNsOf(0) / 1e3
    }).drop(rounds / 2)
    ways.indices.map(i => times.map(_(i)).sorted.apply(times.size / 2)).to(ArraySeq)
  }

  def print(ways: ArraySeq[(String, VulkanCommandList => Unit)])(using VulkanDevice): Unit = {
    for (((name, _), us) <- ways.zip(of(ways.map(_._2)))) println(f"  $name%-60s $us%8.1f")
  }
}
