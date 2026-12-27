package me.kright.prostor.light

import me.kright.gametools.pga3d.*
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.view.TestCameras
import me.kright.prostor.light.shadow.MapViews
import me.kright.prostor.model.{Material, MaterialState, Model, Placement, SeenArea, SolidMesh}
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.VulkanDevice
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** Balls over a floor under lamps, far from zero. */
class LampMapsSuite extends SceneSuite {
  private val start = Pga3dPoint(300_000.3, 1.7, -700_000.6)
  private val up = Pga3dVector(0, 1, 0)
  private val air = Pga3dVector.zero
  private val down = TestNight.facing(Pga3dVector(0, -1, 0))

  private def withLamps(settings: LampShadows = LampShadows(), lods: LodRule[?] = new OneVersion(0))(body: LampScene => Unit)(using VulkanDevice): Unit = {
    withScope(scope => body(scope(new LampScene(glsl, settings, lods))))
  }

  private def from(eye: Pga3dPoint) = looking(eye, 1280, 800)

  private def at(x: Double, y: Double, z: Double): Pga3dPoint = Pga3dPoint(start.x + x, y, start.z + z)

  private def placed(center: Pga3dPoint, radius: Double): Placement = Placement(Pga3dTranslator.addVector(center.toVectorUnsafe).toMotor, radius)

  private def poseOf(place: Pga3dPoint, turn: Pga3dRotor = down): Pga3dMotor = Pga3dTranslator.addVector(place.toVectorUnsafe).geometric(turn)

  private def floor(scene: Scene): Unit = {
    val turned = Pga3dTranslator.addVector(Pga3dVector(start.x, 0, start.z)).geometric(Pga3dRotor.rotation(from = Pga3dVector(0, 0, -1), to = up))
    scene.add(scene.load(Model(TestShapes.wall(side = 2000, cells = 50), Material("floor"))), turned)
  }

  private def ball(scene: Scene, center: Pga3dPoint, radius: Double, state: MaterialState = MaterialState.Opaque): CastingBall = {
    CastingBall(scene.add(scene.load(Model(TestShapes.sphere(rings = 24), Material("ball", state))), placed(center, radius)), center, radius)
  }

  private def balls(scene: Scene, random: Random, count: Int, within: Double, largest: Double = 0.8): ArraySeq[CastingBall] = {
    val models = ArraySeq(MaterialState.Opaque, MaterialState.CutOut(0.5)).map(state => scene.load(Model(TestShapes.sphere(rings = 24), Material(state.toString, state))))
    ArraySeq.fill(count) {
      val center = at(random.between(-within, within), random.between(0.5, 5.0), random.between(-within, within))
      val radius = random.between(0.2, largest)
      CastingBall(scene.add(models(random.nextInt(models.size)), placed(center, radius)), center, radius)
    }
  }

  private def move(scene: Scene, ball: CastingBall, to: Pga3dPoint): Unit = {
    ball.center = to
    scene.move(ball.node, placed(to, ball.radius))
  }

  private def someLamp(random: Random): Lamp = {
    val reach = random.between(12.0, 40.0)
    val outer = random.between(0.3, 1.5)
    val beam = random.nextInt(5) match {
      case 0 | 1 => Beam.point(100)
      case 2 | 3 => Beam.cone(100, outer / 2, outer)
      case _ => aside(random)
    }
    Lamp(beam, LampColor.white, reach)
  }

  /** a window somewhere ahead, wide or high, the axis may be out of it */
  private def aside(random: Random): Beam = {
    val (left, bottom) = (random.between(-0.4, 0.9), random.between(-0.4, 0.9))
    Beam.window(_ => 100, left, right = random.between(0.1, 0.9) - Math.min(left, 0), bottom, top = random.between(0.1, 0.9) - Math.min(bottom, 0), columns = 8)
  }

  private def lamps(light: FrameLamps, random: Random, count: Int, within: Double): Unit = {
    for (i <- 0 until count) {
      val towards = Pga3dVector(random.between(-1.0, 1.0), -0.7, random.between(-1.0, 1.0)).normalizedByNorm
      light.still.put(i, someLamp(random), poseOf(at(random.between(-within, within), random.between(6.0, 10.0), random.between(-within, within)), TestNight.facing(towards)))
    }
  }

