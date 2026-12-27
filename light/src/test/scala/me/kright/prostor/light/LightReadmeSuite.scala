package me.kright.prostor.light

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dViewWindow}
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.model.*
import me.kright.prostor.scene.{LodByError, Scene, ShadowCuller, ShadowImage, TestScenes, TestShapes}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

class LightReadmeSuite extends VulkanGlslSuite {
  deviceTest("a hundred posts light a road and glow, the nearest by their lenses and the rest by points") {
    Using.resource(Arena.ofShared()) { arena =>
      given Arena = arena
      withScope { scope =>
        val environment = TestNight.clear
        val picture = scope(new HdrPicture("main", width = 640, height = 400))
        picture.exposure = Exposure.ofEv100(4)
        val viewpoint = Viewpoint(Camera(TestScenes.at(0, 2, -20).pose, fovY = 1, aspect = 1.6), picture)
        val down = Pga3dRotor.rotation(from = Pga3dVector(0, 0, 1), to = Pga3dVector(0, -1, 0))
        val places = FlatArray.from(ArraySeq.tabulate(100)(i => Placement(Pga3dTranslator.addVector(Pga3dVector(20 * (i % 2) - 10, 8, 10 * i)).geometric(down), scale = 0.15)))
        val post = Model(TestShapes.sphere(rings = 16), Material("glass", emission = LinearColor.white))
        def glow(direction: Pga3dVector): Double = 4000 * direction.z * direction.z + 50

        val bulb = Lamp(Beam.around(glow), LampColor.ofKelvin(3000), reach = 30)
        val scene = scope(new Scene(glsl, environment, HdrPicture.formats(), new LodByError(pixels = 1), lighting = LampLighting))
        val pictures = scope(new BeamPictures)
        val farLamps = scope(new FarLamps(glsl, environment))
        val lamps = new FrameLamps
        val posts = scene.add(scene.load(post), places)
        val lens = scene.lens(posts, lamp = 0)
        for (i <- 0 until posts.standCount) lamps.still.put(i, bulb, posts.inWorld(i).pose)

        val road = SolidMesh.box("road", Pga3dAABB(Pga3dPoint(-20, -1, -50), Pga3dPoint(20, 0, 1000)))
        scene.add(scene.load(Model(road, Material("asphalt", baseColor = LinearColor(0.1, 0.1, 0.1), roughness = 0.9))), Pga3dMotor.id)

        val frames = scope(new VulkanFrames())
        frames.await()
        frames.frame { list =>
          lamps.write(list, viewpoint, posts.standCount)(i => LampRow.of(bulb, pictures(bulb.beam), posts.inWorld(i), lens))
          val draws = scene.prepass(list, scene.select(list, viewpoint), picture)
          scene.opaque(list, draws, lamps)
          farLamps.draw(list, draws, lamps)
          picture.resolve(list)
        }
        val seen = HdrTestPixels.of(picture).save("far_lamps")
        assert(seen.all.count((x, y) => seen.nits(x, y).g > 20) > 100)
        assert(seen.all.count((x, y) => y > 220 && seen.nits(x, y).g > 0.3) > 10_000)
      }
    }
  }

