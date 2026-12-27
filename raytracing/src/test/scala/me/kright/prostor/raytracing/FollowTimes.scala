package me.kright.prostor.raytracing

import scala.collection.mutable.ArrayBuffer

/** in us, of many frames */
final class FollowTimes {
  private val cpu = ArrayBuffer[Double]()
  private val gpu = ArrayBuffer[Double]()

  def add(cpuNs: Long, gpuNs: Long): Unit = {
    cpu += cpuNs / 1e3
    gpu += gpuNs / 1e3
  }

  def count: Int = cpu.size

  override def toString: String = s"CPU ${told(cpu)}; GPU ${told(gpu)}"

  private def told(times: ArrayBuffer[Double]): String = {
    val sorted = times.sorted
    f"${sorted(sorted.size / 2)}%.0f, 99%% under ${sorted(sorted.size * 99 / 100)}%.0f"
  }
}