  private def shinesAlong(lamp: LampVolume, ray: Pga3dVector): Boolean = {
    val ahead = ray.antiDotI(lamp.axis)
    val window = lamp.window
    val x = ray.antiDotI(window.toLeft) / ahead
    val y = ray.antiDotI(Pga3dVector.crossRightHanded(lamp.axis, window.toLeft)) / ahead
    ahead > lamp.cosine * ray.norm && (!window.isThere || x < window.left && -x < window.right && -y < window.bottom && y < window.top)
  }

  private def volumeOf(light: FrameLamps, number: Int): LampVolume = {
    if (light.moving.has(number)) light.moving.volumes(number) else light.still.volumes(number)
  }

  /** 0 in the shadow, 1 in the light, none where an edge or, in the air, the floor is near
   *
   * @param edge radians */
  private def expected(balls: ArraySeq[CastingBall], asked: ProbedPlace, lamp: LampVolume, edge: Double): Option[Double] = {
    val ray = asked.place - lamp.place
    val toFloor = lamp.place.y / Math.sin(Math.max(Math.asin(-ray.y / ray.norm) + edge, 1e-6))
    if (asked.triangle == air && toFloor < (1.05 + 2 * edge) * ray.norm + 0.2) return None

    val shares = balls.map { ball =>
      val to = ball.center - lamp.place
      val between = Math.acos(Math.clamp((to.x * ray.x + to.y * ray.y + to.z * ray.z) / (to.norm * ray.norm), -1.0, 1.0))
      val half = if (to.norm > ball.radius) Math.asin(ball.radius / to.norm) else Math.PI
      if (between > half + edge || asked.triangle == air && (1 + 2 * edge) * ray.norm < to.norm - ball.radius - 0.2) Some(1.0)
      else if (between < half - edge && ray.norm > to.norm + ball.radius + 0.2 + 0.05 * ray.norm) Some(0.0)
      else None
    }
    if (shares.contains(Some(0.0))) Some(0) else if (shares.contains(None)) None else Some(1)
  }

  /** places that lamps shine at, on the floor and in the air, many of them behind balls */
  private def places(light: FrameLamps, random: Random, count: Int, perLamp: Int, balls: ArraySeq[CastingBall] = ArraySeq.empty): ArraySeq[ProbedPlace] = {
    val found = for (number <- 0 until count; lamp = volumeOf(light, number) if lamp.reach > 0; i <- 0 until perLamp) yield {
      val near = balls.filter(ball => (ball.center - lamp.place).norm < 0.7 * lamp.reach)
      val ray =
        if (near.isEmpty || i % 2 == 0) TestCameras.vector(random, 1).normalizedByNorm
        else {
          val ball = near(random.nextInt(near.size))
          (ball.center + TestCameras.vector(random, 1.5 * ball.radius) - lamp.place).normalizedByNorm
        }
      val metres = lamp.reach * Math.cbrt(random.between(0.02, 1.0))
      val onFloor = -lamp.place.y / ray.y
      if (!shinesAlong(lamp, ray)) None
      else if (i % 3 > 0 && onFloor > 0 && onFloor < lamp.reach) Some(ProbedPlace(lamp.place + ray * onFloor, up, number))
      else if (lamp.place.y + ray.y * metres > 0.3) Some(ProbedPlace(lamp.place + ray * metres, air, number))
      else None
    }
    found.flatten.to(ArraySeq)
  }

  /** bytes of images: a driver adds some */
  private def withPadding(megabytes: Int): Long = (megabytes * 1.05 * (1 << 20)).toLong

  private def requireShadows(scene: LampScene, balls: ArraySeq[CastingBall], eye: Pga3dPoint, random: Random, what: String, perLamp: Int = 1500, leastDark: Int = 50)(using VulkanDevice): Unit = {
    val asked = places(scene.light, random, Math.max(scene.light.still.end, scene.light.moving.end), perLamp, balls)
    while (scene.maps.report.waiting > 0) scene.frame(from(eye))
    val shares = scene.frame(from(eye), asked)
    var dark, light = 0
    for ((place, share) <- asked.zip(shares)) {
      val lamp = volumeOf(scene.light, place.number)
      val shown = scene.maps.lamps(place.number).shown
      for (known <- expected(balls, place, lamp, edge = 6 / Math.min(shown.perX, shown.perY)) if scene.maps.lamps(place.number).fading == 0) {
        assert(Math.abs(share - known) < 0.02, s"$what: $share and not $known at $place, ${(place.place - lamp.place).norm} m from $lamp, ${shown.faces} faces of ${shown.side}, drawn: ${scene.maps.lamps(place.number).isDrawn}")
        if (known == 0) dark += 1 else light += 1
      }
    }
    info(s"$what: $dark in the shadow, $light in the light")
    assert(dark > leastDark && light > 500)
  }

