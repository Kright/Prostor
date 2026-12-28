package me.kright.prostor.light

import me.kright.gametools.pga3d.geom.Pga3dViewWindow
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.glsl.{Answer, GlslPiece}
import me.kright.prostor.model.*
import me.kright.prostor.scene.{LodByError, Scene, TestScenes, TestShapes}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.{GpuStruct, GpuUntypedAddress, Pad}
import org.scalactic.Tolerance

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.{Random, Using}

/** @param place metres from the origin of the frame */
final case class LitPlace(place: Pga3dVector, cell: Float, light: GpuUntypedAddress, pad: Pad[8] = Pad()) derives GpuStruct

/** the light of lamps on places in the air and on surfaces */
class LampLightSuite extends GlslDeviceSuite, Tolerance {
  private val inAir = new GlslPiece("in_air", ArraySeq.empty,
    """vec3 inAir(uvec2 light, vec3 place, float cell) {
      |  vec3 lux = vec3(0.0);
      |  for (int i = 0; i < airLampCount(light, place); i++) {
      |    vec3 towards;
      |    float metres;
      |    lux += airLamp(light, place, i, cell, towards, metres);
      |  }
      |  return lux;
      |}
      |""".stripMargin, LightGlsl.airLight)

  private val eye = Pga3dPoint(70_003.7, 12.5, -100_001.1)

  private def shineOf(lamp: LampVolume, candela: Double, inner: Double, lensArea: Double, place: Pga3dPoint): Double = {
    val way = place - lamp.place
    val metres = way.norm
    val share = Math.clamp((way.antiDotI(lamp.axis) / metres - lamp.cosine) / (Math.cos(inner) - lamp.cosine), 0.0, 1.0)
    val left = Math.max(1 - Math.pow(metres / lamp.reach, 4), 0)
    candela * share * share * (3 - 2 * share) * left * left / (metres * metres + lensArea / Math.PI)
  }

  private def lumenOf(beam: Beam): Double = {
    val count = 200_000
    (0 until count).map { i =>
      val z = 1 - (2 * i + 1.0) / count
      val across = Math.sqrt(1 - z * z)
      beam.towards(across * Math.cos(2.39996323 * i), across * Math.sin(2.39996323 * i), z)
    }.sum * 4 * Math.PI / count
  }

  /** the lux of lamps of a grid each or of one, at places */
  private def luxOf(rows: ArraySeq[LampRow], volumes: ArraySeq[LampVolume], places: ArraySeq[Pga3dPoint], isMoving: Int => Boolean, cell: Double = 0)
                   (using device: VulkanDevice): ArraySeq[Answer] = withScope { scope =>
    val viewpoint = Viewpoint(eye, ArraySeq(ViewGroup(Camera(eye, Pga3dVector(0, 0, 1), Pga3dVector(0, 1, 0), Pga3dViewWindow.symmetric(1, 1)), 0, 0, 8, 8)))
    val lamps = new FrameLamps
    for ((volume, i) <- volumes.zipWithIndex) (if (isMoving(i)) lamps.moving else lamps.still).put(i, volume)
    val list = device.queue.record("test/lamps")(lamps.write(_, viewpoint, rows.size)(i => rows(i)))
    val asked = places.map(place => LitPlace(place - viewpoint.origin, cell.toFloat, lamps.address))
    val found = answers(asked, "vec4(inAir(from.light, from.place, from.cell), 0.0)", inAir)
    device.queue.submit(list)
    found
  }

