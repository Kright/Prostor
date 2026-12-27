package me.kright.prostor.vulkan

import scala.collection.immutable.ArraySeq

/** What the stamps of a row cost: lists of empty scopes on a device with timestamps and on one without, which take turns, so other
 * programs disturb both alike. */
object VulkanStampsBenchmark {
  private val rows = 1000
  private val rounds = 1000

  def main(args: Array[String]): Unit = {
    val instance = new VulkanInstance("cost of stamps", VulkanValidation.Off)
    for (card <- instance.devices) {
      val stamped = new VulkanDevice(instance, on = card)
      val bare = new VulkanDevice(instance, VulkanNeeds(without = Set(VulkanFeature.Timestamps)), card)
      val devices = ArraySeq(stamped, bare)
      val measured = Seq.fill(rounds)(devices.map(measure)).drop(rounds / 2)
      println(s"$card, ns a row, the median of ${measured.size} lists of $rows")
      for ((name, i) <- Seq("with stamps", "without").zipWithIndex) {
        val passes = measured.map(_(i))
        println(f"$name%-12s recorded ${median(passes.map(_.recordNs))}%7.1f, begun and collected ${median(passes.map(_.aroundNs))}%7.1f")
      }
      println(f"on the GPU ${median(measured.map(_.head.gpuNs))}%7.1f")
      devices.foreach(_.close())
    }
    instance.close()
  }

  private def measure(device: VulkanDevice): StampsPass = {
    val begun = System.nanoTime()
    val list = device.queue.begin("rows")
    val recording = System.nanoTime()
    list.enterScope("all")
    var i = 0
    while (i < rows) {
      list.enterScope("row")
      list.leaveScope()
      i += 1
    }
    list.leaveScope()
    val recorded = System.nanoTime()
    list.end()
    val ticket = device.queue.submit(list)
    while (!ticket.isDone(using device)) Thread.onSpinWait()
    val collecting = System.nanoTime()
    device.queue.flush()
    val collected = System.nanoTime()
    StampsPass(
      recordNs = (recorded - recording).toDouble / rows,
      aroundNs = (recording - begun + collected - collecting).toDouble / rows,
      gpuNs = list.record.gpuNsOf(0).toDouble / rows)
  }

  private def median(values: Seq[Double]): Double = values.sorted.apply(values.size / 2)
}


private final case class StampsPass(recordNs: Double, aroundNs: Double, gpuNs: Double)
