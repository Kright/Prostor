package me.kright.prostor.bench

import me.kright.prostor.vulkan.{VulkanFrame, VulkanReport}

import scala.collection.immutable.ArraySeq

/** What a frame does, in numbers that are the same each time: they tell of a pass that is new, of triangles and bytes that are more, without a clock. */
final case class FrameFacts(lines: ArraySeq[(String, String)]) derives CanEqual {
  /** that the GPU has chosen to draw */
  def triangles: String = lines.collectFirst { case ("triangles", value) => value }.getOrElse("0")

  def text: String = lines.map((name, value) => s"$name\t$value\n").mkString

  /** what is not as it was before; empty if all is */
  def changesSince(before: FrameFacts): ArraySeq[String] = {
    val (now, then_) = (lines.toMap, before.lines.toMap)
    val gone = before.lines.filterNot((name, _) => now.contains(name)).map((name, value) => s"$name: gone, it was $value")
    val others = lines.collect {
      case (name, value) if !then_.contains(name) => s"$name: new, $value"
      case (name, value) if then_(name) != value => FrameFacts.changed(name, value, then_(name))
    }
    others ++ gone
  }
}


object FrameFacts {
  val memory: String = "memory"

  /** of memory the difference alone, which many scenes may have in common */
  private def changed(name: String, now: String, before: String): String = {
    if (name == memory) f"$name: ${bytesOf(now) - bytesOf(before)}%+d bytes" else s"$name: $now, before $before"
  }

  private def bytesOf(value: String): Long = value.stripSuffix(" bytes").toLong

  def parse(lines: Seq[String]): FrameFacts = FrameFacts(ArraySeq.from(lines.map { line =>
    val Array(name, value) = line.split("\t", 2): @unchecked
    (name, value)
  }))

  /** the passes of a frame, those of one name together */
  def ofPasses(report: VulkanReport): ArraySeq[(String, String)] = {
    val rows = report.rows.zip(FramePaths.of(report))
    ArraySeq.from(rows.groupBy(_._2).toSeq.sortBy((_, same) => report.rows.indexOf(same.head._1))).map { (path, same) =>
      val numbers = Seq("bytes" -> same.map(_._1.bytes).sum, "draws" -> same.map(_._1.draws).sum, "dispatches" -> same.map(_._1.dispatches).sum)
        .collect { case (name, number) if number != 0 => s"$name $number" }
      (s"pass $path", (Option.when(same.size > 1)(s"${same.size} times") ++ numbers).mkString(", "))
    }
  }
}