  deviceTest("a place anywhere, behind the eye too, in the near cube and out of it, gets the light of all lamps that reach it, those that stand and those that move") {
    val random = new Random(5)
    val (inner, outer) = (0.6, 1.2)
    val lamps = ArraySeq.tabulate(400)(i => Lamp(Beam.cone(100 + i, inner, outer), LampColor.white, reach = random.between(5.0, 60.0)))
    val poses = lamps.map(_ => Pga3dTranslator.addVector(eye.toVectorUnsafe + TestCameras.vector(random, 100)).geometric(TestCameras.rotor(random)))
    val volumes = lamps.zip(poses).map((lamp, pose) => LampVolume.of(lamp, pose))
    val lens = SeenArea.ball(2)
    val rows = lamps.zip(poses).map((lamp, pose) => LampRow.of(lamp, BeamPictures.none, Placement(pose), lens))
    val places = ArraySeq.fill(4000)(eye + TestCameras.vector(random, 120))
    val expected = places.map(place => lamps.indices.map(i => shineOf(volumes(i), 100 + i, inner, Math.PI, place)).sum)
    assert(expected.count(_ > 0.1) > 1000 && expected.count(_ == 0) > 100)
    for (isMoving <- ArraySeq[Int => Boolean](_ => false, _ => true, _ % 3 == 0)) {
      for ((found, i) <- luxOf(rows, volumes, places, isMoving).zipWithIndex) {
        assert(found.y.toDouble === expected(i) +- (0.02 * expected(i) + 1e-3), s"${places(i)}")
      }
    }
  }

  deviceTest("a place with three hundred lamps gets the light of all") {
    val lamp = Lamp(Beam.point(10), LampColor.white, reach = 100)
    val pose = Pga3dTranslator.addVector(eye.toVectorUnsafe).toMotor
    val row = LampRow.of(lamp, BeamPictures.none, Placement(pose), SeenArea.none)
    val places = ArraySeq(eye + Pga3dVector(10, 0, 0), eye + Pga3dVector(0, 60, 0))
    for (isMoving <- ArraySeq[Int => Boolean](_ => false, _ => true)) {
      val found = luxOf(ArraySeq.fill(300)(row), ArraySeq.fill(300)(LampVolume.of(lamp, pose)), places, isMoving).map(_.y.toDouble)
      assert(found(0) === 30.0 +- 0.1 && found(1) === 3000.0 / 3600 * 0.757 +- 0.01)
    }
  }

  deviceTest("cells of air around a lamp have all of its light, wherever in its cell the lamp is and however it is turned, and those behind it have none") {
    val random = new Random(11)
    val headlamp = Lamp(Beam.picture(way => if (Math.abs(way.x / way.z) < 0.7 && Math.abs(way.y / way.z) < 0.34) 3000 * Math.exp(-Math.pow(way.x / way.z / 0.4, 2)) else 0, width = 1.4, height = 0.68), LampColor.white, reach = 120)
    val lamps = ArraySeq("a headlamp" -> headlamp, "a cone" -> Lamp(Beam.cone(1000, 0.3, 0.6), LampColor.white, reach = 120), "a lamp all around" -> Lamp(Beam.point(1000), LampColor.white, reach = 120))
    withScope { scope =>
      val pictures = scope(new BeamPictures)
      for ((name, lamp) <- lamps; cell <- ArraySeq(0.35, 1.05, 3.15)) {
        val shares = for (_ <- 0 until 8) yield {
          val at = eye + TestCameras.vector(random, limit = 0.5 * cell)
          val pose = Pga3dTranslator.addVector(at.toVectorUnsafe).geometric(TestCameras.rotor(random))
          val cells = for (x <- ArraySeq.range(-5, 6); y <- ArraySeq.range(-5, 6); z <- ArraySeq.range(-5, 6)) yield eye + Pga3dVector(x, y, z) * cell
          val found = luxOf(ArraySeq(LampRow.of(lamp, pictures(lamp.beam), Placement(pose), SeenArea.none)), ArraySeq(LampVolume.of(lamp, pose)), cells, _ => false, cell).map(_.y.toDouble)
          for ((lux, place) <- found.zip(cells) if name != "a lamp all around" && (place - at).antiDotI(pose.axisZ) < -1.5 * cell) assert(lux == 0, s"$name, $cell m")

          // of the light in a ball of two and a half cells: along each way it is candela by the metres of it
          val radius = 2.5 * cell
          val inBall = (for ((lux, place) <- found.zip(cells)) yield {
            val part = ArraySeq.tabulate(1000)(i => place + Pga3dVector((i % 10 + 0.5) / 10 - 0.5, (i / 10 % 10 + 0.5) / 10 - 0.5, (i / 100 + 0.5) / 10 - 0.5) * cell)
            lux * part.count(p => (p - at).norm < radius) / 1000
          }).sum * cell * cell * cell
          inBall / (radius * lumenOf(lamp.beam))
        }
        info(f"$name, $cell m: ${shares.map(share => f"$share%.2f").mkString(" ")}")
        assert(shares.min > 0.8 && shares.max < 1.05)
      }
    }
  }

