package me.kright.prostor.vulkan

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.*

import scala.collection.immutable.ArraySeq

/** What passes and draws cost the CPU, by their parts: each kind of list is recorded in turn, so other programs disturb all alike. */
object VulkanRenderBenchmark {
  private val passes = 500
  private val draws = 2000
  private val rounds = 1000

  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("cost of passes", VulkanValidation.Off))
    for (card <- instance.devices) withScope { ofDevice =>
      given device: VulkanDevice = ofDevice(new VulkanDevice(instance, VulkanNeeds(without = Set(VulkanFeature.Timestamps)), card))
      val lists = ofDevice(new RenderBenchmarkLists(passes, draws))
      measure(lists, observer = null)
      measure(lists, observer = (_, _) => ())
    }
  }

  private def measure(lists: RenderBenchmarkLists, observer: VulkanListObserver | Null)(using device: VulkanDevice): Unit = {
    device.queue.observer = observer
    val kinds = Seq[(name: String, count: Int, record: VulkanCommandList => Unit)](
      ("a pass into one colour", passes, lists.empty),
      ("a pass into colour and depth of 4 samples, a resolve", passes, lists.resolved),
      ("the same with a bind, a push and a draw", passes, lists.drawn),
      ("a draw", draws, lists.draws),
      ("a draw with a push of an address and two handles", draws, lists.pushes),
      ("a draw with a push and another pipeline", draws, lists.binds),
    )
    val times = Seq.fill(rounds)(kinds.map(kind => nsOf(kind.record) / kind.count)).drop(rounds / 2)
    println(s"$device${if (observer == null) "" else ", observed"}, ns of one, the median of ${times.size} lists")
    for ((kind, i) <- kinds.zipWithIndex) println(f"${kind.name}%-56s ${times.map(_(i)).sorted.apply(times.size / 2)}%7.1f")
  }

  private def nsOf(record: VulkanCommandList => Unit)(using device: VulkanDevice): Double = {
    val list = device.queue.begin("passes")
    val begun = System.nanoTime()
    record(list)
    val ns = (System.nanoTime() - begun).toDouble
    list.close()
    ns
  }
}


final class RenderBenchmarkLists(passes: Int, drawCount: Int)(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val glsl = scope(new ShadercCompiler)
  /** what a frame has beside those of the pass */
  private val others = Seq.tabulate(100)(i => scope(new VulkanBuffer[Int](s"bench/other $i", 64)))
  private val corners = scope(new VulkanBuffer[DrawCorner]("bench/corners", 3))
  private val picture = scope(new VulkanImage(VulkanImageInfo("bench/picture", VulkanFormat.Rgba8, 4, 4))).whole
  private val near = device.samplers(VulkanSamplerInfo())
  private val Seq(one, resolved) = Seq("one", "resolved").map(target(_, VulkanFormat.Rgba16Float, samples = 1))
  private val color = target("color", VulkanFormat.Rgba16Float, samples = 4)
  private val depth = target("depth", VulkanFormat.D32Float, samples = 4)
  private val program = scope(new VulkanProgram("bench/program", ArraySeq(
    compiled(VulkanShaderStage.Vertex, "gl_Position = vec4(push.corners.at[gl_VertexIndex].x);"),
    compiled(VulkanShaderStage.Fragment, "result = vec4(1.0);", "layout(location = 0) out vec4 result;"))))
  private val clear = VulkanLoad.Clear(0f, 0f, 0f, 1f)
  private val plainPass = new VulkanRenderPass("plain", ArraySeq(VulkanAttachment(one, clear)))
  private val resolvedPass = new VulkanRenderPass("resolved", ArraySeq(VulkanAttachment(color, clear, store = false, VulkanResolve.Average(resolved))),
    VulkanAttachment(depth, VulkanLoad.ClearDepth(0f), store = false))
  private val plain = program.pipeline(VulkanPipelineState(), plainPass)
  private val blended = program.pipeline(VulkanPipelineState(blend = VulkanBlend.Add), plainPass)
  private val ofResolved = program.pipeline(VulkanPipelineState(), resolvedPass)

  def empty(list: VulkanCommandList): Unit = repeat(passes)(_ => list.render(plainPass)(_ => ()))

  def resolved(list: VulkanCommandList): Unit = repeat(passes)(_ => list.render(resolvedPass)(_ => ()))

  def drawn(list: VulkanCommandList): Unit = repeat(passes)(_ => list.render(resolvedPass) { render =>
    render.bind(ofResolved)
    render.push(TexturePush(corners.address, picture.texture, near))
    render.draw(3)
  })

  def draws(list: VulkanCommandList): Unit = list.render(plainPass) { render =>
    render.bind(plain)
    render.push(TexturePush(corners.address, picture.texture, near))
    repeat(drawCount)(_ => render.draw(3))
  }

  def pushes(list: VulkanCommandList): Unit = list.render(plainPass) { render =>
    render.bind(plain)
    repeat(drawCount) { _ =>
      render.push(TexturePush(corners.address, picture.texture, near))
      render.draw(3)
    }
  }

  def binds(list: VulkanCommandList): Unit = list.render(plainPass) { render =>
    repeat(drawCount) { i =>
      render.bind(if ((i & 1) == 0) plain else blended)
      render.push(TexturePush(corners.address, picture.texture, near))
      render.draw(3)
    }
  }

  override def close(): Unit = scope.close()

  private inline def repeat(count: Int)(inline body: Int => Unit): Unit = {
    var i = 0
    while (i < count) {
      body(i)
      i += 1
    }
  }

  private def target(name: String, format: VulkanFormat, samples: Int): VulkanImageView =
    scope(new VulkanImage(VulkanImageInfo(s"bench/$name", format, 64, 64, samples = samples, target = true))).whole

  private def compiled(stage: VulkanShaderStage, main: String, header: String = ""): VulkanSpirv = {
    val push = GpuStruct[TexturePush]
    glsl.compile(stage, s"#version 460\n${push.glsl}\nlayout(push_constant) uniform Push { TexturePush push; };\n$header\nvoid main() { $main }", s"bench.$stage")
  }
}
