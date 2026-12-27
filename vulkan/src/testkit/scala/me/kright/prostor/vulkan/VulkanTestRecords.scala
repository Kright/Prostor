package me.kright.prostor.vulkan

/** records without a device, with the times a test asks for */
object VulkanTestRecords {
  def scope(record: VulkanRecord, label: String, gpuNs: Long)(inside: => Unit): Unit = {
    val row = record.rowCount
    record.enter(VulkanRowKind.Scope, label)
    inside
    record.leave()
    record.measured(row, gpuNs)
  }

  /** a scope with a scope inside for each label */
  def nested(labels: String*): VulkanRecord = {
    val record = new VulkanRecord(stamps = null)
    labels.foreach(label => scope(record, label, gpuNs = 10)(scope(record, s"in $label", gpuNs = 4)(())))
    record
  }

  def labelsOf(record: VulkanRecord): Seq[String] = (0 until record.rowCount).map(record.labelOf)

  def parentsOf(record: VulkanRecord): Seq[Int] = (0 until record.rowCount).map(record.parentOf)
}