  deviceTest("a post stands in the light of a lantern and of a headlamp, and the car of that one casts no shadow in it") {
    Using.resource(Arena.ofShared()) { arena =>
      given Arena = arena
      withScope { scope =>
        val picture = scope(new HdrPicture("main", width = 640, height = 400))
        picture.exposure = Exposure.ofEv100(4)
        val viewpoint = Viewpoint(Camera(Pga3dPoint(0, 12, -10), Pga3dVector(0, -1, 1), up = Pga3dVector(0, 1, 0), Pga3dViewWindow.symmetric(1.0, 1.6)), picture)
        val scene = scope(new Scene(glsl, TestNight.clear, HdrPicture.formats(), new LodByError(pixels = 1), lighting = LampLighting))
        scene.prepare(ShadowImage.formats)
        val road = SolidMesh.box("road", Pga3dAABB(Pga3dPoint(-50, -1, -50), Pga3dPoint(50, 0, 50)))
        scene.add(scene.load(Model(road, Material("asphalt", baseColor = LinearColor(0.3, 0.3, 0.3), roughness = 1))), Pga3dMotor.id)
        val post = SolidMesh.box("post", Pga3dAABB(Pga3dPoint(-0.3, 0, -0.3), Pga3dPoint(0.3, 3, 0.3)))
        scene.add(scene.load(Model(post, Material("post"))), Pga3dMotor.id)
        val body = SolidMesh.box("car", Pga3dAABB(Pga3dPoint(-1, 0, -2), Pga3dPoint(1, 1.5, 2)))
        val car = scene.add(scene.load(Model(body, Material("car"))), TestScenes.at(-6, 0, 0))

        val culler = scope(new ShadowCuller(glsl))
        val boxes = scope(new PreciseBoxes)
        val maps = scope(new LampMaps(scene, scope(new MapRowPlacer(glsl)), LampShadows(), boxes))
        val aroundPost = Pga3dAABB(Pga3dPoint(-2, -0.1, -1), Pga3dPoint(1, 3, 1))
        val lamps = new FrameLamps
        val lamp = Lamp(Beam.point(3000), LampColor.white, reach = 40)
        val places = ArraySeq(Placement.at(6, 5, 0), Placement.at(-6, 1, 0))
        for ((place, i) <- places.zipWithIndex) lamps.still.put(i, lamp, place.pose)
        maps.except(number = 1, scene.groupOf(car))

        def nits(at: Pga3dPoint, number: Int, shadows: LampMaps | Null): Double = {
          device.queue.run("test/road") { list =>
            val seen = scene.select(list, viewpoint)
            val draws = culler.begin(list, seen)
            boxes.ask(Placement.id, aroundPost, priority = 0)
            maps.plan(list, seen, lamps, draws)
            culler.cull(list, draws)
            maps.draw(list)
            maps.write(list, seen)
            lamps.write(list, viewpoint, places.size, maps = shadows)(i => LampRow.of(lamp, BeamPictures.none, places(i), SeenArea.none, factor = if (i == number) 1 else 0))
            val opaque = scene.prepass(list, seen, picture)
            scene.opaque(list, opaque, lamps)
            picture.resolve(list)
          }
          val seenAt = TestCameras.pictured(viewpoint.groups(0).cameras(0), at)
          HdrTestPixels.of(picture).nits((seenAt.x * 640).toInt, (seenAt.y * 400).toInt).g
        }

        def share(at: Pga3dPoint, number: Int): Double = nits(at, number, maps) / nits(at, number, null)

        assert(share(Pga3dPoint(-1.5, 0, 0), number = 0) < 0.01)
        assert(boxes.lamps.count > 0)
        assert(share(Pga3dPoint(3, 0, 0), number = 1) < 0.01)
        assert(share(Pga3dPoint(3, 0, 3), number = 1) > 0.99)
      }
    }
  }

  deviceTest("a ball casts a shadow onto the wall behind it, and does not where the sun has no maps") {
    Using.resource(Arena.ofShared()) { arena =>
      given Arena = arena
      withScope { scope =>
        val environment = new TestSuns(ArraySeq(TestSuns.sun(Pga3dVector(1, 0, -1))))
        val picture = scope(new HdrPicture("main", width = 640, height = 400))
        val viewpoint = Viewpoint(Camera(TestScenes.at(0, 0, -10).pose, fovY = 1, aspect = 1.6), picture)

        val scene = scope(new Scene(glsl, environment, HdrPicture.formats(), new LodByError(pixels = 1), lighting = LampLighting))
        scene.prepare(ShadowImage.formats)
        val culler = scope(new ShadowCuller(glsl))
        val boxes = scope(new PreciseBoxes)
        val sun = scope(new SunMaps(scene, SunShadows(side = 1024), boxes))
        val lamps = new FrameLamps
        scene.add(scene.load(Model(TestShapes.wall(side = 30), Material("wall"))), TestScenes.at(0, 0, 3))
        val ball = scene.add(scene.load(Model(TestShapes.sphere(rings = 32), Material("ball"))), TestScenes.at(0, 0, 0))
        val box = Pga3dAABB(Pga3dPoint(-5, -1, -1), Pga3dPoint(5, 1, 5))

        def draw(list: VulkanCommandList, shadows: SunMaps | Null): Unit = {
          val seen = scene.select(list, viewpoint)
          val maps = culler.begin(list, seen)
          boxes.ask(ball, box)
          sun.plan(list, seen, maps)
          culler.cull(list, maps)
          sun.draw(list)
          sun.write(list, seen)
          lamps.write(list, viewpoint, count = 0, sun = shadows)(_ => throw new IllegalStateException)
          val draws = scene.prepass(list, seen, picture)
          scene.opaque(list, draws, lamps)
          picture.resolve(list)
        }

        /** on the wall, `x` metres to the left of its middle */
        def nits(shadows: SunMaps | Null)(x: Double): Double = {
          device.queue.run("test/wall")(draw(_, shadows))
          HdrTestPixels.of(picture).nits((320 - x / 13 * 200 / Math.tan(0.5)).round.toInt, 200).g
        }

        assert(nits(null)(-3) > 100 && nits(sun)(-3) == 0)
        assert(boxes.sides.nonEmpty)
        assert(nits(null)(3) > 100 && Math.abs(nits(sun)(3) / nits(null)(3) - 1) < 0.01)
      }
    }
  }
}
