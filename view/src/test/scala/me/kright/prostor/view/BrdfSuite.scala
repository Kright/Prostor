package me.kright.prostor.view

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.view.ReferenceBrdf.leaning
import me.kright.prostor.vulkan.VulkanDevice
import me.kright.prostor.vulkan.struct.{GpuStruct, Pad}

import scala.collection.immutable.ArraySeq
import scala.util.Random

final case class LitPoint(color: Radiance, metallic: Float, normal: Pga3dVector, roughness: Float, toEye: Pga3dVector, diffuseRoughness: Float,
                          toLight: Pga3dVector, specular: Float, through: Float, pad: Pad[12]) derives GpuStruct

final case class LobePoint(halfway: Pga3dVector, alpha: Float, eyeCosine: Float, lightCosine: Float, pad: Pad[8]) derives GpuStruct

final case class FacetPoint(cosine: Float, alpha: Float) derives GpuStruct

final case class TurnedNormal(turnX: Pga3dVector, roughness: Float, turnY: Pga3dVector, pad: Pad[4]) derives GpuStruct

class BrdfSuite extends GlslDeviceSuite {
  private val up = Pga3dVector(0, 0, 1)
  private val white = Radiance(1, 1, 1)
  private val roughnesses = ArraySeq(0.0, 0.1, 0.2, 0.35, 0.5, 0.65, 0.8, 1.0)
  private val cosines = ArraySeq(1.0, 0.9, 0.6, 0.3, 0.1, 0.03)
  private val reflector = "withRoughBase(withLightThrough(reflectorOf(from.color, from.metallic, from.specular, from.roughness, from.normal, from.toEye), from.through, vec3(1.0)), from.diffuseRoughness)"

  private def alphaOf(roughness: Double): Double = Math.pow(Math.max(roughness, 0.045), 2)

  private def lit(color: Radiance, metallic: Double, roughness: Double, toEye: Pga3dVector, toLight: Pga3dVector, diffuseRoughness: Double = 0,
                  specular: Double = 1, through: Double = 0): LitPoint = {
    LitPoint(color, metallic.toFloat, up, roughness.toFloat, toEye, diffuseRoughness.toFloat, toLight, specular.toFloat, through.toFloat, Pad())
  }

  private def reflected(points: ArraySeq[LitPoint])(using VulkanDevice): ArraySeq[Pga3dVector] = {
    answers(points, s"vec4(reflectedLight($reflector, from.toLight), 0.0)", ViewGlsl.brdf).map(_.xyz)
  }

  deviceTest("the lobe and its visibility are those of doubles, at the peak of the narrowest lobe and at grazing angles too") {
    val random = new Random(31)
    val points = ArraySeq.fill(20_000) {
      val alpha = alphaOf(random.nextDouble())
      LobePoint(leaning(Math.cos(alpha * random.between(0.0, 5.0)), turn = random.between(0.0, 6.0)), alpha.toFloat,
        eyeCosine = random.between(0.001f, 1f), lightCosine = random.between(0.001f, 1f), Pad())
    }
    val both = "ggx(from.alpha, vec3(0.0, 0.0, 1.0), from.halfway), ggxVisibility(from.alpha, from.eyeCosine, from.lightCosine)"
    val found = answers(points, s"vec4($both, 0.0, 0.0)", ViewGlsl.brdf)
    for ((point, answer) <- points.zip(found) if point.halfway.z > 0) {
      assert(Math.abs(answer.x / ReferenceBrdf.ggx(point.alpha, point.halfway.z) - 1) < 1e-5, s"$point")
      assert(Math.abs(answer.y / ReferenceBrdf.visibility(point.alpha, point.eyeCosine, point.lightCosine) - 1) < 1e-5, s"$point")
    }
  }

