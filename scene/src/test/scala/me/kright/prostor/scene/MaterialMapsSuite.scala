package me.kright.prostor.scene

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.struct.{GpuStruct, GpuTexture, Pad}

import scala.collection.immutable.ArraySeq

final case class Spread(map: GpuTexture, pad: Pad[12] = Pad()) derives GpuStruct

class MaterialMapsSuite extends MaterialSuite {
  private val texels = 256
  private val step = 25
  /** each level is of one grey, brighter by `step` than the one before */
  private val levels = {
    val memory = ArraySeq.tabulate(9) { level =>
      val side = texels >> level
      StreamMemory.allocate(side * side, 4).fill((level * step).toByte)
    }
    new Texture(new TexelImage("levels", texels, texels, TexelFormat.Rgba8, srgb = false, memory), Wrap.Repeat, Wrap.Repeat, smooth = true)
  }

  /** emits its map from −2 to 3 along the wall, and where it has read it */
  private val spread: MaterialType[Spread] = MaterialType("spread",
    """Surface surface(SurfacePoint at, MaterialRow row, Spread own) {
      |  Surface s = standardSurface(at, row);
      |  s.emission = 1000.0 * vec3(sampled(own.map, vec2(5.0 * at.uv.x - 2.0, 0.5)).r, at.uv.x, 1.0);
      |  return s;
      |}""".stripMargin)((_, maps) => Spread(maps("map")))

  private def levelOf(nits: Radiance): Double = nits.r / glow * 255 / step

  deviceTest("a map is read at the level where a texel is a pixel, by a material that repeats it and by a type of one's own") {
    withDraws(dark, TestTypes.tinted) { draws =>
      val side = 128
      val camera = cameraOf(side, side)
      val standard = glowing("standard").copy(emissionMap = levels)
      val repeated = standard.copy(uv = UvTransform(rotation = 0.5, scale = Uv(4, 4)))
      val own = Material("own", slot = TestTypes.tintedSlot(1, 1, 1, levels))

      for (level <- 0 to 3) {
        val wallPixels = texels >> level
        val wall = TestShapes.wall(wallPixels / pixelsOfMetre(side, distance = 5))
        for ((material, more) <- ArraySeq(standard -> 0, repeated -> 2, own -> 0)) {
          val found = levelOf(drawn(draws, camera, side, side, samples = 1, draws.thing(wall, material, ahead(5))).nits(side / 2 + 1, side / 2 + 1))
          assert(Math.abs(found - (level + more)) < 0.1, s"${material.name}, $wallPixels pixels")
        }
      }
    }
  }

  deviceTest("a map of a type of one's own is read beyond its edges, and between its texels, as its texture says") {
    val greys = ArraySeq(20.0, 90.0, 160.0, 250.0)
    val memory = StreamMemory.allocate(4, 4)
    for ((grey, x) <- greys.zipWithIndex) memory.asSlice(4L * x, 4).fill(grey.toByte)
    val image = new TexelImage("greys", 4, 1, TexelFormat.Rgba8, srgb = false, ArraySeq(memory))

    withDraws(dark, spread) { draws =>
      for ((wrap, texelAt) <- ArraySeq[(Wrap, Int => Int)](Wrap.Clamp -> (Math.clamp(_, 0, 3)), Wrap.Repeat -> (Math.floorMod(_, 4)),
        Wrap.Mirror -> (x => { val at = Math.floorMod(x, 8); Math.min(at, 7 - at) })); smooth <- ArraySeq(true, false)) {
        val material = Material("spread", slot = MaterialSlot("spread", Map.empty, Map("map" -> SlotMap(new Texture(image, wrap, Wrap.Clamp, smooth), MapRole.Data))))
        val seen = drawn(draws, cameraOf(64, 64), 64, 64, samples = 1, draws.thing(TestShapes.wall(4), material, ahead(5)))
        val places = for (x <- 0 until 64; nits = seen.nits(x, 32) if nits.b > 0) yield {
          val u = nits.g / glow * 5 - 2
          val at = 4 * u - 0.5
          val left = Math.floor(at).toInt
          val expected = if (smooth) greys(texelAt(left)) + (at - left) * (greys(texelAt(left + 1)) - greys(texelAt(left))) else greys(texelAt(Math.floor(4 * u).toInt))
          // the card may take the other texel at an edge between two
          if (smooth || Math.abs(at - left - 0.5) > 0.02) assert(Math.abs(nits.r / glow * 255 - expected) < 8, s"$wrap, smooth: $smooth, u $u")
          u
        }
        assert(places.min < -0.5 && places.max > 1.5)
      }
    }
  }

