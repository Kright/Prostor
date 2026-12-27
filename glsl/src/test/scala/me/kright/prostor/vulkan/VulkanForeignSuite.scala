package me.kright.prostor.vulkan

import me.kright.gametools.util.{CloseableScope, closeOnFailure, withLock}
import me.kright.prostor.vulkan.VulkanTestData.withScope
import org.lwjgl.vulkan.VK10.{VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT, VK_IMAGE_USAGE_SAMPLED_BIT}
import org.lwjgl.vulkan.VK12.VK_API_VERSION_1_2

import java.util.concurrent.CountDownLatch
import scala.collection.immutable.ArraySeq

/** The wrapper on an instance, a device, a queue and images that a program with an engine of its own has made. */
class VulkanForeignSuite extends VulkanDrawSuite {
  private val size = 16
  private val drawnInto = VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT | VK_IMAGE_USAGE_SAMPLED_BIT

  /** the card of the test as the host's instance knows it */
  private def cardOf(instance: VulkanInstance, card: VulkanPhysicalDevice): VulkanPhysicalDevice =
    instance.devices.find(_.uuid.equals(card.uuid)).get

  /** closed by the test: what the wrapper has made first, then what the host has, whose close throws what the layer said */
  private def onHost[T](card: VulkanPhysicalDevice, validation: VulkanValidation = VulkanValidation.Core, leftOut: Set[FeatureBit] = Set.empty)
                       (body: (CloseableScope, VulkanInstance, VulkanHostDevice) => T): T = {
    val scope = new CloseableScope
    val result = scope.closeOnFailure(onHostIn(scope, card, validation, leftOut)(body))
    scope.close()
    result
  }

  private def onHostIn[T](scope: CloseableScope, card: VulkanPhysicalDevice, validation: VulkanValidation, leftOut: Set[FeatureBit])
                         (body: (CloseableScope, VulkanInstance, VulkanHostDevice) => T): T = {
    val hostInstance = scope(new VulkanHostInstance)
    val instance = scope(VulkanInstance.foreign(hostInstance.vk, validation))
    val physical = cardOf(instance, card)
    val host = scope(new VulkanHostDevice(hostInstance, physical.vk, physical.features, leftOut))
    body(scope, instance, host)
  }

  private def wrap(instance: VulkanInstance, host: VulkanHostDevice): VulkanDevice =
    VulkanDevice.foreign(instance, host.queue, host.family, host.lock, host.enabled)

  cardTest("two layers of a host's image are drawn in one pass over what it holds, in whatever use it arrives and leaves; closing ours leaves theirs") { card =>
    onHost(card) { (scope, instance, host) =>
      val device = wrap(instance, host)
      val eyes = for (rest <- Seq(VulkanImageUse.ColorTarget, VulkanImageUse.Sampled, VulkanImageUse.CopySource)) yield {
        val theirs = scope(new VulkanHostImage(host, size, layers = 2, rest, drawnInto))
        theirs.fill(0f, 0f, 1f)
        drawEyes(theirs, rest)(using device)
        assert(device.lifetimes.waitingCount == 0)
        theirs
      }
      assertDrawn(eyes.head)
      eyes.head.fill(1f, 1f, 1f)

      device.close()
      instance.close()
      eyes.tail.foreach(assertDrawn)
      for (pixels <- eyes.head.read()) assert(pixels.all.forall((x, y) => pixels.rgba(x, y) == Seq(255, 255, 255, 255)))
    }
  }

  /** the upper half by one list, the lower by the next */
  private def drawEyes(theirs: VulkanHostImage, rest: VulkanImageUse)(using VulkanDevice): Unit = withScope { scope =>
    val shifted = "vec4(corner.x + gl_ViewIndex, corner.y, corner.z, corner.w)"
    val program = scope(cornersProgram[CornersPush](place = shifted, color = "result = vec4(color.r, gl_ViewIndex, 0.0, 1.0);"))
    val info = VulkanImageInfo("host/eyes", VulkanFormat.Rgba8, theirs.size, theirs.size, layers = theirs.layers, target = true)
    val eyes = scope(VulkanImage.foreign(info, theirs.handle, rest))
    val pass = passInto("eyes", eyes.whole, VulkanLoad.Keep)
    val pipeline = program.pipeline(opaque, pass)
    device.queue.run("test/upper")(_.render(pass)(render => ()))
    val tickets = for ((bottom, top) <- Seq((0f, 1f), (-1f, 0f))) yield {
      device.queue.run("test/eyes")(list => list.render(pass)(render => draw(list, render, pipeline)(quad(-1f, bottom, 0f, top, red))))
    }
    program.close()
    eyes.close()
    tickets.last.await()
  }