  deviceTest("the fitted shares of a uniform sky are the integrals: 0.005 above them at most, 0.021 below; the means are those of the fits") {
    val points = for (roughness <- ArraySeq.tabulate(20)(i => 0.045 + 0.955 * i / 19); i <- 0 until 20) yield {
      FacetPoint(Math.pow(10, -3 + 3 * i / 19.0).toFloat, alphaOf(roughness).toFloat)
    }
    val errors = points.zip(fitted(points)).map { (point, fit) =>
      val exact = ReferenceBrdf.shares(point.alpha, point.cosine)
      (fit.of.lost - exact.lost, fit.of.grazing - exact.grazing)
    }
    info(s"lost: ${errors.map(_._1).min} to ${errors.map(_._1).max}; of grazing: ${errors.map(_._2).min} to ${errors.map(_._2).max}")
    assert(errors.forall((lost, _) => lost > -0.021 && lost < 0.0055))
    assert(errors.forall((_, grazing) => grazing > -0.0055 && grazing < 0.0215))

    val steps = 400
    for (roughness <- roughnesses) {
      val fits = fitted(ArraySeq.tabulate(steps)(i => FacetPoint(Math.max(Math.pow((i + 0.5) / steps, 2), 1e-3).toFloat, alphaOf(roughness).toFloat)))
      val expected = ReferenceBrdf.meanShares(cosine => fits((Math.sqrt(cosine) * steps).toInt).of, steps)
      val means = fits(0).means
      assert(means.lost > expected.lost * 0.999 && means.lost < expected.lost * 1.02 && Math.abs(means.grazing - expected.grazing) < 1e-3,
        s"$roughness: $means, $expected")
    }
  }

  deviceTest("a normal with relief is seen whole by a light that stands high, never turned away from a low one, and as it is where no even one is given") {
    val random = new Random(7)
    val points = ArraySeq.fill(10_000)(lit(white, metallic = 0, roughness = 1, toEye = up, toLight = leaning(random.nextDouble(), turn = random.between(0.0, 6.28)))
      .copy(normal = leaning(random.between(0.8, 1.0), turn = random.between(0.0, 6.28))))
    val seen = answers(points, "vec4(normalInLight(given(from), from.toLight), 0.0)", relief(even = "vec3(0.0, 0.0, 1.0)")).map(_.xyz)
    for ((point, normal) <- points.zip(seen)) {
      assert(normal.antiDotI(point.toLight) > 0.1 * point.toLight.z, s"$point: $normal")
      if (point.toLight.z > 0.7) assert((normal - point.normal).norm < 1e-6, s"$point: $normal")
    }
    val alone = answers(points, "vec4(normalInLight(given(from), from.toLight) - from.normal, 0.0)", relief(even = "vec3(0.0)"))
    assert(alone.forall(_.xyz.norm == 0))
  }

  private def relief(even: String): GlslPiece = new GlslPiece("relief", ArraySeq(summon[GpuStruct[LitPoint]]),
    s"""Reflector given(LitPoint from) {
       |  Reflector r = $reflector;
       |  r.evenNormal = $even;
       |  return r;
       |}
       |""".stripMargin, ViewGlsl.brdf)

  private def fitted(points: ArraySeq[FacetPoint])(using VulkanDevice): ArraySeq[(of: FacetShares, means: FacetShares)] = {
    answers(points, "vec4(facetShares(from.cosine, from.alpha), meanFacetShares(from.alpha))", ViewGlsl.brdf)
      .map(answer => (of = FacetShares(answer.x, answer.y), means = FacetShares(answer.z, answer.w)))
  }

  deviceTest("a light is reflected as doubles have it, to 3 % and, by the fits, 0.02 cd/m2 a lux: random colours, metals, weights of the reflection and directions") {
    val random = new Random(32)
    val weights = new Random(37)
    val points = roughnesses.flatMap(roughness => ArraySeq.fill(60) {
      val metallic = ArraySeq(0.0, 1.0, random.nextDouble())(random.nextInt(3))
      lit(Radiance(random.nextDouble(), random.nextDouble(), random.nextDouble()), metallic, roughness,
        toEye = leaning(random.between(0.02, 1.0), random.between(0.0, 6.0)), toLight = leaning(random.between(0.02, 1.0), random.between(0.0, 6.0)),
        diffuseRoughness = random.nextInt(3) / 2.0, specular = ArraySeq(0.0, 1.0, weights.nextDouble())(weights.nextInt(3)))
    })
    val means = roughnesses.map(roughness => ReferenceBrdf.meanShares(ReferenceBrdf.shares(alphaOf(roughness), _, side = 40)))
    val errors = points.zip(reflected(points)).zipWithIndex.map { case ((point, found), i) =>
      val alpha = alphaOf(point.roughness)
      val ofEye = ReferenceBrdf.shares(alpha, point.toEye.z, side = 50)
      val ofLight = ReferenceBrdf.shares(alpha, point.toLight.z, side = 50)
      def expected(color: Double): Double =
        ReferenceBrdf.reflectedLight(color, point.metallic, alpha, point.toEye, point.toLight, ofEye, ofLight, means(i / 60), point.diffuseRoughness, point.specular)

      val exact = Pga3dVector(expected(point.color.r), expected(point.color.g), expected(point.color.b))
      (found - exact).norm / (0.03 * exact.norm + 0.02 * point.toLight.z)
    }
    info(s"the largest is ${errors.max} of what is allowed")
    assert(errors.max < 1)
  }