  deviceTest("a place is in the shadow of a lamp where something stands between them, for cones and points of any size and turn, on the floor and in the air") {
    withLamps(LampShadows(texelsAFrame = Int.MaxValue)) { scene =>
      floor(scene.scene)
      val random = new Random(1)
      val things = balls(scene.scene, random, count = 150, within = 40)
      lamps(scene.light, random, count = 60, within = 40)
      scene.settle(from(start))
      for ((towards, i) <- ArraySeq(Pga3dVector(0, -1, 0), Pga3dVector(0, 0, 1), Pga3dVector(-1, 0, 0)).zipWithIndex) {
        scene.light.still.put(60 + i, Lamp(Beam.cone(100, 0.5, 1.2), LampColor.white, reach = 25), poseOf(at(10 * i, 7, -10), TestNight.facing(towards)))
      }
      requireShadows(scene, things, start, random, "at once")
      assert(scene.maps.lamps.map(_.shown.faces).toSet == Set(1, 6))
      assert((0 until 60).count(volumeOf(scene.light, _).window.isThere) > 5)
    }
  }

  deviceTest("a window has texels as fine as it is narrow, that lean with the lamp") {
    withLamps() { scene =>
      floor(scene.scene)
      val low = Beam.window(_ => 100, left = 0.35, right = 0.35, bottom = 0.15, top = 0.02)
      val lean = Pga3dRotor.rotation(from = up, to = Pga3dVector(0.3, 1, 0).normalizedByNorm)
      for ((beam, i) <- ArraySeq(low, Beam.cone(100, 0.3, low.outer)).zipWithIndex) scene.light.still.put(i, Lamp(beam, LampColor.white, reach = 60), poseOf(at(3 * i, 0.6, 0), lean))
      scene.settle(from(start))
      val (window, cone) = (scene.maps.lamps(0).shown, scene.maps.lamps(1).shown)
      assert(window.side == cone.side && window.perX > cone.perX && window.perY > 4 * cone.perY && cone.perX == cone.perY)
      // a post that leans with the lamp has its edges along the texels, so no share differs along them
      val post = SolidMesh.box("post", Pga3dAABB(Pga3dPoint(-0.05, -0.3, 0), Pga3dPoint(0.05, 0.3, 0.01)))
      scene.scene.add(scene.scene.load(Model(post, Material("post"))), Placement(poseOf(at(0, 0.6, 5), lean)))
      scene.settle(from(start))
      val pose = poseOf(at(0, 0.6, 0), lean)
      val shares = scene.frame(from(start), ArraySeq.tabulate(200)(i => ProbedPlace(Placement(pose)(Pga3dPoint(0.1, -0.05 - 0.002 * i, 10)), air, 0)))
      assert(shares.max - shares.min < 0.01 && shares.min > 0.05 && shares.max < 0.95, s"${shares.min} to ${shares.max}")
    }
  }

  deviceTest("a lamp that shines all around turns and nothing is drawn, a cone is drawn anew") {
    withLamps() { scene =>
      floor(scene.scene)
      val things = balls(scene.scene, new Random(3), count = 40, within = 10)
      def turned(angle: Double): Pga3dMotor = poseOf(at(0, 6, 0), Pga3dRotor.rotation(from = Pga3dVector(1, 0, 0), to = Pga3dVector(Math.cos(angle), 0, Math.sin(angle))))
      val spots = Lamp(Beam.around(way => if (way.z > -0.9 && Math.sin(20 * way.x) > 0) 100 else 0, side = 129), LampColor.white, reach = 25)
      val cone = Lamp(Beam.cone(100, 0.3, 0.6), LampColor.white, reach = 25)
      for ((lamp, isDrawn) <- Seq((spots, false), (cone, true))) {
        scene.light.moving.put(0, lamp, turned(0))
        scene.settle(from(start))
        for (i <- 1 until 20) {
          scene.light.moving.put(0, lamp, turned(0.1 * i))
          scene.frame(from(start))
          assert(scene.drawn > 0 == isDrawn, s"$i")
        }
        if (!isDrawn) {
          requireShadows(scene, things, start, new Random(4), "turned", leastDark = 20)
          move(scene.scene, things.head, things.head.center + Pga3dVector(0.5, 0, 0))
          scene.frame(from(start))
          assert(scene.drawn > 0)
        }
      }
    }
  }

