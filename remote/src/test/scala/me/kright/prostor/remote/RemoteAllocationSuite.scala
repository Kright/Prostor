package me.kright.prostor.remote

import me.kright.prostor.vulkan.VulkanAllocationTests

import scala.util.Using

class RemoteAllocationSuite extends RemoteAppTests, VulkanAllocationTests {
  cardTest("a turn of the loop with the door open and nobody at it allocates nothing") { card =>
    Using.resource(headlessApp(card, frames = 1, width = 16, height = 16)) { app =>
      val remote = app.scope(new RemoteServer(app, port = 0))
      requireQuiet(_ => remote.answer(waitS = 0))
    }
  }
}