  deviceTest("lamps that are all far from the viewpoint light what is there and nothing near it") {
    val lamp = Lamp(Beam.point(1000), LampColor.white, reach = 50)
    val poses = ArraySeq.tabulate(40)(i => Pga3dTranslator.addVector(eye.toVectorUnsafe + Pga3dVector(500 + 200 * i, 0, 0)).toMotor)
    val rows = poses.map(pose => LampRow.of(lamp, BeamPictures.none, Placement(pose), SeenArea.none))
    val random = new Random(8)
    val near = ArraySeq.fill(500)(eye + TestCameras.vector(random, limit = 100))
    val found = luxOf(rows, poses.map(LampVolume.of(lamp, _)), near :+ (eye + Pga3dVector(510, 0, 0)), _ => false).map(_.y.toDouble)
    assert(found.init.forall(_ == 0) && found.last === 10.0 +- 0.1)
  }

  deviceTest("within its lens a lamp gives as much as a disc of its size, and nothing from its reach on") {
    val lamp = Lamp(Beam.point(1000), LampColor.white, reach = 10)
    val pose = Pga3dTranslator.addVector(eye.toVectorUnsafe).toMotor
    val row = LampRow.of(lamp, BeamPictures.none, Placement(pose), SeenArea.disc(1))
    val places = ArraySeq(0.0, 1e-6, 0.5, 5.0, 9.9, 10.0, 10.5).map(x => eye + Pga3dVector(x, 0, 0))
    val found = luxOf(ArraySeq(row), ArraySeq(LampVolume.of(lamp, pose)), places, _ => false).map(_.y.toDouble)
    assert(found(0) === 4000.0 +- 40.0 && found(1) === 4000.0 +- 40.0 && found(2) === 2000.0 +- 20.0)
    assert(found(3) === 1000 / 25.25 * 0.8789 +- 0.1)
    assert(found(4) > 0 && found(4) < 0.02 && found(5) < 1e-6 && found(6) == 0)
  }

  // --- on surfaces ---

  private val states = ArraySeq(
    Material("opaque", baseColor = LinearColor(0.5, 0.4, 0.3), roughness = 0.6, doubleSided = true),
    Material("cut-out", MaterialState.CutOut(0.5), roughness = 0.4, doubleSided = true),
    Material("blended", MaterialState.Blended, opacity = 0.5, roughness = 0.3, doubleSided = true),
    Material("glass", transmission = 0.75, roughness = 0.2, doubleSided = true),
    Material("marking", MaterialState.Marking(), opacity = 0.5, roughness = 0.5, doubleSided = true))

  /** what a viewer at zero sees who looks along z */
  private def drawn(environment: Environment, lamps: ArraySeq[(lamp: Lamp, pose: Pga3dMotor, lens: SeenArea)], fovY: Double = 0.8, from: Pga3dPoint = Pga3dPoint(0, 0, 0))
                   (fill: Arena ?=> Scene => Unit)(using device: VulkanDevice): HdrTestPixels = Using.resource(Arena.ofShared()) { arena =>
    withScope { scope =>
      val scene = scope(new Scene(glsl, environment, HdrPicture.formats(), new LodByError(pixels = 1), lighting = LampLighting))
      fill(using arena)(scene)
      val picture = scope(new HdrPicture("test", width = 320, height = 80))
      val viewpoint = Viewpoint(Camera(Pga3dTranslator.addVector(from.toVectorUnsafe).toMotor, fovY, aspect = 4), picture)
      val pictures = scope(new BeamPictures)
      val light = new FrameLamps
      for ((one, i) <- lamps.zipWithIndex) light.still.put(i, one.lamp, one.pose)
      device.queue.run("test/lit") { list =>
        light.write(list, viewpoint, lamps.size)(i => LampRow.of(lamps(i).lamp, pictures(lamps(i).lamp.beam), Placement(lamps(i).pose), lamps(i).lens))
        val draws = scene.prepass(list, scene.select(list, viewpoint), picture)
        scene.opaque(list, draws, light)
        scene.blended(list, draws, light)
        picture.resolve(list)
      }
      HdrTestPixels.of(picture)
    }
  }