  private def assertDrawn(theirs: VulkanHostImage): Unit = {
    val Seq(left, right) = theirs.read()
    for ((x, y) <- left.all) {
      assert(left.rgba(x, y) == (if (x < size / 2) Seq(255, 0, 0, 255) else Seq(0, 0, 255, 255)), s"at $x, $y")
      assert(right.rgba(x, y) == (if (x < size / 2) Seq(0, 0, 255, 255) else Seq(255, 255, 0, 255)), s"at $x, $y")
    }
  }

  cardTest("the queue is shared: ours waits for the lock while the host holds it, in a submit and in the close, and both submit at once") { card =>
    onHost(card) { (_, instance, host) =>
      val device = wrap(instance, host)
      assert(device.queue.lock eq host.lock)
      val threads = new VulkanTestThread("a host that submits")((1 to 50).foreach(_ => host.run((_, _) => ())))
      (1 to 50).foreach(_ => device.queue.run("test/both")(_ => ()))
      threads.join()

      for (use <- Seq[() => Any](() => device.queue.run("test/waits")(_ => ()), () => device.close())) {
        val owner = Thread.currentThread()
        val held = new CountDownLatch(1)
        val holder = new VulkanTestThread("a host that holds the lock")(host.lock.withLock {
          held.countDown()
          val deadline = System.nanoTime() + 5_000_000_000L
          while (!host.lock.hasQueuedThread(owner) && System.nanoTime() < deadline) Thread.onSpinWait()
          assert(host.lock.hasQueuedThread(owner), "the queue was used without the lock")
          host.run((_, _) => ())
        })
        held.await()
        use()
        holder.join()
      }
    }
  }

  cardTest("a device has what its host names: what a program needs beside it, and what is named and not there, is refused by name") { card =>
    onHost(card) { (_, instance, host) =>
      val physical = cardOf(instance, card)
      def refusal(enabled: Set[VulkanFeature], needs: VulkanNeeds = VulkanNeeds(), family: Int = host.family): String =
        intercept[VulkanException](VulkanDevice.foreign(instance, host.queue, family, host.lock, enabled, needs)).getMessage.nn

      val named = host.enabled - VulkanFeature.DrawIndirectFirstInstance
      val device = VulkanDevice.foreign(instance, host.queue, host.family, host.lock, named)
      assert(device.features == named && !device.has(VulkanFeature.DrawIndirectFirstInstance))
      device.close()

      val needs = VulkanNeeds(features = Set(VulkanFeature.DrawIndirectFirstInstance), extensions = ArraySeq("VK_KHR_ray_tracing_pipeline"))
      assert(refusal(named, needs) == s"the foreign device on $physical: no `drawIndirectFirstInstance`, the program needs " +
        "VulkanFeature.DrawIndirectFirstInstance; no `VK_KHR_ray_tracing_pipeline`, the program needs this extension")
      // the instance has no extension of a surface
      assert(refusal(host.enabled + VulkanFeature.Swapchain) ==
        s"the foreign device on $physical: no `VK_KHR_swapchain`, though VulkanFeature.Swapchain is in `enabled`")
      assert(refusal(host.enabled, family = 77) == s"the foreign device on $physical: its queue is of the family 77, which is not for graphics and compute")

      if (physical.features.contains(VulkanFeature.MemoryBudget)) withScope { scope =>
        val forgetful = scope(new VulkanHostDevice(host.instance, physical.vk, host.enabled - VulkanFeature.MemoryBudget))
        val refused = intercept[VulkanException](VulkanDevice.foreign(instance, forgetful.queue, forgetful.family, forgetful.lock, host.enabled))
        assert(refused.getMessage.nn.endsWith(": no `VK_EXT_memory_budget`, though VulkanFeature.MemoryBudget is in `enabled`"))
      }
      val ofAnother = intercept[VulkanException](VulkanDevice.foreign(card.instance, host.queue, host.family, host.lock, host.enabled))
      assert(ofAnother.getMessage == "the foreign device was made of another instance")
    }
  }

