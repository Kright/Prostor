package me.kright.prostor.view

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dVector}
import me.kright.prostor.view.ReferenceBrdf.leaning
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.*
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanDevice}

import scala.collection.immutable.ArraySeq

class EnvironmentSuite extends GlslDeviceSuite {
  private val sun = DirectionalLight(Pga3dVector(-0.5, 0.7, -0.6).normalizedByNorm, Illuminance(100_000, 95_000, 88_000))
  private val dark = DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(0, 0, 0))
  private val sky = Radiance(3000, 5000, 9000)
  private val ground = Radiance(2500, 2100, 1500)

  private def asked(environment: Environment, questions: ArraySeq[SkyQuestion], answer: String)
                   (using VulkanDevice): ArraySeq[Pga3dVector] = {
    withScope(scope => scope(new EnvironmentAsker(glsl, environment, answer)).ask(questions))
  }

  private def radiance(environment: Environment, directions: ArraySeq[Pga3dVector], roughness: Double = 0)
                      (using VulkanDevice): ArraySeq[Pga3dVector] =
    asked(environment, directions.map(SkyQuestion(_, roughness.toFloat)), EnvironmentAsker.radiance)

  private def vectorOf(light: Radiance): Pga3dVector = Pga3dVector(light.r, light.g, light.b)

  /** `v`, counted from (0, 0, 1), counted from `normal` */
  private def around(normal: Pga3dVector, v: Pga3dVector): Pga3dVector = {
    val side = Pga3dVector.crossRightHanded(normal, Pga3dVector(0.3, 0.1, 0.9)).normalizedByNorm
    side * v.x + Pga3dVector.crossRightHanded(normal, side) * v.y + normal * v.z
  }

  deviceTest("the plain sky: its colour is straight up, that of the ground straight down, both at the horizon; the numbers may change") {
    val environment = new PlainEnvironment(sky, ground, sun)
    val directions = ArraySeq(Pga3dVector(0, 1, 0), Pga3dVector(0, -1, 0), Pga3dVector(0.6, 0, -0.8))
    val expected = ArraySeq(vectorOf(sky), vectorOf(ground), (vectorOf(sky) + vectorOf(ground)) * 0.5)
    for ((found, exact) <- radiance(environment, directions).zip(expected)) assert((found - exact).norm < 1e-3)
    environment.sky = ground
    environment.sun = dark
    assert(radiance(environment, directions).forall(found => (found - vectorOf(ground)).norm < 1e-3))
    assert(environment.lights == ArraySeq(dark) && (environment.lights eq environment.lights), "no list a frame")
  }

  for ((name, environment, precision) <- ArraySeq(("plain sky", new PlainEnvironment(sky, ground, sun), 1e-3), ("sky of the README", new Overcast(1000), 0.03))) {
    deviceTest(s"the illuminance of the $name is the integral of its radiance over the half a normal sees") {
      val side = 64
      val even = ArraySeq.tabulate(side * side)(i => leaning(Math.sqrt((i / side + 0.5) / side), 2 * Math.PI * (i % side + 0.5) / side))
      val normals = ArraySeq(1.0, 0.5, 0.0, -0.4, -1.0).map(height => Pga3dVector(Math.sqrt(1 - height * height), height, 0))
      val lux = asked(environment, normals.map(SkyQuestion(_, 0f)), EnvironmentAsker.illuminance)
      for ((normal, found) <- normals.zip(lux)) {
        val expected = radiance(environment, even.map(around(normal, _))).reduce(_ + _) * (Math.PI / even.size)
        assert((found - expected).norm < precision * expected.norm, s"$normal: $found, $expected")
      }
    }
  }

  deviceTest("a rough mirror sees of the plain sky what its lobe does, to 0.006 of the way from the ground to the sky") {
    val environment = new PlainEnvironment(Radiance(1, 1, 1), Radiance(0, 0, 0), sun)
    val errors = for (roughness <- ArraySeq(0.045, 0.2, 0.4, 0.6, 0.8, 1.0); height <- ArraySeq(1.0, 0.4, -0.7)) yield {
      val mirrored = Pga3dVector(Math.sqrt(1 - height * height), height, 0)
      val lobe = ReferenceBrdf.mirrored(roughness * roughness, toEye = Pga3dVector(0, 0, 1), side = 64).filter(_.z > 0).to(ArraySeq)
      val seen = radiance(environment, lobe.map(around(mirrored, _)))
      val expected = seen.lazyZip(lobe).map((light, toLight) => light.x * toLight.z).sum / lobe.map(_.z).sum
      val found = radiance(environment, ArraySeq(mirrored), roughness)(0).x
      assert(Math.abs(found - expected) < 0.006, s"roughness $roughness, height $height: $found, $expected")
      Math.abs(found - expected)
    }
    info(s"the largest error is ${errors.max}")
  }

  deviceTest("a sky of three functions and clear air answers all that is asked, and may stand below another") {
    val overcast = new Overcast(1000)
    val up = SkyQuestion(Pga3dVector(0, 1, 0), metres = 1000)
    val half = new Environment {
      private val text = "vec3 skyRadiance(uvec2 data, vec3 from, vec3 direction, float roughness) { return 0.5 * veiled_skyRadiance(data, from, direction, roughness); }\n"
      override val glsl: GlslPiece = new GlslPiece("half", ArraySeq.empty, text + EnvironmentGlsl.clearAir, EnvironmentGlsl.renamed(overcast.glsl, "veiled")*)
      override val lights: ArraySeq[DirectionalLight] = ArraySeq.empty
      override def below: Environment | Null = overcast
      override def write(list: VulkanCommandList, viewpoint: Viewpoint): GpuUntypedAddress = overcast.write(list, viewpoint)
    }
    val all = "vec4(skyBehind(push.sky, from.place, from.direction).x, sunThrough(push.sky, from.place), starShare(push.sky, from.place, from.direction).x, 0.0)"
    assert(asked(overcast, ArraySeq(up), all) == ArraySeq(Pga3dVector(3000, 1, 1)))
    assert(asked(overcast, ArraySeq(up), EnvironmentAsker.air) == ArraySeq(Pga3dVector.zero))
    assert(asked(half, ArraySeq(up), EnvironmentAsker.radiance) == ArraySeq(Pga3dVector(1500, 1500, 1500)))
  }

  deviceTest("clear air changes nothing; an environment of zeros is black") {
    val directions = ArraySeq(Pga3dVector(0, 1, 0), Pga3dVector(0, -1, 0), Pga3dVector(1, 0, 0))
    val environment = new PlainEnvironment(sky, ground, sun)
    val air = "vec4(throughAir(push.sky, from.direction * 7.0, vec3(0.0), from.direction * 1e5), 0.0)"
    val through = asked(environment, directions.map(SkyQuestion(_, 0.5f)), air)
    assert(through == directions.map(_ * 7))
    val nothing = new PlainEnvironment(Radiance(0, 0, 0), Radiance(0, 0, 0), dark)
    val both = "vec4(skyRadiance(push.sky, from.place, from.direction, from.roughness) + skyIlluminance(push.sky, from.direction), 0.0)"
    assert(asked(nothing, directions.map(SkyQuestion(_, 0.5f)), both).forall(_ == Pga3dVector.zero))
  }

  test("the direction to a light is a unit vector, or it is refused") {
    val message = intercept[IllegalArgumentException](DirectionalLight(Pga3dVector(1, 1, 0), Illuminance(1, 1, 1))).getMessage.nn
    assert(message.contains("the direction to a light is a unit vector"))
  }

  /** 12 m ahead: columns of one roughness, from 0 to 1, a row for each material */
  private def spheres(materials: ArraySeq[(color: Radiance, metallic: Double)], columns: Int): ArraySeq[TestSphere] = {
    for ((material, row) <- materials.zipWithIndex; column <- ArraySeq.range(0, columns)) yield {
      TestSphere(center = Pga3dVector(((columns - 1) / 2.0 - column) * 1.1, ((materials.size - 1) / 2.0 - row) * 1.1, 12), radius = 0.5f,
        material.color, material.metallic.toFloat, roughness = column.toFloat / (columns - 1), Pad())
    }
  }

  private def drawn(environment: Environment, exposure: Double, height: Int, objects: ArraySeq[TestSphere])
                   (using VulkanDevice): HdrTestPixels = withScope { scope =>
    val program = scope(new TestSpheres(glsl, environment))
    val picture = scope(new HdrPicture("test", width = 2 * height, height))
    picture.exposure = exposure
    val camera = Camera(Pga3dMotor.id, fovY = 0.32, aspect = 2.0)
    device.queue.run("test/spheres")(program.draw(_, Viewpoint(camera, picture), picture, objects))
    HdrTestPixels.of(picture)
  }

  deviceTest("white spheres in a uniform sky are not seen: as bright as the sky at every roughness, of metal and not") {
    val sameEverywhere = Radiance(1000, 1000, 1000)
    val environment = new PlainEnvironment(sameEverywhere, sameEverywhere, dark)
    val white = Radiance(1, 1, 1)
    val all = spheres(ArraySeq((color = white, metallic = 0.0), (color = white, metallic = 0.5), (color = white, metallic = 1.0)), columns = 6)
    val seen = drawn(environment, Exposure.ofEv100(9), height = 128, all)
    for ((x, y) <- seen.all) assert(Math.abs(seen.nits(x, y).r / 1000 - 1) < 1e-3, s"at $x, $y")
    val black = drawn(environment, Exposure.ofEv100(9), height = 128, all.map(_.copy(color = Radiance(0, 0, 0), metallic = 0f)))
    assert(black.all.count((x, y) => black.nits(x, y).r < 900) > 128 * 128 / 2)
  }

  deviceTest("spheres under the plain environment, to look at: gold, red, white; from the left rough 0 to 1") {
    val materials = ArraySeq((color = Radiance(1.0, 0.71, 0.29), metallic = 1.0), (color = Radiance(0.6, 0.03, 0.03), metallic = 0.0),
      (color = Radiance(0.8, 0.8, 0.8), metallic = 0.0))
    val all = spheres(materials, columns = 6)
    val lit = drawn(new PlainEnvironment(sky, ground, sun), Exposure.ofEv100(14.5), height = 400, all).save("spheres")
    val unlit = drawn(new PlainEnvironment(sky, ground, dark), Exposure.ofEv100(14.5), height = 400, all)
    assert(lit.all.forall((x, y) => lit.nits(x, y).r >= unlit.nits(x, y).r))
    assert(lit.all.count((x, y) => lit.nits(x, y).r > 2 * unlit.nits(x, y).r) > 20_000)
  }
}