  private def sun(towards: Pga3dVector, lux: Double): Environment = {
    new PlainEnvironment(Dot.gray(0), Dot.gray(0), DirectionalLight(towards, Illuminance(lux, lux, lux)))
  }

  for ((name, isBack) <- ArraySeq("before" -> false, "behind" -> true); (side, z) <- ArraySeq("the viewer's side" -> -0.8, "the other side" -> 0.8)) {
    deviceTest(s"a far lamp on $side lights what is opaque, cut out, blended, glass and a marking as a sun of its lux does, seen from $name") {
      val towards = Pga3dVector(0.35, 0.4, z).normalizedByNorm
      val metres = 400.0
      val candela = 1000 * metres * metres
      val lamp = Lamp(Beam.point(candela), LampColor.white, reach = 1e5)
      val pose = Pga3dTranslator.addVector(towards * metres + Pga3dVector(0, 0, 6)).toMotor
      val angle = if (isBack) Math.PI - 0.3 else 0.3
      val turn = Pga3dRotor(s = Math.cos(angle / 2), xy = 0, xz = Math.sin(angle / 2), yz = 0)
      def row(scene: Scene)(using Arena): Unit = {
        for ((material, i) <- states.zipWithIndex) {
          scene.add(scene.load(Model(TestShapes.wall(1.4), material)), Pga3dTranslator.addVector(Pga3dVector(1.8 * i - 3.6, 0, 6)).geometric(turn))
        }
      }

      val byLamp = drawn(TestNight.clear, ArraySeq((lamp, pose, SeenArea.none)))(row)
      val bySun = drawn(sun(towards, 1000), ArraySeq.empty)(row)
      var lit = 0
      for ((x, y) <- byLamp.all) {
        val (a, b) = (byLamp.nits(x, y).g, bySun.nits(x, y).g)
        assert(a === b +- (0.03 * b + 0.02), s"$x, $y")
        if (b > 1) lit += 1
      }
      assert(if (z < 0) lit > 1500 else lit == 0, s"$lit pixels")
    }
  }

  deviceTest("the glint of a lamp in a mirror is as bright as its lens, not brighter") {
    val lamp = Lamp(Beam.point(1000), LampColor.white, reach = 1000)
    val pose = Pga3dTranslator.addVector(Pga3dVector(0, 0, -10)).toMotor
    val mirror = Material("mirror", baseColor = LinearColor.white, metallic = 1, roughness = 0)
    for (across <- ArraySeq(1.0, 0.3)) {
      val seen = drawn(TestNight.clear, ArraySeq((lamp, pose, SeenArea.disc(across))), fovY = 0.1)(scene => scene.add(scene.load(Model(TestShapes.wall(4), mirror)), TestScenes.at(0, 0, 5)))
      val brightest = seen.all.map((x, y) => seen.nits(x, y).g).max
      assert(brightest / (1000 / (Math.PI * across * across / 4)) === 0.92 +- 0.1, s"a lens of $across m")
    }
  }