  deviceTest("a light and an eye that change places see the same but for the cosine to the light") {
    val random = new Random(33)
    val points = ArraySeq.fill(5000)(lit(Radiance(0.9, 0.5, 0.1), metallic = random.nextInt(3) / 2.0, roughness = random.nextDouble(),
      toEye = leaning(random.between(0.01, 1.0)), toLight = leaning(random.between(0.01, 1.0), random.between(0.0, 6.0)),
      diffuseRoughness = random.nextDouble(), specular = random.nextInt(4) / 3.0))
    val there = reflected(points)
    val back = reflected(points.map(point => point.copy(toEye = point.toLight, toLight = point.toEye)))
    for (i <- points.indices) {
      val a = there(i) / points(i).toLight.z
      val b = back(i) / points(i).toEye.z
      assert((a - b).norm <= 1e-3 * a.norm, s"${points(i)}")
    }
  }

  deviceTest("light from all directions together, a light each: white sends back all of it to 2.5 %, with a part of its reflection too, nothing more than 1.006 of it; to 6 % and 1.01 where its base is rough") {
    val side = 48
    val materials = ArraySeq((white, 0.0), (white, 0.5), (white, 1.0), (Radiance(1, 0.5, 0), 0.0), (Radiance(1, 0.5, 0), 1.0))
    val bases = materials.map((color, metallic) => (color, metallic, 0.0, 1.0)) ++
      ArraySeq((white, 0.0, 0.5, 1.0), (white, 0.0, 1.0, 1.0), (Radiance(1, 0.5, 0), 0.0, 1.0, 1.0), (white, 0.0, 0.0, 0.5), (white, 0.5, 0.0, 0.2), (white, 0.0, 0.0, 0.0))
    val configs = for ((color, metallic, diffuseRoughness, specular) <- bases; roughness <- roughnesses; cosine <- cosines) yield (color, metallic, diffuseRoughness, specular, roughness, cosine)
    val lights = for (roughness <- roughnesses; cosine <- cosines) yield {
      val alpha = alphaOf(roughness)
      val toEye = leaning(cosine)
      val even = for (i <- 0 until side; k <- 0 until side) yield leaning(Math.sqrt((i + 0.5) / side), 2 * Math.PI * (k + 0.5) / side)
      (even ++ ReferenceBrdf.mirrored(alpha, toEye, side)).filter(_.z > 1e-6).map { toLight =>
        (toLight = toLight, weight = 1 / ((toLight.z / Math.PI + ReferenceBrdf.mirroredDensity(alpha, toEye, toLight)) * side * side))
      }
    }
    val sums = for (((color, metallic, diffuseRoughness, specular, roughness, cosine), i) <- configs.zipWithIndex) yield {
      val all = lights(i % lights.size).to(ArraySeq)
      val found = reflected(all.map(light => lit(color, metallic, roughness, leaning(cosine), light.toLight, diffuseRoughness, specular)))
      val sum = found.lazyZip(all).map((nits, light) => nits * light.weight).reduce(_ + _)
      val name = s"$color, metallic $metallic, roughness $roughness and $diffuseRoughness of the base, $specular of the reflection, cosine $cosine: $sum"
      assert(sum.x <= (if (diffuseRoughness == 0) 1.006 else 1.01) && sum.y <= sum.x + 1e-6 && sum.z <= sum.y + 1e-6, name)
      if (color == white) assert(sum.x > (if (diffuseRoughness == 0) 0.975 else 0.94), name)
      sum.x
    }
    info(s"white and orange send back ${sums.min} to ${sums.max} of red")
  }

  deviceTest("under a uniform sky white is as bright as the sky at every roughness, angle, metal and weight of the reflection, and nothing is brighter") {
    val random = new Random(34)
    val points = ArraySeq.tabulate(20_000) { i =>
      val color = if (i % 2 == 0) white else Radiance(random.nextDouble(), random.nextDouble(), random.nextDouble())
      lit(color, metallic = if (i % 4 < 2) i % 4 else random.nextDouble(), roughness = random.nextDouble(),
        toEye = leaning(random.nextDouble()), toLight = up, diffuseRoughness = random.nextInt(3) / 2.0, specular = random.nextInt(5) / 4.0)
    }
    val found = answers(points, s"vec4(reflectedSky($reflector, vec3(1.0), vec3(3.14159265)), 0.0)", ViewGlsl.brdf).map(_.xyz)
    for ((point, nits) <- points.zip(found)) {
      assert(nits.x > 0 && nits.x < 1 + 1e-6 && nits.y < 1 + 1e-6 && nits.z < 1 + 1e-6, s"$point")
      if (point.color == white) assert(Math.abs(nits.x - 1) < 1e-6, s"$point")
    }
  }

