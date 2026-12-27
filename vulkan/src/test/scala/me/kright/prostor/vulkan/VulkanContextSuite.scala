package me.kright.prostor.vulkan

import java.lang.foreign.ValueLayout.{JAVA_INT, JAVA_LONG}
import java.lang.foreign.{FunctionDescriptor, Linker}
import java.lang.invoke.MethodHandle
import java.nio.file.{Files, Path}
import scala.jdk.CollectionConverters.*

class VulkanContextSuite extends VulkanDeviceSuite {
  private val warmUps = 50
  private val times = 100
  private val allowedGrowthMb = 30.0

  cardTest(s"a context made and closed $times times takes no more memory than one") { card =>
    var residentMb = Seq(resident())
    for (_ <- 1 to warmUps) makeAndClose(card)
    residentMb :+= resident()
    for (_ <- 1 to times) makeAndClose(card)
    residentMb :+= resident()

    info(residentMb.map(mb => f"$mb%.0f MB").mkString("resident at the start, after the warm-up and at the end: ", ", ", ""))
    assert(residentMb(2) - residentMb(1) < allowedGrowthMb)
  }

  private def makeAndClose(card: VulkanPhysicalDevice): Unit = {
    val instance = new VulkanInstance("again", VulkanValidation.Off)
    val device = new VulkanDevice(instance, on = instance.devices.find(_.uuid.equals(card.uuid)).get)
    new VulkanTestFence("test/fence")(using device).close()
    device.close()
    instance.close()
  }

  /** The least of several looks: the heap gives its pages back some time after the collection, 48 MB of them, and malloc keeps 25 MB of what
   * threads that are gone have freed. */
  private def resident(): Double = Seq.fill(5) {
    System.gc()
    if (mallocTrim != null) mallocTrim.invokeWithArguments(0L: java.lang.Long)
    Thread.sleep(100)
    residentNow()
  }.min

  /** gives the free pages of malloc back; of glibc alone */
  private val mallocTrim: MethodHandle | Null = {
    val linker = Linker.nativeLinker()
    linker.defaultLookup().find("malloc_trim").map(linker.downcallHandle(_, FunctionDescriptor.of(JAVA_INT, JAVA_LONG))).orElse(null)
  }

  private def residentNow(): Double = {
    val status = Path.of("/proc/self/status")
    if (!Files.exists(status)) cancel("the resident memory is read from /proc, there is none")
    val line = Files.readAllLines(status).asScala.find(_.startsWith("VmRSS:")).get
    line.filter(_.isDigit).toDouble / 1024
  }
}
