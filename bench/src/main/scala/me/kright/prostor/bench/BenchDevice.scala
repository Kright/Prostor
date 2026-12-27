package me.kright.prostor.bench

import me.kright.prostor.vulkan.*

/** The device that the scenes are drawn on. Open around them all, for the drivers are unloaded with the last instance.
 *
 * @param card a part of its name; the first if it is empty, as a program takes it */
final class BenchDevice(val card: String) extends AutoCloseable {
  private val instance = new VulkanInstance("bench", VulkanValidation.Off)

  /** with its driver: pictures of another one are other pictures */
  val name: String = {
    val found = instance.devices.find(_.name.contains(card))
    if (found.isEmpty) {
      close()
      throw new IllegalArgumentException(s"no device $card; there are ${instance.devices.map(_.name).mkString(", ")}")
    }
    s"${found.get.name}, ${found.get.driver}"
  }

  override def close(): Unit = instance.close()
}
