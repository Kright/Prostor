package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.GpuUntypedAddress

import java.lang.foreign.MemorySegment
import scala.collection.immutable.ArraySeq

class SceneLightingSuite extends SceneSuite {
  private val eye = Pga3dPoint(0, 0, 0)
  private val viewpoint = looking(eye, 320, 80)
  private val states = ArraySeq(
    Material("opaque", baseColor = LinearColor(0.5, 0.4, 0.3)),
    Material("cut-out", MaterialState.CutOut(0.5), roughness = 0.4),
    Material("blended", MaterialState.Blended, opacity = 0.5, roughness = 0.3),
    Material("glass", transmission = 0.75, roughness = 0.2),
    Material("marking", MaterialState.Marking(), opacity = 0.75, roughness = 0.6))

  /** without a sky */
  private final class TwoSuns(first: Double, second: Double) extends Environment {
    override val glsl: GlslPiece = dark.glsl

    override def lights: ArraySeq[DirectionalLight] = ArraySeq(
      DirectionalLight(Pga3dVector(0.4, 0.8, -0.45).normalizedByNorm, Illuminance(60_000 * first, 56_000 * first, 50_000 * first)),
      DirectionalLight(Pga3dVector(-0.7, 0.1, -0.7).normalizedByNorm, Illuminance(20_000 * second, 30_000 * second, 50_000 * second)))

    override def below: Environment | Null = dark

    override def write(list: VulkanCommandList, viewpoint: Viewpoint): GpuUntypedAddress = dark.write(list, viewpoint)
  }

  private def row(scene: Scene): Unit = {
    for ((material, i) <- states.zipWithIndex) scene.add(scene.load(Model(TestShapes.sphere(rings = 24), material)), ahead(6, x = 1.8 * i - 2.7))
  }

  /** of the middle of a sphere, by pixels */
  private def columnOf(i: Int): Double = 160 - pixelsOfMetre(80, 6, fovY = 0.8) * (1.8 * i - 2.7)

  private def lit(environment: Environment, light: TestLight, lampOf: String = "vec3(1.0)", isWritten: Boolean = false)(fill: Scene => Unit)
                 (using VulkanDevice): HdrTestPixels = withScope { scope =>
    val lighting = new TestLighting(lampOf)
    val scene = scope(new Scene(glsl, environment, HdrPicture.formats(), new OneVersion(0), room = small, lighting = lighting))
    fill(scene)
    withPicture(viewpoint) { picture =>
      val buffer = scope(new VulkanBuffer[TestLight]("test/light", 1))
      device.queue.run("test/lit") { list =>
        val ofFrame = {
          if (!isWritten) new TestFrameLight(lighting, list.write(light))
          else {
            list.copy(MemorySegment.ofArray(Array(light.firstShare, light.secondShare, light.lamps)), buffer, first = 0)
            new TestFrameLight(lighting, buffer.address, buffer)
          }
        }
        val seen = scene.select(list, viewpoint)
        val draws = scene.prepass(list, seen, picture)
        scene.opaque(list, draws, ofFrame)
        assert(ofFrame.bracketCount == 1)
        scene.blended(list, draws, ofFrame)
        assert(ofFrame.bracketCount == (if (draws.blended.size > 0) 2 else 1))
        picture.resolve(list)
      }
      HdrTestPixels.of(picture)
    }
  }

  deviceTest("a share of each directional light gets to all that is drawn, glass and markings too, as if that light were weaker") {
    val whole = withScene(new TwoSuns(1, 1), new OneVersion(0))(scene => { row(scene); drawn(scene, viewpoint) })
    requireAlike(lit(new TwoSuns(1, 1), TestLight(1, 1, 0))(row), whole, "without shadows")
    for ((first, second) <- ArraySeq((0.5, 1.0), (1.0, 0.25), (0.0, 0.5))) {
      val weaker = withScene(new TwoSuns(first, second), new OneVersion(0))(scene => { row(scene); drawn(scene, viewpoint) })
      val shadowed = lit(new TwoSuns(1, 1), TestLight(first.toFloat, second.toFloat, 0), isWritten = first == 0)(row)
      requireAlike(shadowed, weaker, s"$first and $second")
      for (i <- states.indices) assert(differing(shadowed, whole).count((x, _) => Math.abs(x + 0.5 - columnOf(i)) < 10) > 100, states(i).name)
    }
  }

  deviceTest("lamps light opaque things, cut-outs, glass and markings") {
    val seen = lit(dark, TestLight(1, 1, 1000))(row)
    val nits = states.indices.map(i => seen.nits(columnOf(i).toInt, 40).g)
    for ((found, expected) <- nits.zip(ArraySeq(1000.0, 1000.0, 500.0, 1000.0, 750.0))) assert(Math.abs(found / expected - 1) < 2e-3, nits.mkString(", "))
  }

  for (isMirrored <- ArraySeq(false, true)) {
    deviceTest(s"the triangle is that of the mesh whatever its normals say, towards the eye, and the place is where it is, mirrored: $isMirrored") {
      val seen = lit(dark, TestLight(1, 1, 1000), "(vec3(4.0) + vec3(place.xy, place.z * triangle.z) + triangle)") { scene =>
        val leaning = scene.live(TestShapes.wall(4), Material("wall", doubleSided = true), ahead(2))
        for (i <- 0 until leaning.positions.size) leaning.surface.setNormal(i, 0.6, 0.5, if (isMirrored) 0.6 else -0.6)
        scene.update(leaning)
      }
      val pixel = pixelsOfMetre(80, 2, fovY = 0.8)
      for ((x, y) <- ArraySeq((200, 30), (80, 70), (240, 5))) {
        val nits = seen.nits(x, y)
        assert(Math.abs(nits.r - 1000 * (4 - (x + 0.5 - 160) / pixel)) < 8 && Math.abs(nits.g - 1000 * (4 - (y + 0.5 - 40) / pixel)) < 8, s"$x, $y: $nits")
        assert(Math.abs(nits.b - 1000 * (4 - 2 - 1)) < 8, s"$x, $y: $nits")
      }
    }
  }

  deviceTest("light of a lighting the scene does not have is refused, and a scene with one asks for it") {
    def refusal(lighting: SceneLighting, light: VulkanCommandList => FrameLight): String = withScope { scope =>
      val scene = scope(new Scene(glsl, dark, HdrPicture.formats(), new OneVersion(0), room = small, lighting = lighting))
      scene.add(scene.load(Model(TestShapes.wall(1), Material("pane", MaterialState.Blended))), FlatArray.from(ArraySeq(ahead(3))))
      withPicture(viewpoint) { picture =>
        val messages = for (draw <- ArraySeq[(VulkanCommandList, SceneDraws, FrameLight) => Unit](scene.opaque(_, _, _), scene.blended(_, _, _))) yield {
          intercept[IllegalArgumentException](device.queue.run("test/refused") { list =>
            draw(list, scene.prepass(list, scene.select(list, viewpoint), picture), light(list))
          }).getMessage.nn
        }
        assert(messages.distinct.size == 1)
        messages.head
      }
    }

    assert(refusal(PlainLighting, list => new TestFrameLight(new TestLighting, list.write(TestLight(1, 1, 0)))) == "light is given to a scene that was made without a `lighting`")
    for (other <- ArraySeq[VulkanCommandList => FrameLight](_ => PlainLighting, list => new TestFrameLight(new TestLighting, list.write(TestLight(1, 1, 0))))) {
      assert(refusal(new TestLighting, other) ==
        "this scene was made with a `lighting`: `opaque` and `blended` are to be given what that has made for this list")
    }
  }
}