  deviceTest("a shadow goes on evenly from one face of a point to the next") {
    withLamps() { scene =>
      floor(scene.scene)
      scene.light.still.put(0, Lamp(Beam.point(100), LampColor.white, reach = 40), poseOf(at(0, 8, 0)))
      for (i <- 0 until 3) ball(scene.scene, at(4 + 0.05 * i, 4, 2 * i - 4), 0.5)
      // the edge of its shadow goes along the seam, a little aslant
      val plank = SolidMesh.box("plank", Pga3dAABB(Pga3dPoint(0, 0, -0.5), Pga3dPoint(1, 0.5, 0.5)))
      scene.scene.add(scene.scene.load(Model(plank, Material("plank"))), Placement(poseOf(at(4, 4, 3), Pga3dRotor.rotation(from = Pga3dVector(0, 0, 1), to = Pga3dVector(0.01, 0, 1).normalizedByNorm))))
      def across(x: Double): ArraySeq[Double] = scene.frame(from(start), ArraySeq.tabulate(2000)(i => ProbedPlace(at(x, 0, 0.01 * i - 10), up, 0)))
      val (onOne, onOther) = (across(8 - 1e-4), across(8 + 1e-4))
      assert(onOne.count(share => share > 0.1 && share < 0.9) > 40)
      val steps = onOne.zip(onOther).map((one, other) => Math.abs(one - other))
      info(f"${steps.max}%.3f, mean ${steps.sum / steps.count(_ > 0)}%.4f")
      // the two faces cut the edge of a shadow by texels of their own: a half of one is so much of a tent
      assert(steps.max < 0.5 * 16 / 52)
    }
  }

  deviceTest("a lamp that reaches 20 cm has shadows too") {
    withLamps() { scene =>
      floor(scene.scene)
      scene.light.still.put(0, Lamp(Beam.point(1), LampColor.white, reach = 0.2), poseOf(at(0, 0.15, 0)))
      ball(scene.scene, at(0.05, 0.05, 0), 0.02)
      assert(scene.frame(from(start), ArraySeq(ProbedPlace(at(0, 0, 0.03), up, 0), ProbedPlace(at(0.075, 0, 0), up, 0))).map(Math.round) == ArraySeq(1, 0))
    }
  }

  deviceTest("a ball that moves is drawn anew in the maps it leaves and comes into, a part of them, and in no other; all are then as if drawn at once") {
    withLamps() { scene =>
      floor(scene.scene)
      for (i <- 0 until 10) scene.light.still.put(i, Lamp(if (i % 2 == 0) Beam.point(100) else Beam.cone(100, 0.5, 1), LampColor.white, reach = 12), poseOf(at(20 * i, 8, 0)))
      val one = ball(scene.scene, at(0, 1, 0), 0.5)
      scene.settle(from(start))
      for (step <- 1 to 9) {
        move(scene.scene, one, at(20 * step, 1, 0.3))
        val random = new Random(step)
        val asked = places(scene.light, random, 10, perLamp = 500)
        val kept = scene.frame(from(start), asked)
        assert(scene.drawn == 2, s"step $step")
        val whole = ArraySeq(step - 1, step).map(i => scene.maps.lamps(i).shown).map(map => map.side.toLong * map.side).sum
        assert(scene.maps.texelsDrawn < 0.1 * whole, s"step $step")
        for ((share, atOnce) <- kept.zip(scene.drawnAtOnce(from(start), asked))) assert(Math.abs(share - atOnce) < 1e-3, s"step $step")
      }
      scene.frame(from(start))
      assert(scene.drawn == 0)
      scene.scene.show(one.node, isShown = false)
      requireLitUnder(scene, one)
      scene.scene.show(one.node)
      requireDarkUnder(scene, one)
      scene.scene.remove(one.node)
      requireLitUnder(scene, one)
    }
  }

  private def shareUnder(scene: LampScene, one: CastingBall, lamp: Int = 9): Double = {
    scene.frame(from(start), ArraySeq(ProbedPlace(Pga3dPoint(one.center.x, 0, one.center.z), up, lamp))).head
  }

