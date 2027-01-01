package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.nio.file.{Files, Path}
import java.nio.{ByteBuffer, ByteOrder}
import java.util.zip.CRC32C
import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*
import scala.util.Using

class VulkanPipelineCacheSuite extends VulkanGlslSuite {
  private given CanEqual[Path, Path] = CanEqual.derived

  private def newFolder(): Path = Files.createTempDirectory(Files.createDirectories(Path.of("target", "pipelines")), "of").toAbsolutePath

  /** a run of a program with a folder */
  private def withDevice[T](card: VulkanPhysicalDevice, folder: Path)(body: VulkanDevice ?=> T): T =
    Using.resource(new VulkanDevice(card.instance, VulkanNeeds(pipelineFolder = folder), card))(device => body(using device))

  /** @param number shaders of other numbers are others */
  private def makeProgram(number: Int)(using VulkanDevice): Unit = withScope { scope =>
    val vertex = "#version 460\nvoid main() { gl_Position = vec4(gl_VertexIndex, 0.0, 0.5, 1.0); }"
    val lines = Seq.tabulate(12)(i => s"v = fract(sin(v * ${number + 0.1 * i} + v.yzxw) * 43.0) + sqrt(abs(v.wxyz));")
    val fragment = s"#version 460\nlayout(location = 0) out vec4 result;\nvoid main() {\n  vec4 v = gl_FragCoord;\n${lines.mkString("\n")}\n  result = v;\n}"
    val program = scope(new VulkanProgram("test/kept", ArraySeq(glsl.compile(VulkanShaderStage.Vertex, vertex, "kept.vert"), glsl.compile(VulkanShaderStage.Fragment, fragment, "kept.frag"))))
    program.pipeline(VulkanPipelineState(), VulkanTargetFormats(ArraySeq(VulkanFormat.Rgba8)))
  }

  private def keptBytes(card: VulkanPhysicalDevice, folder: Path): Int = withDevice(card, folder) {
    assert(device.pipelineCache.trouble == null)
    device.pipelineCache.bytes
  }

  /** llvmpipe compiles at the first draw, and has nothing to keep of a pipeline that nobody has drawn by */
  private def isLarger(card: VulkanPhysicalDevice, now: Long, before: Long): Boolean = if (card.driver.startsWith("llvm")) now == before else now > before

  /** Intel's driver of Mesa keeps fewer or more bytes of the same program, by what its own cache on the disk has of it */
  private def isAsLarge(card: VulkanPhysicalDevice, now: Long, before: Long, empty: Long): Boolean =
    if (card.driver.startsWith("Intel open-source Mesa")) now > empty else now == before

  private def filesOf(folder: Path): Seq[Path] = Using.resource(Files.list(folder).nn)(_.iterator.nn.asScala.toSeq)

  private def spoilt(folder: Path)(change: Array[Byte] => Array[Byte]): Unit = {
    val file = filesOf(folder).head
    Files.write(file, change(Files.readAllBytes(file)))
  }

  cardTest("what one run has made the next one has, and a run that makes nothing leaves the file alone") { card =>
    val folder = newFolder().resolve("not/there/yet")
    val empty = keptBytes(card, folder)
    assert(!Files.exists(folder))
    val made = withDevice(card, folder) {
      makeProgram(1)
      assert(device.pipelineCache.unsaved == 1)
      device.pipelineCache.bytes
    }
    assert(isLarger(card, made, empty))
    val file = filesOf(folder).head
    val written = Files.getLastModifiedTime(file)
    assert(filesOf(folder).size == 1 && keptBytes(card, folder) == made && Files.getLastModifiedTime(file).equals(written))
  }

  cardTest("what is made is on the disk after `save`, for a program that is killed later") { card =>
    val folder = newFolder()
    val empty = keptBytes(card, newFolder())
    withDevice(card, folder) {
      makeProgram(2)
      device.pipelineCache.save()
      assert(device.pipelineCache.unsaved == 0 && filesOf(folder) == Seq(device.pipelineCache.file.nn))
      assert(isAsLarge(card, keptBytes(card, folder), device.pipelineCache.bytes, empty))
    }
  }

