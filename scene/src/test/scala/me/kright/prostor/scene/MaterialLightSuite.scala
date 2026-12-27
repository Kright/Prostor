package me.kright.prostor.scene

import me.kright.gametools.pga3d.{Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

class MaterialLightSuite extends SceneTablesSuite {
  private val sun = DirectionalLight(Pga3dVector(0.5, 0.6, -0.7).normalizedByNorm, Illuminance(60_000, 55_000, 48_000))
  private val environment = new PlainEnvironment(Radiance(3000, 5000, 9000), Radiance(2500, 2100, 1500), sun)
  private val reference = new ReferenceLight(environment)

  private val gold = LinearColor(1.0, 0.71, 0.29)
  private val red = LinearColor(0.6, 0.05, 0.04)
  private val sphere = TestShapes.sphere()
  private val colored = TestShapes.sphere(color = LinearColor(0.2, 0.6, 1.0))
  private val mirroredUv = TestShapes.sphere(isMirrored = true)

  // -1 to 1 of the red and the green byte
  private val (leanX, leanY) = (192 / 255.0 * 2 - 1, 90 / 255.0 * 2 - 1)
  private val leaning = TestShapes.plain("leaning", 192, 90, 0)

  /** The normal of a map whose picture leans the same everywhere: `leanX` to where the u of the texture grows, `leanY` against its v.
   *
   * @param uvOfMesh of a point of the sphere */
  private def leant(uv: UvTransform, uvOfMesh: SpherePoint => Uv)(at: SpherePoint): Pga3dVector = {
    val step = 1e-6
    def moved(alongU: Double, alongV: Double): Uv = {
      val from = uv(uvOfMesh(at))
      val to = uv(uvOfMesh(SpherePoint(at.u + alongU * step, at.v + alongV * step)))
      Uv((to.u - from.u) / step, (to.v - from.v) / step)
    }

    val (byU, byV) = (moved(1, 0), moved(0, 1))
    val determinant = byU.u * byV.v - byV.u * byU.v
    val growsU = (at.alongU * (byV.v / determinant) + at.alongV * (-byU.v / determinant)).normalizedByNorm
    val growsV = (at.alongU * (-byV.u / determinant) + at.alongV * (byU.u / determinant)).normalizedByNorm
    (growsU * leanX - growsV * leanY + at.normal * Math.sqrt(1 - leanX * leanX - leanY * leanY)).normalizedByNorm
  }

  private def leaningSphere(name: String, uv: UvTransform, isMirrored: Boolean = false, scale: Double = 1): LitSphere = {
    val uvOfMesh = (at: SpherePoint) => Uv(if (isMirrored) 1 - at.u else at.u, at.v)
    LitSphere(name, if (isMirrored) mirroredUv else sphere, Material(name, baseColor = red, normalMap = leaning, roughness = 0.4, uv = uv),
      at => SeenSurface(leant(uv, uvOfMesh)(at), red, roughness = 0.4), scale)
  }

  private val mapped = Material("mapped", baseColor = LinearColor(0.9, 0.8, 0.7), metallic = 0.8, roughness = 0.9, emission = LinearColor(4000, 2000, 1000),
    baseColorMap = TestShapes.plain("mapped/color", 200, 150, 100, srgb = true),
    surfaceMap = TestShapes.plain("mapped/surface", 100, 128, 150),
    emissionMap = TestShapes.plain("mapped/emission", 188, 255, 20, srgb = true))

  private def asMapped(emission: Double)(at: SpherePoint): SeenSurface = SeenSurface(at.normal,
    color = LinearColor(0.9 * TestShapes.linear(200), 0.8 * TestShapes.linear(150), 0.7 * TestShapes.linear(100)),
    metallic = 0.8 * 150 / 255,
    roughness = 0.9 * 128 / 255,
    occlusion = 100 / 255.0,
    emission = LinearColor(4000 * TestShapes.linear(188) * emission, 2000 * emission, 1000 * TestShapes.linear(20) * emission))

  private val spheres = ArraySeq(
    LitSphere("white, not metal", sphere, Material("white"), at => SeenSurface(at.normal)),
    LitSphere("gold", sphere, Material("gold", baseColor = gold, metallic = 1, roughness = 0.3), at => SeenSurface(at.normal, gold, metallic = 1, roughness = 0.3)),
    LitSphere("a rough one of double size", sphere, Material("rough", baseColor = red, roughness = 1), at => SeenSurface(at.normal, red, roughness = 1), scale = 2),
    LitSphere("dry earth", sphere, Material("earth", baseColor = gold, roughness = 0.9, diffuseRoughness = 0.8),
      at => SeenSurface(at.normal, gold, roughness = 0.9, diffuseRoughness = 0.8)),
    LitSphere("a fifth of the reflection", sphere, Material("dull", baseColor = red, roughness = 0.3, specular = 51 / 255.0),
      at => SeenSurface(at.normal, red, roughness = 0.3, specular = 51 / 255.0)),
    LitSphere("glass with a part of its reflection", sphere, Material("dull glass", transmission = 0.7, roughness = 0.2, specular = 0.2),
      at => SeenSurface(at.normal, transmission = 0.7, roughness = 0.2, specular = 0.2)),
    LitSphere("a leaf", sphere, Material("leaf", baseColor = gold, roughness = 0.7, diffuseTransmission = 0.6, diffuseTransmissionColor = LinearColor(0.64, 1, 0.25)),
      at => SeenSurface(at.normal, gold, roughness = 0.7, diffuseTransmission = 0.6, diffuseTransmissionColor = LinearColor(0.64, 1, 0.25))),
    LitSphere("colours of the vertices", colored, Material("colored", baseColor = gold), at => SeenSurface(at.normal, LinearColor(0.2, 0.71 * 0.6, 0.29))),
    LitSphere("maps of colour, surface and emission", sphere, mapped, asMapped(emission = 1)),
    LitSphere("the same with a factor on emission", sphere, mapped, asMapped(emission = 0.25), emission = 0.25),
    leaningSphere("a normal map", UvTransform.identity),
    leaningSphere("a normal map on an object of a third of the size", UvTransform.identity, scale = 1.0 / 3),
    leaningSphere("a normal map turned by the material", UvTransform(offset = Uv(0.3, 0.1), rotation = 0.8, scale = Uv(3, 3))),
    leaningSphere("a normal map mirrored by the material", UvTransform(scale = Uv(-2, 2))),
    leaningSphere("a normal map turned over and turned by the material", UvTransform(rotation = 2.5, scale = Uv(1, -1))),
    leaningSphere("a normal map on mirrored uv", UvTransform.identity, isMirrored = true),
    leaningSphere("a normal map on mirrored uv, turned by the material", UvTransform(rotation = -1.1), isMirrored = true),
    LitSphere("half of a decal", sphere, Material("decal", MaterialState.Blended, baseColor = red, opacity = 0.5),
      at => SeenSurface(at.normal, red, opacity = 0.5)),
    LitSphere("clear glass", sphere, Material("glass", transmission = 1, roughness = 0.2), at => SeenSurface(at.normal, transmission = 1, roughness = 0.2)),
    LitSphere("glass that is half there and lets a part of the light through", sphere,
      Material("dull glass", MaterialState.Blended, baseColor = LinearColor(0.3, 0.6, 0.9), opacity = 0.5, transmission = 0.6),
      at => SeenSurface(at.normal, LinearColor(0.3, 0.6, 0.9), transmission = 0.6, opacity = 0.5)))

  private val columns = 5
  private val rows = ArraySeq.range(0, Math.ceilDiv(spheres.size, columns))
  private val camera = Camera(Pga3dTranslator.addVector(Pga3dVector(1e4 + 0.3, 20.7, -3e4 - 0.4)).toMotor, fovY = 0.46, aspect = 1)
  private val distance = 24.0

  /** turned as it likes, for each is round */
  private def placeOf(sphere: LitSphere, i: Int, random: Random): Placement = {
    val aside = Pga3dVector(((columns - 1) / 2.0 - i % columns) * 2.2, ((rows.size - 1) / 2.0 - i / columns) * 2.2, distance)
    val center = camera.eye + aside * sphere.scale
    Placement(Pga3dTranslator.addVector(center.toVectorUnsafe).geometric(TestCameras.rotor(random)), sphere.scale)
  }

  private val side = 920
  private val places = {
    val random = new Random(7)
    spheres.indices.map(i => placeOf(spheres(i), i, random))
  }

  /** by the number of a sphere: some of the pixels that see it, but for those where its normal leans away from the eye */
  private lazy val expected: Seq[Seq[(x: Int, y: Int, nits: Radiance)]] = for ((sphere, at) <- spheres.zip(places)) yield {
    for (y <- 0 until side by 23; x <- 0 until side by 23; normal <- normalAt(at, x, y); surface <- surfaceAt(sphere, at, normal, towards(x, y))) yield {
      val direction = towards(x, y)
      val turned = ArraySeq(normalAt(at, x + 1, y), normalAt(at, x, y + 1)).flatten.map(next => (next - normal).normSquare).sum
      (x = x, y = y, nits = reference.seen(surface, toEye = -direction, turned, behind = reference.background(direction)))
    }
  }

  /** of the brightest channel */
  private def difference(found: Radiance, expected: Radiance): Double = {
    val largest = ArraySeq(found.r - expected.r, found.g - expected.g, found.b - expected.b).map(Math.abs).max
    largest / Math.max(expected.r, Math.max(expected.g, expected.b))
  }

  for (samples <- ArraySeq(1, 4)) {
    deviceTest(s"spheres of all kinds of materials, turned, scaled and 30 km from zero, are as bright as the integrals have it, $samples samples a pixel") {
      withScope { scope =>
        val draws = scope(new PlainDraws(glsl, environment))
        val picture = scope(new HdrPicture("test", width = side, height = side, samples = samples))
        picture.exposure = Exposure.ofEv100(14)
        draws.prepare(picture.colorOverDepth.targets)
        val things = spheres.zip(places).map((sphere, at) => draws.thing(sphere.mesh, sphere.material, at, sphere.emission))
        device.queue.run("test/spheres")(draws.draw(_, Viewpoint(camera, picture), picture, things))
        val seen = HdrTestPixels.of(picture).save(s"materials-$samples")

        val worst = for ((sphere, pixels) <- spheres.zip(expected)) yield {
          assert(pixels.size > 10, sphere.name)
          val errors = pixels.map(pixel => difference(seen.nits(pixel.x, pixel.y), pixel.nits))
          info(f"${sphere.name}: ${errors.max}%.4f in ${errors.size} pixels")
          errors.max
        }
        assert(worst.max < 0.03)
      }
    }
  }

  private def surfaceAt(sphere: LitSphere, at: Placement, normal: Pga3dVector, direction: Pga3dVector): Option[SeenSurface] = {
    val rotor = at.pose.bulk
    val inMesh = sphere.expected(SpherePoint.at(rotor.reverse.sandwich(normal)))
    val leant = rotor.sandwich(inMesh.normal)
    Option.when(-leant.antiDotI(direction) > 0.2)(inMesh.copy(normal = leant))
  }

  private def towards(x: Int, y: Int): Pga3dVector = camera.towards((x + 0.5) / side, (y + 0.5) / side).normalizedByNorm

  /** of the sphere where the pixel sees it; none near its edge and near the poles, where uv have no direction */
  private def normalAt(at: Placement, x: Int, y: Int): Option[Pga3dVector] = {
    val direction = towards(x, y)
    val toCenter = at.pose.origin - camera.eye
    val middle = toCenter.antiDotI(direction)
    val inside = at.scale * at.scale - (toCenter - direction * middle).normSquare
    if (inside <= 0) None
    else {
      val normal = (direction * (middle - Math.sqrt(inside)) - toCenter) / at.scale
      val inMesh = at.pose.bulk.reverse.sandwich(normal)
      Option.when(-normal.antiDotI(direction) > 0.3 && Math.abs(inMesh.y) < 0.95)(normal)
    }
  }
}