  private def requireLitUnder(scene: LampScene, one: CastingBall): Unit = assert(shareUnder(scene, one) > 0.99)

  private def requireDarkUnder(scene: LampScene, one: CastingBall): Unit = assert(shareUnder(scene, one) < 0.3)

  deviceTest("on a walk among things and lamps that move, come and go every shadow is where it should be, and no lamp once drawn goes dark") {
    withLamps(LampShadows(texelsAFrame = 64 << 20, side = 1024)) { scene =>
      floor(scene.scene)
      scene.scene.framesToRest = 10
      val random = new Random(2)
      var things = balls(scene.scene, random, count = 100, within = 40, largest = 2)
      lamps(scene.light, random, count = 50, within = 40)
      for (frame <- 0 until 120) {
        for (ball <- things.take(15)) move(scene.scene, ball, ball.center + Pga3dVector(0.1, 0, 0.05))
        if (frame % 20 == 3) {
          scene.scene.remove(things.last.node)
          things = things.init
        }
        if (frame % 15 == 4) scene.light.still.put(frame / 15, someLamp(random), poseOf(at(random.between(-40.0, 40.0), 8, 0)))
        if (frame % 15 == 9) scene.light.still.remove(20 + frame / 15)
        if (frame % 15 == 12) scene.light.still.put(20 + frame / 15, someLamp(random), poseOf(at(random.between(-40.0, 40.0), 8, 0)))
        for (i <- 50 until 54) scene.light.moving.put(i, Lamp(Beam.cone(100, 0.5, 1), LampColor.white, reach = 20), poseOf(at(0.2 * frame - 4 * i + 200, 7, 10)))
        val eye = start + Pga3dVector(1.5 * frame - 60, 0, 0.1 * frame)
        if (frame % 20 == 19) requireShadows(scene, things, eye, random, s"frame $frame", leastDark = 30) else scene.frame(from(eye))
        assert(scene.maps.lamps.forall(lamp => lamp.side == 0 || lamp.isDrawn), s"frame $frame")
      }
    }
  }

  deviceTest("a lamp that shines through its own car: what it leaves out casts in others") {
    withLamps() { scene =>
      floor(scene.scene)
      val car = ball(scene.scene, at(0, 2, 0), 0.5)
      for (i <- 0 until 2) scene.light.still.put(i, Lamp(Beam.point(100), LampColor.white, reach = 12), poseOf(at(0, 8, 0)))
      scene.settle(from(start))
      assert(ArraySeq(0, 1).map(i => Math.rint(shareUnder(scene, car, lamp = i))) == ArraySeq(0, 0))
      scene.maps.except(1, scene.scene.groupOf(car.node))
      assert(ArraySeq(0, 1).map(i => Math.rint(shareUnder(scene, car, lamp = i))) == ArraySeq(0, 1))
      scene.maps.except(1, group = -1)
      assert(ArraySeq(0, 1).map(i => Math.rint(shareUnder(scene, car, lamp = i))) == ArraySeq(0, 0))
    }
  }

  deviceTest("the lens of a lamp casts no shadow in its light, what stands beside does") {
    withLamps() { scene =>
      floor(scene.scene)
      val glass = Material("lens", emission = me.kright.prostor.model.LinearColor(1, 1, 1))
      val lens = scene.scene.add(scene.scene.load(Model(TestShapes.sphere(rings = 24), glass)), placed(at(0.03, 7.76, 0.03), 0.1))
      scene.light.still.put(0, Lamp(Beam.point(100), LampColor.white, reach = 12), poseOf(at(0, 8, 0)))
      val under = ArraySeq(ProbedPlace(at(1, 0, 1), up, 0))
      assert(scene.frame(from(start), under).head < 0.01)
      scene.scene.lens(lens, lamp = 0)
      scene.maps.except(0, group = 1_000_000)
      assert(scene.frame(from(start), under).head > 0.99)
      ball(scene.scene, at(0.5, 4, 0.5), 0.5)
      assert(scene.frame(from(start), under).head < 0.01)
    }
  }

