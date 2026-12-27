package me.kright.prostor.vulkan

/** a row of a [[VulkanReport]], by the names of [[VulkanRecord]]
 *
 * @param parent the index of the row it is inside of, -1 for none */
final case class VulkanReportRow(kind: VulkanRowKind, label: String, parent: Int, cpuBeginNs: Long, cpuNs: Long, gpuNs: Long, bytes: Long, copies: Long,
                                 draws: Long, triangles: Long, dispatches: Long, barriers: Long)
  derives CanEqual
