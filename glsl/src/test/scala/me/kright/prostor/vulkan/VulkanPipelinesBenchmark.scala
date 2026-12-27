package me.kright.prostor.vulkan

import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

/** How long the driver makes pipelines, of shaders it has never seen and of those in its cache, and what the first draw with one adds. */
object VulkanPipelinesBenchmark {
  private val times = 15

  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("time of pipelines", VulkanValidation.Off))
    for (card <- instance.devices) withScope { ofDevice =>
      given device: VulkanDevice = ofDevice(new VulkanDevice(instance, on = card))
      for ((name, terms) <- Seq("a shader of a line" -> 1, "a shader of 60 lines" -> 60)) {
        val measured = Seq.fill(times)(measure(terms)).drop(2)
        println(s"$device, $name, ms, the median of ${measured.size}")
        for ((what, i) <- Seq("new", "the same with another blend", "the same for 4 samples", "the same shaders in another program",
          "a frame with the first draw", "the next frame").zipWithIndex) {
          println(f"$what%-40s ${measured.map(_(i)).sorted.apply(measured.size / 2)}%8.2f")
        }
      }
    }
  }

  /** @param terms lines of the fragment shader, with numbers no shader had before */
  private def measure(terms: Int)(using device: VulkanDevice): Seq[Double] = withScope { scope =>
    val glsl = scope(new ShadercCompiler)
    val seed = System.nanoTime() % 1_000_000 / 1e6
    val lines = Seq.tabulate(terms) { i =>
      s"v = fract(sin(v * ${seed + i} + v.yzxw) * 43.0) + sqrt(abs(v.wxyz - ${i * seed})) * (v.x > ${seed / (i + 1)} ? v.y : v.z);"
    }
    val vertex = "#version 460\nvoid main() { gl_Position = vec4(gl_VertexIndex == 1 ? 3.0 : -1.0, gl_VertexIndex == 2 ? 3.0 : -1.0, 0.5, 1.0); }"
    val fragment = s"#version 460\nlayout(location = 0) out vec4 result;\nvoid main() {\n  vec4 v = gl_FragCoord;\n${lines.mkString("\n")}\n  result = v;\n}"
    val stages = ArraySeq(glsl.compile(VulkanShaderStage.Vertex, vertex, "bench.vert"), glsl.compile(VulkanShaderStage.Fragment, fragment, "bench.frag"))
    val Seq(program, again) = Seq("program", "again").map(name => scope(new VulkanProgram(s"bench/$name", stages)))
    val picture = scope(new VulkanImage(VulkanImageInfo("bench/picture", VulkanFormat.Rgba16Float, 64, 64, target = true)))
    val pass = new VulkanRenderPass("bench", ArraySeq(VulkanAttachment(picture.whole, VulkanLoad.Discard)))
    device.queue.flush().await()

    val made = Seq(
      program.pipeline(VulkanPipelineState(), pass),
      program.pipeline(VulkanPipelineState(blend = VulkanBlend.Add), pass),
      program.pipeline(VulkanPipelineState(), pass.targets.copy(samples = 4)),
      again.pipeline(VulkanPipelineState(), pass)).map(_.madeInNs / 1e6)
    val frames = Seq.fill(2) {
      val begun = System.nanoTime()
      device.queue.run("bench") { list =>
        list.render(pass) { render =>
          render.bind(program.pipeline(VulkanPipelineState(), pass))
          render.draw(3)
        }
      }.await()
      (System.nanoTime() - begun) / 1e6
    }
    made ++ frames
  }
}