  deviceTest("by a budget of texels maps are drawn over some frames, a lamp is dark until its turn and what waits is told") {
    withLamps(LampShadows(texelsAFrame = 3 << 20)) { scene =>
      floor(scene.scene)
      val random = new Random(4)
      lamps(scene.light, random, count = 60, within = 60)
      val asked = places(scene.light, random, 60, perLamp = 20)
      var waiting = 60
      var frames = 0
      while (waiting > 0) {
        val shares = scene.frame(from(start), asked)
        frames += 1
        val drawn = scene.maps.lamps.filter(_.isDrawn).map(_.number).toSet
        assert(scene.maps.report.waiting == 60 - drawn.size && scene.maps.report.waiting < waiting && scene.maps.report.latest == (if (drawn.size == 60) 0 else frames))
        assert(scene.maps.texelsDrawn <= Math.max(3 << 20, scene.maps.lamps.map(lamp => lamp.texelsAt(lamp.side)).max))
        for ((place, share) <- asked.zip(shares)) assert(if (drawn(place.number)) share > 0.99 else share == 0.0, s"frame $frames, $place")
        waiting = scene.maps.report.waiting
      }
      assert(frames > 4)
    }
  }

  deviceTest("a budget of bytes is kept: sides are halved, then the farthest lamps shine through all, and it is told") {
    for ((megabytes, isShort) <- ArraySeq(256 -> false, 80 -> true, 16 -> true, 8 -> true)) {
      withLamps(LampShadows(megabytes, texelsAFrame = Int.MaxValue)) { scene =>
        floor(scene.scene)
        val random = new Random(5)
        val things = balls(scene.scene, random, count = 100, within = 40, largest = 3)
        lamps(scene.light, random, count = 60, within = 40)
        scene.settle(from(start))
        requireShadows(scene, things, start, random, s"$megabytes MB")
        val report = scene.maps.report
        assert(scene.maps.bytes <= withPadding(megabytes) && report.wanted > 16 && report.withoutMap == 0 && (report.smaller > 0) == isShort)
      }
    }
    withLamps(LampShadows(megabytes = 8, texelsAFrame = Int.MaxValue)) { scene =>
      floor(scene.scene)
      for (i <- 0 until 400) scene.light.still.put(i, Lamp(Beam.point(100), LampColor.white, reach = 12), poseOf(at(3 * i, 8, 0)))
      ball(scene.scene, at(0, 2, 0), 0.5)
      ball(scene.scene, at(3 * 399, 2, 0), 0.5)
      val shares = scene.frame(from(start), ArraySeq(ProbedPlace(at(0, 0, 0), up, 0), ProbedPlace(at(3 * 399, 0, 0), up, 399)))
      assert(shares.map(Math.round) == ArraySeq(0, 1) && scene.maps.report.withoutMap == 400 - 1024 / 6 && scene.maps.bytes <= withPadding(8))
    }
  }

  deviceTest("on a way of kilometres the maps that are kept stay where they were drawn") {
    withLamps() { scene =>
      floor(scene.scene)
      val things = balls(scene.scene, new Random(5), count = 40, within = 30, largest = 2)
      lamps(scene.light, new Random(6), count = 20, within = 30)
      for (metres <- ArraySeq(0.0, 300.0, 600.0, 1050.0, 0.0)) {
        val eye = start + Pga3dVector(metres, 0, 0)
        scene.settle(from(eye))
        requireShadows(scene, things, eye, new Random(7), s"$metres m", leastDark = 10)
      }
    }
  }

  deviceTest("the row of a lamp that has lost its map names none") {
    withLamps() { scene =>
      floor(scene.scene)
      for (i <- 0 until 2) scene.light.still.put(i, Lamp(Beam.point(100), LampColor.white, reach = 12), poseOf(at(3 * i, 8, 0)))
      scene.settle(from(start))
      scene.light.still.remove(0)
      scene.frame(from(start))
      assert(scene.maps.lamps(0).side == 0 && scene.maps.lamps(1).side > 0)
    }
  }

  deviceTest("two viewpoints in a frame have maps of their own") {
    withLamps(LampShadows(texelsAFrame = Int.MaxValue)) { scene =>
      floor(scene.scene)
      val random = new Random(6)
      val one = ball(scene.scene, at(0, 2, 0), 0.5)
      scene.light.still.put(0, Lamp(Beam.point(100), LampColor.white, reach = 12), poseOf(at(0, 8, 0)))
      withScope { scope =>
        val other = scope(new LampMaps(scene.scene, scene.placer, scene.maps.settings))
        for (step <- 1 to 5) {
          val was = one.center
          move(scene.scene, one, at(step, 2, 0))
          val under = ArraySeq(ProbedPlace(at(step * 8 / 6.0, 0, 0), up, 0), ProbedPlace(at((step - 1) * 8 / 6.0 - 2, 0, 0), up, 0))
          assert(scene.frame(from(start), under).map(Math.round) == ArraySeq(0, 1))
          assert(scene.frame(from(start + Pga3dVector(100, 0, 0)), under, other).map(Math.round) == ArraySeq(0, 1))
        }
        assert(scene.maps.lamps(0).shown.side == 1024 && other.lamps(0).shown.side == 128)
      }
    }
  }