  deviceTest("a texture of the world is where doubles have it, 2000 km from zero on both sides, for tiles of 3 metres and of a quarter") {
    withDraws(dark, TestTypes.tiled) { draws =>
      val wall = TestShapes.wall(4)
      for (tile <- ArraySeq(3.0, 0.25); eye <- ArraySeq(Pga3dPoint(2e6 + 0.3, 1.5, 1e6 + 1.2), Pga3dPoint(-2e6 - 1.7, 0.5, -1e6 - 0.4))) {
        val material = Material("tiled", baseColor = LinearColor.black, slot = TestTypes.tiledSlot(tile))
        val camera = Camera(Pga3dTranslator.addVector(eye.toVectorUnsafe).toMotor, fovY = 0.5, aspect = 1)
        val at = ahead(5).copy(pose = Pga3dTranslator.addVector((eye + Pga3dVector(0, 0, 5)).toVectorUnsafe).toMotor)
        val seen = drawn(draws, camera, 64, 64, samples = 1, draws.thing(wall, material, at))
        for (x <- 1 until 64 by 5) {
          val place = eye + camera.towards((x + 0.5) / 64, 0.5) * 5
          val nits = seen.nits(x, 32)
          for ((found, along) <- ArraySeq(nits.r -> place.x, nits.g -> place.z)) {
            val expected = along / tile - Math.floor(along / tile)
            val apart = Math.abs(found / glow - expected)
            assert(Math.min(apart, 1 - apart) < 2e-3, s"$tile m at $place")
          }
        }
      }
    }
  }

  deviceTest("a wall of one side is not there from behind; one of two sides is lit there by its normal turned over, a bump becomes a hollow") {
    val sun = DirectionalLight(Pga3dVector(0.3, 0.4, -0.8).normalizedByNorm, Illuminance(50_000, 50_000, 50_000))
    val sky = Radiance(9000, 6000, 3000)
    val (leanX, leanY) = (200 / 255.0 * 2 - 1, 100 / 255.0 * 2 - 1)
    val material = Material("wall", roughness = 0.6, normalMap = TestShapes.plain("leaning", 200, 100, 0))
    val leant = Pga3dVector(-leanX, leanY, -Math.sqrt(1 - leanX * leanX - leanY * leanY))
    val toEye = Pga3dVector(0, 0, -1)
    val halfTurn = Pga3dRotor(s = 0, xy = 0, xz = 1, yz = 0)
    val turnedAround = Placement(Pga3dTranslator.addVector(Pga3dVector(0, 0, 5)).geometric(halfTurn))
    val environment = new PlainEnvironment(sky, sky, sun)
    val reference = new ReferenceLight(environment)
    withDraws(environment) { draws =>
      def middle(material: Material, at: Placement): Radiance = {
        drawn(draws, cameraOf(33, 33), 33, 33, samples = 1, draws.thing(TestShapes.wall(2), material, at)).nits(16, 16)
      }

      def requireSeen(nits: Radiance, normal: Pga3dVector): Unit = {
        val expected = reference.seen(SeenSurface(normal, roughness = 0.6), toEye, turned = 0)
        assert(Math.abs(nits.r / expected.r - 1) < 0.02 && Math.abs(nits.b / expected.b - 1) < 0.02, s"$nits, $expected")
      }

      requireSeen(middle(material, ahead(5)), leant)
      assert(Math.abs(middle(material, turnedAround).r / sky.r - 1) < 1e-3)
      val fromBehind = -halfTurn.sandwich(leant)
      requireSeen(middle(material.copy(doubleSided = true), turnedAround), fromBehind)
      requireSeen(middle(material.copy(doubleSided = true), ahead(5)), leant)
    }
  }
}
