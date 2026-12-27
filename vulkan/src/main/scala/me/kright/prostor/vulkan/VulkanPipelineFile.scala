package me.kright.prostor.vulkan

import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.VK10.vkGetPhysicalDeviceProperties
import org.lwjgl.vulkan.VkPhysicalDeviceProperties

import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.{DirectoryIteratorException, Files, NoSuchFileException, Path, StandardCopyOption, StandardOpenOption}
import java.nio.{ByteBuffer, ByteOrder}
import java.util.HexFormat
import java.util.zip.CRC32C
import scala.util.Using

/** The file of a [[VulkanPipelineCache]]: one for each card, by the version of its driver. A driver may trust what it is given, so a head of ours has the length and a sum of all bytes.
 * One thread at a time. */
private[vulkan] final class VulkanPipelineFile(folder: Path, card: VulkanPhysicalDevice) {
  private val (ofCard: String, ofDriver: String) = Using.resource(MemoryStack.stackPush()) { stack =>
    val properties = VkPhysicalDeviceProperties.calloc(stack)
    vkGetPhysicalDeviceProperties(card.vk, properties)
    val uuid = new Array[Byte](properties.pipelineCacheUUID().remaining)
    properties.pipelineCacheUUID().get(uuid)
    (f"prostor-${properties.vendorID()}%04x-${properties.deviceID()}%04x-", HexFormat.of.nn.formatHex(uuid))
  }
  val path: Path = folder.resolve(s"$ofCard$ofDriver${VulkanPipelineFile.ending}").nn
  /** the sum of what was read or written here last */
  private var known = VulkanPipelineFile.noSum

  /** @return null where there is none
   * @throws IOException for one that is not whole or too large, or that cannot be read */
  def read(): ByteBuffer | Null = {
    val channel = try FileChannel.open(path, StandardOpenOption.READ) catch { case _: NoSuchFileException => null }
    if (channel == null) null else Using.resource(channel) { channel =>
      val head = readFrom(channel, VulkanPipelineFile.headBytes)
      if (head.getLong(0) != VulkanPipelineFile.mark) throw new IOException("it begins as no file of pipelines does")
      val (length, sum) = (head.getLong(8), head.getLong(16))
      if (length != channel.size - VulkanPipelineFile.headBytes) throw new IOException(s"it has ${channel.size} bytes, not all that were written")
      if (length > VulkanPipelineFile.mostBytes) throw new IOException(s"it has grown to $length bytes, one of less is begun")
      val data = readFrom(channel, length.toInt)
      if (VulkanPipelineFile.sumOf(data) != sum) throw new IOException("its bytes are not those that were written")
      known = sum
      data
    }
  }

  /** whether another program has written it since the last [[read]] or [[write]] here */
  def isOfOthers: Boolean = {
    try Using.resource(FileChannel.open(path, StandardOpenOption.READ))(readFrom(_, VulkanPipelineFile.headBytes).getLong(16) != known)
    catch { case _: IOException => false }
  }

  /** Nobody ever sees a part of it. */
  def write(data: ByteBuffer): Unit = {
    val sum = VulkanPipelineFile.sumOf(data)
    val head = ByteBuffer.allocate(VulkanPipelineFile.headBytes).order(ByteOrder.LITTLE_ENDIAN)
    head.putLong(0, VulkanPipelineFile.mark).putLong(8, data.remaining.toLong).putLong(16, sum)
    Files.createDirectories(folder)
    val beside = Files.createTempFile(folder, ofCard, VulkanPipelineFile.endingOfPart)
    try {
      Using.resource(FileChannel.open(beside, StandardOpenOption.WRITE)) { channel =>
        for (part <- Array(head, data.duplicate)) while (part.hasRemaining) channel.write(part)
      }
      Files.move(beside, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
      known = sum
    } finally Files.deleteIfExists(beside)
    removeLeft()
  }

  /** Those of other versions of the driver, and parts of programs that were killed. The next [[write]] tries again what cannot be removed now, by another program that does the same for one. */
  private def removeLeft(): Unit = {
    try Using.resource(Files.newDirectoryStream(folder, s"$ofCard*").nn)(_.forEach { found =>
      val file: Path = found.nn
      val name = file.getFileName.toString
      val isPartLeft = name.endsWith(VulkanPipelineFile.endingOfPart) && System.currentTimeMillis - Files.getLastModifiedTime(file).toMillis > VulkanPipelineFile.longestWriteMs
      if (isPartLeft || (name.endsWith(VulkanPipelineFile.ending) && !file.equals(path))) Files.deleteIfExists(file)
    }) catch {
      case _: (IOException | DirectoryIteratorException) => ()
    }
  }

  private def readFrom(channel: FileChannel, bytes: Int): ByteBuffer = {
    val data = ByteBuffer.allocateDirect(bytes).order(ByteOrder.LITTLE_ENDIAN)
    while (data.hasRemaining) if (channel.read(data) < 0) throw new IOException(s"it ends after ${channel.size} bytes")
    data.flip()
  }
}


private object VulkanPipelineFile {
  /** "PROSTOR1" */
  private inline val mark = 0x31524f54534f5250L
  private inline val headBytes = 24
  private val ending = ".pipelines"
  private val endingOfPart = ".part"
  private inline val longestWriteMs = 60_000L
  private inline val noSum = -1L
  /** What no program asks for any more stays in it, and nobody can tell which that is: past this it is begun anew. */
  private inline val mostBytes = 256L * 1024 * 1024

  private def sumOf(data: ByteBuffer): Long = {
    val sum = new CRC32C
    sum.update(data.duplicate)
    sum.getValue
  }
}
