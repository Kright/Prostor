package me.kright.prostor.tracks

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.TestCameras
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.VulkanAllocationTests

class GroundTracksAllocationSuite extends SceneSuite, VulkanAllocationTests {
  import TestTrack.*

  deviceTest("frames in which four wheels slide and stop, and old tracks go, allocate less than a kilobyte for each new piece of 15 metres") {
    withScene(dark, new OneVersion(0)) { scene =>
      val tracks = new GroundTracks(scene, TrackKind.wet.copy(seconds = 20), metres = 400)
      val sources = Array.fill(4)(tracks.source())
      val viewpoint = TestCameras.cockpit(Placement.at(0, 1.2, 0).pose, width = 64, height = 40)
      val metres = 0.21
      val framesOfPiece = (15 / (metres * sources.length)).toInt
      var frame = 0
      try requireAtMost(1024 / framesOfPiece) { _ =>
        frame += 1
        var i = 0
        while (i < sources.length) {
          val angle = metres * frame / (4 + i)
          sources(i).touch(Pga3dPoint((4 + i) * Math.cos(angle), 0, (4 + i) * Math.sin(angle)), up, 0.2, if (frame % 90 < 70) 0.8 else 0)
          i += 1
        }
        tracks.advance(1.0 / 60)
        device.queue.run("test/frame")(scene.select(_, viewpoint)).await()
      } finally tracks.close()
    }
  }
}