  deviceTest("without `LampMaps.write` in a list its lamps are not written, for the rows of an earlier list are gone") {
    withLamps() { scene =>
      floor(scene.scene)
      val lamp = Lamp(Beam.point(100), LampColor.white, reach = 12)
      scene.light.still.put(0, lamp, poseOf(at(0, 8, 0)))
      scene.settle(from(start))
      val refused = intercept[IllegalStateException](summon[VulkanDevice].queue.run("test/forgotten") { list =>
        new FrameLamps().write(list, from(start), count = 1, maps = scene.maps)(_ => LampRow.of(lamp, BeamPictures.none, Placement.id, SeenArea.none))
      })
      assert(refused.getMessage.nn.contains("`LampMaps.write` goes before `FrameLamps.write`"))
    }
  }

  deviceTest("a frame that is given up is drawn by the next one, a map that lacked room is drawn anew") {
    withLamps(LampShadows(texelsAFrame = Int.MaxValue)) { scene =>
      floor(scene.scene)
      val random = new Random(7)
      val things = balls(scene.scene, random, count = 150, within = 40)
      lamps(scene.light, random, count = 60, within = 40)
      scene.giveUp(from(start))
      scene.settle(from(start))
      requireShadows(scene, things, start, random, "the first was given up")
      scene.settle(from(start))
      for (thing <- things.take(30)) move(scene.scene, thing, thing.center + Pga3dVector(1, 0, 0))
      scene.giveUp(from(start))
      requireShadows(scene, things, start, random, "one of a move was given up")
      scene.settle(from(start))
      scene.giveUp(from(start + Pga3dVector(100, 0, 0)))
      requireShadows(scene, things, start + Pga3dVector(100, 0, 0), random, "one of a walk was given up")

      scene.settle(from(start))
      val number = scene.maps.lamps.find(_.shown.faces == 6).get.number
      scene.maps.drawn(tag = MapViews.tag(number, face = 4), commands = 5000, isWhole = false)
      scene.frame(from(start))
      assert(scene.drawn == 1)
    }
  }

  deviceTest("a map whose size changes is mixed with the old one for a quarter of a second, and there is no lamp nor map without a need") {
    withLamps() { scene =>
      floor(scene.scene)
      scene.light.still.put(0, Lamp(Beam.point(100), LampColor.white, reach = 12), poseOf(at(0, 8, 0)))
      val one = ball(scene.scene, at(0, 2, 0), 0.5)
      scene.settle(from(start))
      val edge = ArraySeq.tabulate(100)(i => ProbedPlace(at(0.5 + 0.005 * i, 0, 0), up, 0))
      val near = scene.frame(from(start), edge)
      val steps = for (_ <- 0 until 20) yield scene.frame(from(start + Pga3dVector(60, 0, 0)), edge)
      val far = steps.last
      assert(near != far && steps(17) == far)
      for ((shares, i) <- steps.zipWithIndex; k <- edge.indices) {
        val old = Math.max(15 - i, 0) / 16.0
        assert(Math.abs(shares(k) - (old * near(k) + (1 - old) * far(k))) < 1e-3, s"step $i")
      }
      scene.light.still.put(0, Lamp(Beam.point(100), LampColor.white, reach = 12), poseOf(at(1, 8, 0)))
      scene.frame(from(start))
      assert(scene.maps.lamps(0).shown.side == 1024 && scene.maps.lamps(0).fading == 0)
      scene.light.still.remove(0)
      scene.frame(from(start))
      scene.light.still.put(1, Lamp(Beam.point(100), LampColor.white, reach = 12), poseOf(at(0, 8, 0)))
      assert(scene.maps.lamps(0).shown.faces == 0)
    }
  }

  deviceTest("without lamps nothing is made") {
    withLamps() { scene =>
      floor(scene.scene)
      scene.frame(from(start))
      assert(scene.maps.bytes == 0 && scene.drawn == 0)
    }
  }
}
