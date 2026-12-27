package me.kright.prostor.vulkan

import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.*

import scala.collection.immutable.ArraySeq

/** What a bracket costs the CPU, by its parts: each kind of list is recorded in turn, so other programs disturb all alike. */
object VulkanBracketBenchmark {
  private val brackets = 1000
  private val rounds = 1000

  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("cost of brackets", VulkanValidation.Off))
    for (card <- instance.devices) withScope { ofDevice =>
      given device: VulkanDevice = ofDevice(new VulkanDevice(instance, VulkanNeeds(without = Set(VulkanFeature.Timestamps)), card))
      val lists = ofDevice(new BracketBenchmarkLists(brackets))
      measure(lists, observer = null)
      measure(lists, observer = (_, _) => ())
    }
  }

  private def measure(lists: BracketBenchmarkLists, observer: VulkanListObserver | Null)(using device: VulkanDevice): Unit = {
    device.queue.observer = observer
    val kinds = Seq[(String, VulkanCommandList => Unit)](
      "an empty bracket" -> lists.empty,
      "+ 2 buffers read, 1 written, their barrier" -> lists.declared,
      "+ bind, push of 3 checked addresses, dispatch" -> lists.dispatched,
      "the same, 48 bytes of transient memory for one of them" -> lists.withTransients,
      "a mip written out of the last one, 12 mips" -> lists.mips,
    )
    val times = Seq.fill(rounds)(kinds.map((_, record) => nsOf(record))).drop(rounds / 2)
    println(s"$device${if (observer == null) "" else ", observed"}, ns a bracket, the median of ${times.size} lists of $brackets")
    for (((name, _), i) <- kinds.zipWithIndex) println(f"$name%-56s ${times.map(_(i)).sorted.apply(times.size / 2)}%7.1f")
  }

  private def nsOf(record: VulkanCommandList => Unit)(using device: VulkanDevice): Double = {
    val list = device.queue.begin("brackets")
    val begun = System.nanoTime()
    record(list)
    val ns = (System.nanoTime() - begun).toDouble / brackets
    list.close()
    ns
  }
}


final class BracketBenchmarkLists(brackets: Int)(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new me.kright.gametools.util.CloseableScope
  private val glsl = scope(new ShadercCompiler)
  /** what a frame has beside those of the bracket */
  private val others = Seq.tabulate(100)(i => scope(new VulkanBuffer[Int](s"bench/other $i", 64)))
  private val buffers = ArraySeq.tabulate(8)(i => scope(new VulkanBuffer[Int](s"bench/$i", 64)))
  private val image = scope(new VulkanImage(VulkanImageInfo("bench/mips", VulkanFormat.Rgba8, 2048, 2048, mipLevels = 12, storage = true)))
  private val views = ArraySeq.tabulate(12)(mip => image.view(mips = mip to mip))
  private val joins = scope(program(GpuStruct[JoinPush]))
  private val stores = scope(program(GpuStruct[StorePush]))

  def empty(list: VulkanCommandList): Unit = eachBracket(_ => list.compute("bracket")(_ => ()))

  def declared(list: VulkanCommandList): Unit = eachBracket { i =>
    list.reads(buffer(i)).reads(buffer(i + 1)).writes(buffer(i + 2)).compute("bracket")(_ => ())
  }

  def dispatched(list: VulkanCommandList): Unit = eachBracket { i =>
    list.reads(buffer(i)).reads(buffer(i + 1)).writes(buffer(i + 2)).compute("bracket") { compute =>
      compute.bind(joins)
      compute.push(JoinPush(buffer(i).address, buffer(i + 1).address, buffer(i + 2).output))
      compute.dispatch(1, 1, 1)
    }
  }

  def withTransients(list: VulkanCommandList): Unit = eachBracket { i =>
    list.reads(buffer(i)).writes(buffer(i + 2)).compute("bracket") { compute =>
      compute.bind(joins)
      compute.push(JoinPush(buffer(i).address, list.write(12)(k => k), buffer(i + 2).output))
      compute.dispatch(1, 1, 1)
    }
  }

  def mips(list: VulkanCommandList): Unit = eachBracket { i =>
    val mip = 1 + i % 11
    list.writes(views(mip)).compute("bracket") { compute =>
      compute.bind(stores)
      compute.push(StorePush(views(mip - 1).texture, views(mip).storage))
      compute.dispatch(1, 1, 1)
    }
  }

  override def close(): Unit = scope.close()

  private def buffer(i: Int): VulkanBuffer[Int] = buffers(i & 7)

  private inline def eachBracket(inline body: Int => Unit): Unit = {
    var i = 0
    while (i < brackets) {
      body(i)
      i += 1
    }
  }

  private def program(push: GpuStruct[?]): VulkanProgram = {
    val text = s"#version 460\n${push.glsl}\nlayout(local_size_x = 1) in;\nlayout(push_constant) uniform Push { ${push.kind.glsl} push; };\nvoid main() {}"
    new VulkanProgram(s"bench/${push.kind.glsl}", ArraySeq(glsl.compile(VulkanShaderStage.Compute, text, "bench.comp")))
  }
}


final case class JoinPush(first: GpuAddress[Int], second: GpuAddress[Int], to: GpuOutput[Int]) derives GpuStruct
