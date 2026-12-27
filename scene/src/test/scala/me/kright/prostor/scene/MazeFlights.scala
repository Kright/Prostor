package me.kright.prostor.scene

import me.kright.gametools.pga3d.*
import me.kright.gametools.pga3d.geom.Pga3dViewWindow
import me.kright.prostor.view.*
import me.kright.prostor.scene.TestScenes.at
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

/** Frames of a [[TestMaze]] through which somebody flies. */
trait MazeFlights extends SceneSuite {
  protected val lods = new LodByError(pixels = 1.5, band = 0.25)

  /** @param pixels of each eye */
  protected type Shown = (pixels: ArraySeq[HdrTestPixels], seen: Culled)

  protected def frameOf(scene: Scene, viewpoint: Viewpoint, picture: HdrPicture)(using VulkanDevice): Shown = withScope { scope =>
    var readback: CulledReadback | Null = null
    device.queue.run("test/frame") { list =>
      val seen = scene.select(list, viewpoint)
      val draws = scene.prepass(list, seen, picture)
      scene.opaque(list, draws)
      scene.blended(list, draws)
      picture.resolve(list)
      readback = new CulledReadback(scope, list, seen, draws, CullView.ofDisplays(viewpoint))
    }
    (ArraySeq.tabulate(picture.layers)(HdrTestPixels.of(picture, _)), readback.nn.await())
  }

  protected def trianglesOf(culled: Culled)(using VulkanDevice): Long =
    culled.rows.flatMap(_.shown(hasCount)).map(command => command.indexCount.toLong / 3 * command.instanceCount).sum

  protected def slotsSeen(culled: Culled, list: Int = 0): Set[Int] = culled.chosen.indices.filter(culled.isSeen(list, _)).toSet

  protected def countSeen(culled: Culled): Int = (0 until culled.listCount).map(slotsSeen(culled, _).size).sum

  protected def canSkip(samples: Int)(using VulkanDevice): Boolean = samples == 1 || device.has(VulkanFeature.DepthResolveMinMax)

  protected def posed(place: Pga3dVector, yaw: Double): Pga3dMotor =
    Pga3dTranslator.addVector(place).geometric(Pga3dRotor(s = Math.cos(yaw / 2), xy = 0, xz = Math.sin(yaw / 2), yz = 0))

  /** Twenty frames: a head that turns by half a radian a frame, a jump, boards that go away and come back, things that come, move and leave.
   *
   * @param meshletTriangles as in [[TestMaze]] */
  protected def flight(samples: Int, eyes: Pga3dMotor => Viewpoint, meshletTriangles: Int = 0)(set: Scene => Unit)(using VulkanDevice): ArraySeq[Shown] = {
    withFlown(hasMeshlets = meshletTriangles > 0) { scene =>
      withScope { scope =>
        val maze = new TestMaze(scene, scope, meshletTriangles)
        set(scene)
        val viewpoints = ArraySeq.tabulate(20) { i =>
          val place = if (i < 6) Pga3dVector(0, 0, 0.1 * i) else if (i < 14) Pga3dVector(17, 0.5, -11) else Pga3dVector(-8, 0, 0.7 * i)
          eyes(posed(place, yaw = if (i < 8) 0.5 * i else if (i < 12) 4.0 else 0.03 * i))
        }
        val groups = viewpoints(0).groups
        val picture = scope(new HdrPicture("test", groups.map(group => group.x + group.width).max, groups.map(_.height).max, groups(0).cameras.size, samples))
        scene.prepare(picture.colorOverDepth.targets)
        viewpoints.zipWithIndex.map { (viewpoint, i) =>
          if (i == 3 || i == 10) scene.show(maze.boards(0), isShown = false)
          if (i == 5 || i == 12) scene.show(maze.boards(0), isShown = true)
          if (i == 7) scene.remove(maze.balls(2))
          if (i == 8) scene.add(maze.balls(0).parts(0).model, at(17, 0.5, -8))
          maze.move(i)
          frameOf(scene, viewpoint, picture)
        }
      }
    }
  }

  protected def oneDisplay(pose: Pga3dMotor): Viewpoint =
    Viewpoint(pose.origin, ArraySeq(ViewGroup(Camera(pose, fovY = 1.0, aspect = 1.5), x = 0, y = 0, width = 600, height = 400)))

  /** as of a headset, a metre apart */
  protected def twoEyes(pose: Pga3dMotor): Viewpoint = Viewpoint(pose.origin, ArraySeq(ViewGroup(ArraySeq(-0.5, 0.5).map { x =>
    Camera(pose.sandwich(Pga3dPoint(x, 0, 0)).toPointUnsafe, forward = pose.axisZ, up = pose.axisY, Pga3dViewWindow(left = -1, right = 1.1, bottom = -0.9, top = 0.8), near = 0.1)
  }, x = 0, y = 0, width = 300, height = 270)))

  protected def requireSamples(samples: Int)(using VulkanDevice): Unit = {
    val most = HdrPicture.samplesOn(device.physical, VulkanFormat.Rgba16Float).max
    assume(samples <= most, s"$device draws with $most samples at most")
  }

  private def withFlown[T](hasMeshlets: Boolean)(body: Scene => T)(using VulkanDevice): T =
    withScope { scope =>
      val scene = scope(new Scene(glsl, daylight, HdrPicture.formats(), lods, room = small, leastMeshlets = TestMeshlets.least, hasMeshlets = hasMeshlets))
      body(scene)
    }
}
