package me.kright.prostor.bench

import me.kright.prostor.vulkan.{VulkanFrame, VulkanReport}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer

/** Times of the passes over some frames in a row, of each the lower quarter: whatever else the machine does only adds to them. */
final case class PaceTurn(rows: ArraySeq[PaceRow]) derives CanEqual {
  def get(path: String): PaceRow | Null = rows.find(_.path == path).orNull
}


object PaceTurn {
  def of(frames: Seq[VulkanFrame]): PaceTurn = {
    val times = mutable.LinkedHashMap[String, (gpu: ArrayBuffer[Double], cpu: ArrayBuffer[Double])]()

    def add(path: String, gpuNs: Double, cpuNs: Double): Unit = {
      val of = times.getOrElseUpdate(path, (ArrayBuffer(), ArrayBuffer()))
      of.gpu += gpuNs
      of.cpu += cpuNs
    }

    for (frame <- frames) {
      val report = VulkanReport.of(frame)
      add(PaceRow.frame, report.gpuNs.toDouble, (report.periodNs - report.awaitNs).toDouble)
      for ((path, same) <- report.rows.zip(FramePaths.of(report)).groupBy(_._2).toSeq.sortBy((_, same) => report.rows.indexOf(same.head._1))) {
        add(path, same.map(_._1.gpuNs).sum.toDouble, same.map(_._1.cpuNs).sum.toDouble)
      }
    }
    PaceTurn(ArraySeq.from(times.map((path, of) => PaceRow(path, lowerQuarter(of.gpu), lowerQuarter(of.cpu)))))
  }

  private def lowerQuarter(values: ArrayBuffer[Double]): Double = values.sorted.apply(values.size / 4)
}
