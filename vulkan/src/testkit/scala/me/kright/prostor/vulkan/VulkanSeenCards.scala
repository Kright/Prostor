package me.kright.prostor.vulkan

import java.nio.file.StandardOpenOption.{APPEND, CREATE}
import java.nio.file.{Files, Path}
import java.util.UUID
import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*

/** the cards that suites have had, a line of the file for each: the JVMs of one run share it */
final class VulkanSeenCards(file: Path) {
  /** notes those a suite has got, and names those another one had and this one has not */
  def lost(got: ArraySeq[(uuid: UUID, name: String)]): ArraySeq[String] = {
    val seen = if (Files.exists(file)) Files.readAllLines(file).asScala.to(ArraySeq).distinct else ArraySeq.empty[String]
    val lines = got.map(card => s"${card.uuid} ${card.name}")
    val added = lines.diff(seen)
    if (added.nonEmpty) Files.writeString(file, added.mkString("", "\n", "\n"), CREATE, APPEND)
    seen.diff(lines).map(line => line.substring(line.indexOf(' ') + 1)).distinct
  }
}


object VulkanSeenCards {
  def of(instance: VulkanInstance): ArraySeq[(uuid: UUID, name: String)] = instance.devices.map(card => (uuid = card.uuid, name = card.name))

  /** of a run of the build, which names the file; without it, of this process */
  val ofThisRun: VulkanSeenCards = {
    val named = System.getenv("PROSTOR_SEEN_CARDS")
    new VulkanSeenCards(if (named != null) Path.of(named) else {
      val own = Files.createTempFile("prostor-seen-cards", ".txt")
      own.toFile.deleteOnExit()
      own
    })
  }
}
