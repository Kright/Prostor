package me.kright.prostor.engine

import me.kright.prostor.vulkan.VulkanReadback

import java.lang.foreign.ValueLayout.JAVA_BYTE
import scala.util.Using

/** The light of the last frame, before the tone, as the GPU has it: equal for frames that are equal to the last bit. */
object LightBytes {
  def of(app: ProstorApp): Array[Byte] = {
    import app.given
    val light = app.picture.resolved.whole
    Using.resource(new VulkanReadback("test/light", light.bytes)) { readback =>
      app.device.queue.run("test/light")(_.read(light, readback))
      readback.await().toArray(JAVA_BYTE)
    }
  }
}