  cardTest("a file that is not whole, was changed, is none of ours or is empty is as none: it is told, and whole after the run") { card =>
    val spoils = Seq[(String, Array[Byte] => Array[Byte])](
      "cut" -> (all => all.take(all.length / 2)),
      "without an end of its head" -> (_.take(10)),
      "empty" -> (_ => Array.empty),
      "another byte in it" -> { all =>
        all(all.length * 2 / 3) = (all(all.length * 2 / 3) ^ 0x10).toByte
        all
      },
      "a picture" -> (_ => Array.tabulate(5000)(i => (i * 31).toByte)))
    val none = keptBytes(card, newFolder())
    for ((name, spoil) <- spoils) {
      val folder = newFolder()
      withDevice(card, folder)(makeProgram(3))
      val whole = keptBytes(card, folder)
      spoilt(folder)(spoil)
      withDevice(card, folder) {
        assert(device.pipelineCache.trouble != null, name)
        makeProgram(3)
      }
      assert(isAsLarge(card, keptBytes(card, folder), whole, none), name)
    }
  }

  cardTest("what another driver has written under our name is taken for nothing by this one") { card =>
    val folder = newFolder()
    val empty = keptBytes(card, folder)
    withDevice(card, folder)(makeProgram(4))
    spoilt(folder) { all =>
      val headBytes = 24
      // the UUID of the driver in the head of Vulkan
      all(headBytes + 16) = (all(headBytes + 16) ^ 1).toByte
      val sum = new CRC32C
      sum.update(all, headBytes, all.length - headBytes)
      ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN).putLong(16, sum.getValue)
      all
    }
    withDevice(card, folder) {
      assert(device.pipelineCache.bytes == empty)
      makeProgram(4)
    }
  }

  cardTest("programs that run at once lose nothing of each other") { card =>
    val folder = newFolder()
    withDevice(card, folder) {
      makeProgram(5)
      val first = device.pipelineCache
      withDevice(card, folder) {
        makeProgram(6)
        device.pipelineCache.save()
      }
      val ofOther = Files.size(first.file)
      first.save()
      assert(isLarger(card, Files.size(first.file), ofOther) && first.trouble == null)
    }
    val both = keptBytes(card, folder)
    withDevice(card, folder) {
      makeProgram(5)
      makeProgram(6)
      assert(device.pipelineCache.bytes == both)
    }
  }

  cardTest("a folder that cannot be written into is told and hinders nobody, and so is none asked for") { card =>
    val file = newFolder().resolve("file")
    Files.writeString(file, "no folder")
    withDevice(card, file) {
      makeProgram(7)
      device.pipelineCache.save()
      assert(device.pipelineCache.trouble.nn.contains(file.toString))
    }
    Using.resource(new VulkanDevice(card.instance, VulkanNeeds(), card)) { device =>
      makeProgram(7)(using device)
      device.pipelineCache.save()
      assert(device.pipelineCache.file == null && device.pipelineCache.trouble == null && device.pipelineCache.handle == 0)
    }
  }

  cardTest("files of the driver before are removed, those of other cards and of others stay, and so do parts that are being written") { card =>
    val folder = newFolder()
    withDevice(card, folder)(makeProgram(8))
    val file = filesOf(folder).head
    val name = file.getFileName.toString
    val ofCard = name.take(name.lastIndexOf('-') + 1)
    val stay: Seq[Path] = Seq("prostor-0000-0000-00.pipelines", "notes.txt", s"${ofCard}1.part").map(folder.resolve(_).nn)
    val old = folder.resolve(s"${ofCard}2.part")
    (stay ++ Seq(folder.resolve(s"${ofCard}00.pipelines"), old)).foreach(Files.writeString(_, "x"))
    Files.setLastModifiedTime(old, java.nio.file.attribute.FileTime.fromMillis(0))
    withDevice(card, folder)(makeProgram(9))
    assert(filesOf(folder).toSet == (stay :+ file).toSet)
  }
}