  cardTest("a needed feature the host has forgotten is told by the layer alone: when the device is wrapped, when it is used, or never") { card =>
    val told = for ((bit, _) <- VulkanNeeds.always) yield onHost(card, leftOut = Set(bit)) { (_, instance, host) =>
      def isTold(use: => Unit): Boolean = try {
        use
        false
      } catch {
        case e: VulkanValidationException =>
          assert((e +: e.getSuppressed).exists(_.getMessage.nn.contains(bit.name)), bit.name)
          true
      }
      var device: VulkanDevice | Null = null
      val step = if (isTold { device = wrap(instance, host) }) "wrapped" else if (isTold(useAll(using device.nn))) "used" else "never"
      if (step != "wrapped") device.nn.close()
      isTold(host.instance.messages.throwKept())
      bit.name -> step
    }
    def toldWhen(step: String): Set[String] = told.collect { case (name, `step`) => name }.toSet
    assert(toldWhen("never") == Set("descriptorIndexing", "shaderSampledImageArrayDynamicIndexing", "shaderStorageImageArrayDynamicIndexing"))
    // some drivers get the memory of a new device with the flag for addresses, others at the first buffer
    assert(toldWhen("wrapped") - "bufferDeviceAddress" == Set("descriptorBindingPartiallyBound", "descriptorBindingUpdateUnusedWhilePending",
      "descriptorBindingSampledImageUpdateAfterBind", "descriptorBindingStorageImageUpdateAfterBind", "timelineSemaphore"))
  }

  private def useAll(using VulkanDevice): Unit = withScope { scope =>
    val sampling = scope(cornersProgram[TexturePush](
      color = "if (gl_ViewIndex > 1) discard; result = texture(sampler2D(textures[nonuniformEXT(push.picture)], samplers[push.near]), gl_FragCoord.xy);"))
    val store = scope(computeProgram(pushing[StorePush]("imageStore(storages[push.to], ivec2(0), vec4(1.0));")))
    val picture = target(scope, "test/picture", layers = 2)
    val source = target(scope, "test/source")
    val stored = scope(new VulkanImage(VulkanImageInfo("test/stored", VulkanFormat.Rgba8, 16, 16, storage = true)))
    val pass = passInto("test/pass", picture.whole)
    device.queue.run("test/use") { list =>
      list.writes(stored.whole).compute("store") { compute =>
        compute.bind(store)
        compute.push(StorePush(source.whole.texture, stored.whole.storage))
        compute.dispatch(1, 1, 1)
      }
      list.render(pass) { render =>
        render.bind(sampling.pipeline(opaque, pass))
        render.push(TexturePush(list.write(6)(i => everywhere(red)(i)), stored.whole.texture, device.samplers(VulkanSamplerInfo())))
        render.draw(6)
      }
    }.await()
  }

  cardTest("what the layer says is thrown here if the host shares it, and is heard by the host alone if not") { card =>
    for (validation <- Seq(VulkanValidation.Core, VulkanValidation.Off)) onHost(card, validation) { (_, instance, host) =>
      val device = wrap(instance, host)
      VulkanInvalidUse.bufferOfNoBytes(device)
      if (validation == VulkanValidation.Core) intercept[VulkanValidationException](device.close()) else device.close()
      intercept[VulkanValidationException](host.instance.messages.throwKept())
    }
  }

  cardTest("an instance that is too old, or whose layer nobody could hear, is refused by name") { _ =>
    withScope { scope =>
      val old = scope(new VulkanHostInstance(version = VK_API_VERSION_1_2))
      assert(intercept[VulkanException](VulkanInstance.foreign(old.vk)).getMessage ==
        "the foreign instance was made for Vulkan 1.2.0, `apiVersion` of its VkApplicationInfo must be 1.3 at least")
      val mute = scope(new VulkanHostInstance(extensions = ArraySeq.empty))
      assert(intercept[VulkanException](VulkanInstance.foreign(mute.vk, VulkanValidation.Core)).getMessage ==
        "the foreign instance was made without VK_EXT_debug_utils, so nothing here would hear its validation layer")
      val instance = scope(VulkanInstance.foreign(mute.vk))
      assert(!instance.hasDebugUtils && instance.devices.forall(!_.features.contains(VulkanFeature.DebugUtils)))
    }
  }
}