  deviceTest("without its reflection a black dielectric sends back nothing, a white one is Lambert, a metal is as it was; with a half of it a black one sends back a half") {
    val random = new Random(36)
    val points = ArraySeq.fill(5000)(lit(Radiance(0, 0, 0), metallic = 0, roughness = random.nextDouble(),
      toEye = leaning(random.between(0.01, 1.0)), toLight = leaning(random.between(0.01, 1.0), random.between(0.0, 6.0))))
    def withWeight(weight: Float, color: Radiance, metallic: Float): ArraySeq[LitPoint] = points.map(_.copy(specular = weight, color = color, metallic = metallic))
    def bySky(points: ArraySeq[LitPoint]): ArraySeq[Pga3dVector] =
      answers(points, s"vec4(reflectedSky($reflector, vec3(1.0), vec3(0.0)), 0.0)", ViewGlsl.brdf).map(_.xyz)

    val black = Radiance(0, 0, 0)
    val gold = Radiance(1, 0.7, 0.3)
    assert((reflected(withWeight(0, black, 0)) ++ bySky(withWeight(0, black, 0))).forall(_ == Pga3dVector.zero))
    assert(bySky(withWeight(0, white, 0)).forall(_ == Pga3dVector.zero))
    for ((point, nits) <- points.zip(reflected(withWeight(0, white, 0)))) assert(Math.abs(nits.x * Math.PI / point.toLight.z - 1) < 1e-5)
    for ((without, whole) <- reflected(withWeight(0, gold, 1)).zip(reflected(withWeight(1, gold, 1)))) assert((without - whole).norm <= 1e-5 * whole.norm)
    for ((half, whole) <- reflected(withWeight(0.5f, black, 0)).zip(reflected(points))) assert(Math.abs(half.x - whole.x / 2) <= 1e-5 * whole.x && whole.x > 0)
  }

  deviceTest("what lets light through under a uniform sky on both sides is as bright as the sky if it is white, at any share, and never brighter") {
    val random = new Random(38)
    val points = ArraySeq.tabulate(10_000) { i =>
      val color = if (i % 2 == 0) white else Radiance(random.nextDouble(), random.nextDouble(), random.nextDouble())
      lit(color, metallic = if (i % 3 == 0) random.nextDouble() else 0, roughness = random.nextDouble(), toEye = leaning(random.nextDouble()), toLight = up,
        diffuseRoughness = random.nextInt(3) / 2.0, specular = random.nextInt(3) / 2.0, through = random.nextInt(5) / 4.0)
    }
    val found = answers(points, s"vec4(reflectedSky($reflector, vec3(1.0), vec3(3.14159265)) + skyThrough($reflector, vec3(3.14159265)), 0.0)", ViewGlsl.brdf).map(_.xyz)
    for ((point, nits) <- points.zip(found)) {
      assert(nits.x > 0 && nits.x < 1 + 1e-6 && nits.y < 1 + 1e-6 && nits.z < 1 + 1e-6, s"$point")
      if (point.color == white) assert(Math.abs(nits.x - 1) < 1e-6, s"$point")
    }
  }

