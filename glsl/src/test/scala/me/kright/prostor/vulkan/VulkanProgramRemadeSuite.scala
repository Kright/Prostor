package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.{read, withScope}
import me.kright.prostor.vulkan.struct.*

import scala.collection.immutable.ArraySeq

/** a program that takes other stages while it is used */
class VulkanProgramRemadeSuite extends VulkanDrawSuite {
  private val formats = VulkanTargetFormats(ArraySeq(VulkanFormat.Rgba8), VulkanFormat.D32Float)

  private def stagesOf(program: VulkanProgram): ArraySeq[VulkanSpirv] = try program.stages finally program.close()

  deviceTest("a list in flight goes on with the stages it has bound, what is bound after is of the others, and the first are freed") {
    withScope { scope =>
      val gate = scope(new VulkanTestGate)
      val sums = scope(new VulkanBuffer[Int]("test/sums", 2))
      val program = scope(computeProgram(pushing[CountPush]("if (i == 0) push.sums.at[0] = push.value;")))
      val other = stagesOf(computeProgram(pushing[CountPush]("if (i == 0) push.sums.at[1] = 2 * push.value;")))
      device.queue.flush().await()

      def run(): VulkanTicket = device.queue.run("test/in flight") { list =>
        list.writes(sums).compute("test") { commands =>
          commands.bind(program)
          commands.push(CountPush(sums.output, value = 5))
          commands.dispatch(1, 1, 1)
        }
      }

      val ticket = gate.holding {
        run()
        program.become(program.remade(other))
        val ticket = run()
        device.queue.flush()
        assert(device.lifetimes.waitingCount == 2, "the stages before, and what the new ones came in")
        ticket
      }
      ticket.await()
      assert(device.lifetimes.waitingCount == 0 && read(sums.all) == Seq(5, 10) && (program.stages eq other))
    }
  }

  deviceTest("a pipeline that somebody keeps is of the new stages, one asked for while they were made too; there are no more of them") {
    withScope { scope =>
      val program = scope(cornersProgram[CornersPush]())
      val states = ArraySeq(VulkanCull.None, VulkanCull.Back).map(cull => VulkanPipelineState(cull = cull))
      val kept = program.pipeline(states(0), formats)
      val next = program.remade(stagesOf(cornersProgram[CornersPush](color = "result = color.bgra;")))
      assert(next.pipelines.map(_.state) == states.take(1) && next.pipelines.map(_.targets) == ArraySeq(formats))
      val late = program.pipeline(states(1), formats)
      val before = ArraySeq(kept.handle, late.handle)
      program.become(next)
      assert(program.pipelines.size == 2 && (program.pipeline(states(0), formats) eq kept) && (program.pipeline(states(1), formats) eq late))
      assert(ArraySeq(kept.handle, late.handle).intersect(before).isEmpty && kept.handle != late.handle)
    }
  }

  deviceTest("stages that do not fit what the program is used with are refused beside it, and it stays as it was") {
    withScope { scope =>
      val sums = scope(new VulkanBuffer[Int]("test/sums", 1))
      val program = scope(computeProgram(pushing[CountPush]("push.sums.at[0] = push.value;")))
      device.queue.run("test/push")(_.writes(sums).compute("test") { commands =>
        commands.bind(program)
        commands.push(CountPush(sums.output, 1))
      })
      val drawing = scope(cornersProgram[CornersPush]())
      drawing.pipeline(VulkanPipelineState(), formats)
      device.queue.flush().await()
      val (stages, live) = (program.stages, device.lifetimes.live.size)

      def refused(program: VulkanProgram, stages: ArraySeq[VulkanSpirv]): String =
        intercept[IllegalArgumentException](program.remade(stages)).getMessage.nn.stripPrefix("requirement failed: ")

      assert(refused(program, stagesOf(computeProgram(pushing[ChainPush]("push.sums.at[0] = push.own.count;")))).startsWith(
        "test/program: test.comp: CountPush is not what the shader takes"))
      assert(refused(program, drawing.stages) == "test/program is a program of test.comp, and is to become a program of corners.vert and corners.frag")
      val twoColors = stagesOf(cornersProgram[CornersPush](color = "result = color; second = color;",
        header = "layout(location = 0) out vec4 result; layout(location = 1) out vec4 second;"))
      assert(refused(drawing, twoColors).contains("writes a colour at the location 1, and the pass has 1: Rgba8"))
      assert(program.stages eq stages)
      assert(device.lifetimes.live.size == live)
    }
  }

  deviceTest("a program that is closed becomes nothing, and what it was to become is freed") {
    withScope { scope =>
      val program = computeProgram("layout(local_size_x = 1) in; void main() {}")
      val live = device.lifetimes.live.size
      val next = program.remade(program.stages)
      program.close()
      device.queue.flush().await()
      program.become(next)
      assert(next.isClosed && device.lifetimes.live.size == live - 1 && program.scope.resources.isEmpty)
    }
  }
}
