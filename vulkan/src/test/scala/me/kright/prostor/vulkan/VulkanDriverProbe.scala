package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.struct.SpirvStructs
import org.lwjgl.system.MemoryUtil

import java.lang.foreign.ValueLayout.{ADDRESS, JAVA_INT}
import java.lang.foreign.{Arena, FunctionDescriptor, Linker, MemorySegment}
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** another process of [[VulkanDriverSuite]] */
object VulkanDriverProbe {
  val noCard = 3

  def main(args: Array[String]): Unit = {
    val instance = try new VulkanInstance("first", VulkanValidation.Off) catch {
      case e: VulkanException =>
        println(e.getMessage)
        System.exit(noCard)
        throw e
    }
    args(0) match {
      case "again" =>
        instance.close()
        for (i <- 1 to 3) {
          takeKey()
          Using.resource(new VulkanInstance("again", VulkanValidation.Off))(compile(_, i))
        }
      case "elsewhere" => Thread.ofPlatform().start(() => instance.close()).join()
    }
  }

  private def compile(instance: VulkanInstance, number: Int): Unit = Using.resource(new VulkanDevice(instance)) { device =>
    val words = Using.resource(new SpirvStructs)(_.compile(
      s"""#version 460
         |layout(local_size_x = 1) in;
         |shared float seen;
         |void main() { seen = sin(gl_GlobalInvocationID.x * $number.5); }
         |""".stripMargin))
    val stage = new VulkanSpirv(VulkanShaderStage.Compute, "again.comp", MemorySegment.ofBuffer(MemoryUtil.memByteBuffer(words)))
    new VulkanProgram("again", ArraySeq(stage))(using device).close()
  }

  /** The driver of NVIDIA forgets to give back a number of glibc for values of threads: with one more taken by the program, that is the number of its compiler. */
  private def takeKey(): Unit = {
    val linker = Linker.nativeLinker()
    linker.defaultLookup().find("pthread_key_create").ifPresent { function =>
      linker.downcallHandle(function, FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS)).invokeWithArguments(Arena.global.allocate(JAVA_INT), MemorySegment.NULL)
    }
  }
}
