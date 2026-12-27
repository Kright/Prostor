package me.kright.prostor.view

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.ThreadAllocations
import me.kright.prostor.vulkan.{VulkanAllocationTests, VulkanCommandList, VulkanGlslSuite}

import scala.collection.immutable.ArraySeq

class LinesAllocationSuite extends VulkanGlslSuite, VulkanAllocationTests {
  deviceTest("three thousand lines, other ones every frame, allocate nothing beside the view of the display") {
    withScope { scope =>
      val picture = scope(new HdrPicture("test", width = 16, height = 16))
      val lines = scope(new Lines(glsl, hidden = 0.2))
      val viewpoint = Viewpoint(Camera(Pga3dMotor.id, fovY = 1, aspect = 1), picture)

      def bytesOf(record: (VulkanCommandList, Int) => Unit): Long = ArraySeq.tabulate(200) { _ =>
        ThreadAllocations.during(for (frame <- FastRange(100)) {
          device.queue.run("test/frame") { list =>
            list.render(picture.cleared)(_ => ())
            record(list, frame)
          }.await()
        }) / 100
      }.min

      val ofLines = bytesOf { (list, frame) =>
        lines.clear()
        for (i <- FastRange(3000)) lines.add(Pga3dPoint(i, frame, 9), Pga3dPoint(0, i, 9), LineColor.red.withOpacity(0.5), width = 1.5)
        lines.draw(list, viewpoint, picture)
      }
      val ofView = bytesOf((list, _) => viewpoint.groups(0).write(list, viewpoint.origin, picture))
      info(s"bytes a frame: $ofLines, of the view $ofView")
      assert(ofLines <= ofView && ofView < 2048)
    }
  }
}
