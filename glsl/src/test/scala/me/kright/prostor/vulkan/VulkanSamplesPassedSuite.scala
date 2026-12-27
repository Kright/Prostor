package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

class VulkanSamplesPassedSuite extends VulkanDrawSuite {
  deviceTest("it is known of each question whether its draws have passed the depth; two eyes are asked at once, and one that nobody has asked is a no") {
    withScope { scope =>
      for (layers <- Seq(1, 2)) {
        val shown = if (layers == 1) "vec4(corner.x, corner.y, corner.z, corner.w)" else "vec4(corner.x + 2 * gl_ViewIndex, corner.y, corner.z, corner.w)"
        val program = scope(cornersProgram[CornersPush](place = shown, color = null))
        val depth = target(scope, "test/depth", VulkanFormat.D32Float, layers = if (layers == 1) 0 else layers)
        val pass = new VulkanRenderPass("asked", ArraySeq.empty, VulkanAttachment(depth.whole, far))
        var asked: VulkanSamplesPassed | Null = null
        device.queue.run("test/asked") { list =>
          val passed = scope(new VulkanSamplesPassed("test/passed", list, count = 6, layers))
          asked = passed
          assert(intercept[IllegalStateException](passed.await()).getMessage.nn.contains("its list is not submitted"))
          list.render(pass) { render =>
            val pipeline = program.pipeline(opaque, pass)
            def ask(number: Int)(corners: Seq[DrawCorner]): Unit = render.asking(passed, number)(draw(list, render, pipeline)(corners))

            ask(0)(quad(-1f, -1f, 0f, 1f, red, z = 0.5f))
            ask(1)(quad(-1f, -1f, 0f, 1f, red, z = 0.25f))
            ask(2)(quad(-1f, -1f, 1f, 1f, red, z = 0.25f))
            ask(3)(everywhere(red).grouped(3).flatMap(_.reverse).toSeq)
            // seen by the second eye alone
            ask(4)(quad(-3f, -1f, -2f, 1f, red, z = 0.75f))
            assert(intercept[IllegalArgumentException](ask(6)(everywhere(red))).getMessage.nn.contains("the question 6 of test/passed"))
          }
        }
        assert(asked.nn.await().toSeq == Seq(true, false, true, false, layers == 2, false), layers)
      }
    }
  }

  deviceTest("questions for two eyes are refused in a pass of one") {
    withScope { scope =>
      val depth = target(scope, "test/depth", VulkanFormat.D32Float)
      device.queue.run("test/asked") { list =>
        val passed = scope(new VulkanSamplesPassed("test/passed", list, count = 1, layers = 2))
        list.render(new VulkanRenderPass("asked", ArraySeq.empty, VulkanAttachment(depth.whole, far))) { render =>
          assert(intercept[IllegalArgumentException](render.asking(passed, 0)(())).getMessage.nn.contains("in the pass \"asked\" of 1 layers"))
        }
      }
    }
  }

  deviceTest("questions are made between the brackets of a list that is recorded, and asked in no other; a refusal leaves nothing open") {
    withScope { scope =>
      val depth = target(scope, "test/depth", VulkanFormat.D32Float)
      val pass = new VulkanRenderPass("asked", ArraySeq.empty, VulkanAttachment(depth.whole, far))
      val alive = device.lifetimes.live
      def refusalOf(use: => Any): String = intercept[IllegalStateException](use).getMessage.nn
      def made(list: VulkanCommandList): VulkanSamplesPassed = new VulkanSamplesPassed("test/passed", list, count = 1)

      val list = scope(device.queue.begin("test/list"))
      list.render(pass)(_ => assert(refusalOf(made(list)).contains("inside the bracket \"asked\" only its own commands are recorded")))
      val ended = scope(device.queue.record("test/ended")(_ => ()))
      assert(refusalOf(made(ended)) == "the list \"test/ended\" is Recorded, nothing more is recorded into it")
      assert(device.lifetimes.live.corresponds(alive)(_ eq _))

      val other = scope(device.queue.begin("test/other"))
      val passed = scope(made(other))
      list.render(pass) { render =>
        assert(refusalOf(render.asking(passed, 0)(())) == "the list \"test/list\" asks test/passed, which was made for another list")
      }
    }
  }
}
