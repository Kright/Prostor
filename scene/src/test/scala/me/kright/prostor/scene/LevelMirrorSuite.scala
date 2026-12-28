package me.kright.prostor.scene

import me.kright.gametools.pga3d.geom.Pga3dViewWindow
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.importer.MeshShapes
import me.kright.prostor.model.*
import me.kright.prostor.scene.mirror.LevelView
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.VulkanDevice
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}

import scala.collection.immutable.ArraySeq

/** the parameters of a pool that shows what the level mirror does, green where that is nothing */
final case class PoolOwn(views: GpuAddress[LevelView]) derives GpuStruct


class LevelMirrorSuite extends SceneSuite {
  private val pool: MaterialType[PoolOwn] = MaterialType("pool",
    """Surface surface(SurfacePoint at, MaterialRow row, PoolOwn own) {
      |  Surface s = standardSurface(at, row);
      |  vec4 seen = levelMirrored(own.views, at.place, at.toEye, at.normal, 0.0);
      |  s.emission = seen.rgb + vec3(0.0, 500.0, 0.0) * (1.0 - seen.a);
      |  s.color = vec3(0.0);
      |  s.specular = 0.0;
      |  return s;
      |}
      |""".stripMargin, uses = ArraySeq(LevelMirror.glsl))((_, _) => PoolOwn(GpuAddress(0)))
  private val (width, height) = (320, 200)
  private val level = -1.0
  private val red = LinearColor(1, 0, 0)

  private def withPool[T](body: Scene => T)(using VulkanDevice): T = {
    withScene(new PlainEnvironment(Radiance(0, 0, 100), Radiance(0, 0, 100), DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(0, 0, 0))), new OneVersion(0), pool) { scene =>
      val floor = scene.load(Model(MeshShapes.terrain(cells = 1, -30, -30, 60, (_, _) => 0.0), Material("pool", slot = MaterialSlot("pool", Map.empty, Map.empty))))
      scene.change(floor.parameters("pool", pool), PoolOwn(scene.mirrors.level.address))
      val laid = scene.add(floor, Placement.at(0, level, 0))
      scene.seenIn(laid, ViewKind.Display)
      body(scene)
    }
  }

  private val eye = Pga3dPoint(0.3, 1, 0)
  private val viewpoint = {
    val camera = Camera(eye, forward = Pga3dVector(0.1, -0.25, -1), up = Pga3dVector(0.05, 1, 0), Pga3dViewWindow.symmetric(0.8, width.toDouble / height))
    Viewpoint(eye, ArraySeq(ViewGroup(camera, 0, 0, width, height)))
  }

  private def ball(scene: Scene, x: Double, y: Double, z: Double): SceneNode =
    scene.add(scene.load(Model(TestShapes.sphere(rings = 32), glowing("ball", color = red))), Placement.at(x, y, z))

  deviceTest("where it lies the eye sees a thing as if there was another one, as deep under it as that is high") {
    withPool { scene =>
      ball(scene, 0.8, 0.9, -7)
      scene.mirrors.level.height = level
      scene.mirrors.level.scale = 1
      val seen = drawnWithMirrors(scene, viewpoint).save("level-mirror")
      val camera = viewpoint.groups(0).cameras(0)
      def at(y: Double): (Int, Int) = {
        val place = camera.placeOf(Pga3dPoint(0.8, y, -7)).get
        ((place.x * width).toInt, (place.y * height).toInt)
      }
      val inMirror = seen.nits(at(2 * level - 0.9)._1, at(2 * level - 0.9)._2)
      val under = seen.nits(at(2 * level - 0.9 - 1.3)._1, at(2 * level - 0.9 - 1.3)._2)
      info(s"$inMirror, below it $under")
      assert(Math.abs(inMirror.r / glow - 1) < 0.05 && inMirror.g < 1)
      assert(under.r < 1 && under.g > 450, "the sky is left to the material")
    }
  }

  deviceTest("without a height it draws nothing and shows nothing, and so for an eye under it") {
    withPool { scene =>
      ball(scene, 0.8, 0.9, -7)
      val off = drawnWithMirrors(scene, viewpoint)
      scene.mirrors.level.height = level
      assert(differing(off, drawnWithMirrors(scene, viewpoint)).nonEmpty)
      scene.mirrors.level.height = 5
      assert(differing(off, drawnWithMirrors(scene, viewpoint)).isEmpty)
      scene.mirrors.level.height = Double.NaN
      assert(differing(off, drawnWithMirrors(scene, viewpoint)).isEmpty)
    }
  }

  deviceTest("a thing under it is not seen in what is farther away") {
    withPool { scene =>
      scene.mirrors.level.height = level
      val alone = drawnWithMirrors(scene, viewpoint)
      ball(scene, 0.4, level - 1.2, -3)
      assert(differing(alone, drawnWithMirrors(scene, viewpoint)).isEmpty)
    }
  }
}