  deviceTest("from afar a surface shows the mean of a picture of a beam, near by its stripes") {
    def stripes(way: Pga3dVector): Double = if (Math.floor(way.x / way.z * 128 / Math.tan(0.5)).toInt % 2 == 0) 1000 else 0

    val lamp = Lamp(Beam.picture(stripes, width = 1, height = 1), LampColor.white, reach = 1000)
    def contrast(metres: Double): Double = {
      val pose = Pga3dTranslator.addVector(Pga3dVector(0, 0, metres - 10)).toMotor
      val seen = drawn(TestNight.clear, ArraySeq((lamp, pose, SeenArea.none)), fovY = 0.12) { scene =>
        scene.add(scene.load(Model(TestShapes.wall(200), Material("white", baseColor = LinearColor.white, roughness = 1))), TestScenes.at(0, 0, metres))
      }
      val middle = for (x <- 150 to 170) yield seen.nits(x, 40).g
      assert(middle.sum / middle.size === 500.0 / 100 / Math.PI +- 0.3)
      (middle.max - middle.min) / middle.max
    }

    assert(contrast(metres = 200) < 0.15 && contrast(metres = 11) > 0.9)
  }

  deviceTest("two viewpoints in one frame, kilometres apart, are lit apart: one by a lamp, one by two in the same place, of which one moves, twice as bright") {
    val lamp = Lamp(Beam.point(1000), LampColor.white, reach = 50)
    val places = ArraySeq(Pga3dVector(0, 0, 0), Pga3dVector(5000, 0, 3000))
    val poses = ArraySeq(places(0), places(1), places(1)).map(place => Pga3dTranslator.addVector(place + Pga3dVector(1, 1, 1)).toMotor)
    withScope { scope =>
      Using.resource(Arena.ofShared()) { arena =>
        given Arena = arena
        val scene = scope(new Scene(glsl, TestNight.clear, HdrPicture.formats(), new LodByError(pixels = 1), lighting = LampLighting))
        val white = scene.load(Model(TestShapes.wall(4), Material("white", roughness = 1)))
        for (place <- places) scene.add(white, Pga3dTranslator.addVector(place + Pga3dVector(0, 0, 5)).toMotor)
        val pictures = ArraySeq.fill(2)(scope(new HdrPicture("test", width = 64, height = 64)))
        val light = new FrameLamps
        for ((grid, i) <- ArraySeq(light.still, light.still, light.moving).zipWithIndex) grid.put(i, lamp, poses(i))
        device.queue.run("test/two") { list =>
          for ((picture, place) <- pictures.zip(places)) {
            val viewpoint = Viewpoint(Camera(Pga3dTranslator.addVector(place).toMotor, fovY = 0.6, aspect = 1), picture)
            light.write(list, viewpoint, 3)(i => LampRow.of(lamp, BeamPictures.none, Placement(poses(i)), SeenArea.none))
            scene.opaque(list, scene.prepass(list, scene.select(list, viewpoint), picture), light)
            picture.resolve(list)
          }
        }
        val seen = pictures.map(HdrTestPixels.of(_))
        assert(seen(0).nits(32, 32).g > 5)
        for ((x, y) <- seen(0).all) assert(2 * seen(0).nits(x, y).g === seen(1).nits(x, y).g +- 0.2)
      }
    }
  }

  deviceTest("a grid with a lamp that is not written is refused, a lamp in no grid lights nothing") {
    val viewpoint = Viewpoint(eye, ArraySeq(ViewGroup(Camera(Pga3dMotor.id, fovY = 1, aspect = 1), 0, 0, 8, 8)))
    val lamps = new FrameLamps
    lamps.moving.put(3, Lamp(Beam.point(1)), Pga3dMotor.id)
    val row = LampRow.of(Lamp(Beam.point(1000)), BeamPictures.none, Placement(Pga3dTranslator.addVector(eye.toVectorUnsafe).toMotor), SeenArea.none)
    val message = intercept[IllegalArgumentException](device.queue.run("test/refused")(lamps.write(_, viewpoint, 3)(_ => row))).getMessage
    assert(message == "the lamp 3 is in a grid and 3 lamps are written")
    assert(luxOf(ArraySeq(row), ArraySeq.empty, ArraySeq(eye + Pga3dVector(1, 0, 0)), _ => false).head.y == 0)
  }
}
