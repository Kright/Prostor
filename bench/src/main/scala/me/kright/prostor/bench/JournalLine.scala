package me.kright.prostor.bench

import java.time.LocalDate

/** A line of the journal of `tools/bench times --journal`.
 *
 * @param parent the commit it was measured on top of
 * @param gpuChange in hundredths since that commit, empty if it was not compared
 * @param passes those of a hundredth of a millisecond and more, `cull 0.010` */
final case class JournalLine(date: LocalDate, parent: String, device: String, mhz: Double, scene: String, gpuMs: Double, gpuChange: String,
                             cpuMs: Double, triangles: String, passes: String) {
  def text: String = Seq(date.toString, parent, device, f"$mhz%.0f", scene, f"$gpuMs%.3f", gpuChange, f"$cpuMs%.3f", triangles, passes).mkString("\t")
}


object JournalLine {
  /** the first line of a journal, the names of the columns */
  val header: String = Seq("date", "on top of", "device, driver", "MHz", "scene", "GPU, ms", "%", "CPU, ms", "triangles", "passes, ms on the GPU").mkString("\t")

  def of(date: LocalDate, parent: String | Null, device: String, times: SceneTimes): JournalLine = {
    val change = times.gpu(PaceRow.frame)
    val passes = times.paths.tail.map(path => (path, times.ms(_.gpuNs, path))).filter(_._2 >= 0.01)
    JournalLine(date, if (parent == null) "" else parent, device, times.mhz, times.scene.name, times.ms(_.gpuNs), if (change == null) "" else f"${100 * change.share}%+.1f",
      times.ms(_.cpuNs), times.triangles, passes.map((path, ms) => f"$path $ms%.3f").mkString(", "))
  }
}