  deviceTest("a light behind a thin thing comes through as doubles have it, the same if it changes places with the eye, all of them together as an even sky does; none behind a wall") {
    val random = new Random(39)
    val points = roughnesses.flatMap(roughness => ArraySeq.fill(30)(lit(Radiance(random.nextDouble(), random.nextDouble(), random.nextDouble()), metallic = 0, roughness,
      toEye = leaning(random.between(0.05, 1.0)), toLight = -leaning(random.between(0.05, 1.0), random.between(0.0, 6.0)), specular = random.nextInt(3) / 2.0, through = 0.6)))
    val means = roughnesses.map(roughness => ReferenceBrdf.meanShares(ReferenceBrdf.shares(alphaOf(roughness), _, side = 40)))
    val found = reflected(points)
    for (((point, nits), i) <- points.zip(found).zipWithIndex) {
      def shares(cosine: Double): FacetShares = ReferenceBrdf.shares(alphaOf(point.roughness), cosine, side = 50)
      val expected = ReferenceBrdf.lightThrough(0.6 * point.color.r, point.toEye, point.toLight, shares(point.toEye.z), shares(-point.toLight.z), means(i / 30), point.specular)
      assert(Math.abs(nits.x - expected) < 0.03 * expected + 0.001, s"$point: $nits, $expected")
    }
    val turned = reflected(points.map(point => point.copy(toEye = -point.toLight, toLight = -point.toEye)))
    for (((point, there), back) <- points.zip(found).zip(turned)) assert(Math.abs(there.x / -point.toLight.z - back.x / point.toEye.z) < 1e-4)
    assert(reflected(points.map(_.copy(through = 0))).forall(_ == Pga3dVector.zero))

    val side = 48
    for (roughness <- roughnesses; cosine <- cosines) {
      val all = ArraySeq.from(for (i <- 0 until side; k <- 0 until side) yield -leaning(Math.sqrt((i + 0.5) / side), 2 * Math.PI * (k + 0.5) / side))
      val of = lit(white, 0, roughness, leaning(cosine), up, through = 0.5)
      val byLights = reflected(all.map(toLight => of.copy(toLight = toLight))).lazyZip(all).map((nits, toLight) => nits.x * Math.PI / -toLight.z).sum / (side * side)
      val bySky = answers(ArraySeq(of), s"vec4(skyThrough($reflector, vec3(3.14159265)), 0.0)", ViewGlsl.brdf)(0).x
      assert(Math.abs(byLights / bySky - 1) < 0.025, s"$roughness, $cosine: $byLights, $bySky")
    }
  }

  deviceTest("a rough base is brighter from where the light is and darker from the other side") {
    val toLight = leaning(0.2)
    val both = for (diffuseRoughness <- ArraySeq(0.0, 0.5, 1.0)) yield {
      reflected(ArraySeq(0.0, Math.PI).map(turn => lit(Radiance(0.3, 0.3, 0.3), 0, 1, leaning(0.3, turn), toLight, diffuseRoughness))).map(_.x)
    }
    assert(both.map(_(0)).sliding(2).forall(pair => pair(1) > 1.3 * pair(0)) && both.map(_(1)).sliding(2).forall(pair => pair(1) < 0.95 * pair(0)), s"$both")
  }

  deviceTest("a light at the horizon, behind the surface or the eye, an eye below the horizon, roughness 0: no NaN, nothing below zero") {
    val directions = for (cosine <- ArraySeq(1.0, 1e-3, 1e-6, 0.0, -1e-3, -0.3, -1.0); turn <- ArraySeq(0.0, 1.0, Math.PI)) yield leaning(cosine, turn)
    val points = for (color <- ArraySeq(white, Radiance(0, 0, 0)); metallic <- ArraySeq(0.0, 1.0); roughness <- ArraySeq(0.0, 1e-4, 1.0); diffuseRoughness <- ArraySeq(0.0, 1.0);
                      toEye <- directions; toLight <- directions) yield lit(color, metallic, roughness, toEye, toLight, diffuseRoughness)
    val byLight = reflected(points)
    val bySky = answers(points, s"vec4(reflectedSky($reflector, vec3(1.0), vec3(1.0)), 0.0)", ViewGlsl.brdf).map(_.xyz)
    for ((point, i) <- points.zipWithIndex; nits <- ArraySeq(byLight(i), bySky(i)); channel <- ArraySeq(nits.x, nits.y, nits.z)) {
      assert(channel >= 0 && channel < 1e9, s"$point")
      if (point.toLight.z <= 0) assert(byLight(i) == Pga3dVector.zero)
    }
  }

  deviceTest("a normal that turns inside a pixel widens the lobe by its variance, up to a limit; a flat one leaves roughness as it is, down to the least") {
    val random = new Random(35)
    val points = ArraySeq.tabulate(5000) { i =>
      def turn(): Pga3dVector = TestCameras.vector(random, 1) * (if (i % 10 == 0) 0 else Math.pow(10, random.between(-3.0, 0.3)))
      TurnedNormal(turn(), random.nextFloat(), turn(), Pad())
    }
    val found = answers(points, "vec4(widenedRoughness(from.roughness, from.turnX, from.turnY), 0.0, 0.0, 0.0)", ViewGlsl.brdf)
    val least = 0.045
    for ((point, answer) <- points.zip(found)) {
      val variance = (point.turnX.normSquare + point.turnY.normSquare) / Math.PI
      val expected = Math.max(Math.pow(Math.min(Math.pow(point.roughness, 4) + Math.min(variance, 0.18), 1), 0.25), least)
      assert(Math.abs(answer.x - expected) < 1e-6, s"$point")
    }
  }
}
