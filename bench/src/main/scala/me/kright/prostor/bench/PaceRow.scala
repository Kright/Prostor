package me.kright.prostor.bench

/** @param cpuNs of `frame` all that the program did between two frames, without its waiting for the GPU */
final case class PaceRow(path: String, gpuNs: Double, cpuNs: Double) derives CanEqual {
  def line: String = s"$path\t$gpuNs\t$cpuNs"
}


object PaceRow {
  /** the path of the whole frame */
  val frame: String = "frame"

  def parse(line: String): PaceRow = {
    val Array(path, gpu, cpu) = line.split("\t"): @unchecked
    PaceRow(path, gpu.toDouble, cpu.toDouble)
  }
}
