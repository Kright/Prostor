package me.kright.prostor.light

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.*
import me.kright.prostor.glsl.ReplacingCompiler
import me.kright.prostor.model.{Material, MaterialState, Mesh, Model, Placement}
import me.kright.prostor.scene.*
import me.kright.prostor.view.{DirectionalLight, Illuminance}
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanDevice}
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** a ball in the scene that casts */
final case class CastingBall(node: SceneNode, var center: Pga3dPoint, radius: Double)


/** Balls over a floor, far from zero. */
class SunMapsSuite extends SceneSuite {
  private val start = Pga3dPoint(300_000.3, 1.7, -700_000.6)
  private val small512 = SunShadows(side = 512, levels = 5, nearest = 12)
  private val up = Pga3dVector(0, 1, 0)
  private val air = Pga3dVector.zero

  private def withSun(suns: TestSuns, settings: SunShadows = small512, lods: LodRule[?] = new OneVersion(0), compiler: ShaderCompiler = glsl)(body: SunScene => Unit)
                     (using VulkanDevice): Unit = {
    withScope(scope => body(scope(new SunScene(compiler, suns, settings, lods))))
  }

  private def from(eye: Pga3dPoint) = looking(eye, 1280, 800)

  private def placed(center: Pga3dPoint, radius: Double): Placement = Placement(Pga3dTranslator.addVector(center.toVectorUnsafe).toMotor, radius)

  private def floor(scene: Scene): Unit = {
    val turned = Pga3dTranslator.addVector(Pga3dVector(start.x, 0, start.z)).geometric(Pga3dRotor.rotation(from = Pga3dVector(0, 0, -1), to = up))
    scene.add(scene.load(Model(TestShapes.wall(side = 20_000, cells = 50), Material("floor"))), turned)
  }

  private def balls(scene: Scene, random: Random, count: Int, within: Double): ArraySeq[CastingBall] = {
    val models = ArraySeq(MaterialState.Opaque, MaterialState.CutOut(0.5)).map(state => scene.load(Model(TestShapes.sphere(rings = 24), Material(state.toString, state))))
    ArraySeq.fill(count) {
      val far = within * Math.pow(random.nextDouble(), 2)
      val turn = random.between(0, 2 * Math.PI)
      val radius = Math.max(random.between(0.3, 1.0), 0.04 * far)
      val center = Pga3dPoint(start.x + far * Math.cos(turn), radius * random.between(0.0, 3.0), start.z + far * Math.sin(turn))
      CastingBall(scene.add(models(random.nextInt(models.size)), placed(center, radius)), center, radius)
    }
  }

  private def move(scene: Scene, ball: CastingBall, to: Pga3dPoint): Unit = {
    ball.center = to
    scene.move(ball.node, placed(to, ball.radius))
  }

  /** 0 in the shadow, 1 in the light, none where an edge is near
   *
   * @param edge metres across the light */
  private def expected(balls: ArraySeq[CastingBall], place: Pga3dPoint, towards: Pga3dVector, edge: Double): Option[Double] = {
    // the floor around a place goes along the light too
    val onFloor = 1 / towards.y
    val shares = balls.map { ball =>
      val to = ball.center - place
      val along = to.x * towards.x + to.y * towards.y + to.z * towards.z
      val beside = Math.sqrt(Math.max(to.normSquare - along * along, 0)) - ball.radius
      if (beside > edge || along < -ball.radius - onFloor * edge) Some(1.0)
      else if (beside < -edge && along > ball.radius + onFloor * edge) Some(0.0)
      else None
    }
    if (shares.contains(Some(0.0))) Some(0) else if (shares.contains(None)) None else Some(1)
  }

  /** of the coarsest texels read at a place, metres */
  private def texelAt(maps: SunMaps, eye: Pga3dPoint, place: Pga3dPoint): Double = {
    maps.settings.texelOf(maps.levels.count(level => 0.7 * level.texel * maps.settings.side / 2 < (place - eye).norm))
  }

  /** places on the floor and in the air, more of them near the eye */
  private def places(random: Random, eye: Pga3dPoint, count: Int, within: Double): ArraySeq[(place: Pga3dPoint, triangle: Pga3dVector)] = ArraySeq.tabulate(count) { i =>
    val far = within * Math.pow(random.nextDouble(), 3)
    val turn = random.between(0, 2 * Math.PI)
    val isFloor = i % 3 > 0
    (Pga3dPoint(eye.x + far * Math.cos(turn), if (isFloor) 0 else random.between(0.1, 0.1 + 0.2 * far), eye.z + far * Math.sin(turn)), if (isFloor) up else air)
  }

  private def requireShadows(sun: SunScene, balls: ArraySeq[CastingBall], eye: Pga3dPoint, towards: Pga3dVector, random: Random, within: Double, what: String)
                            (using VulkanDevice): Unit = {
    val (dark, light) = shadowsOfFrame(sun, balls, eye, towards, random, within, what)
    info(s"$what: $dark in the shadow, $light in the light")
    assert(dark > 50 && light > 500)
  }

  /** @return places that are in the shadow and in the light in one more frame, each as it has to be */
  private def shadowsOfFrame(sun: SunScene, balls: ArraySeq[CastingBall], eye: Pga3dPoint, towards: Pga3dVector, random: Random, within: Double, what: String)
                            (using VulkanDevice): (dark: Int, light: Int) = {
    val asked = places(random, eye, count = 4000, within)
    val found = sun.frame(from(eye), asked)
    var dark, light = 0
    for ((at, share) <- asked.zip(found)) {
      val texel = texelAt(sun.maps, eye, at.place)
      // in the air the texels that are read around a place are of the floor when it is near
      val isClear = at.triangle == up || at.place.y > 6 * texel
      for (known <- expected(balls, at.place, towards, edge = 6 * texel) if isClear) {
        assert(Math.abs(share - known) < 0.02, s"$what: $share and not $known at $at, ${(at.place - eye).norm} m from the eye, texels of $texel")
        if (known == 0) dark += 1 else light += 1
      }
    }
    (dark, light)
  }

  deviceTest("a place is in the shadow where something is on the way to the sun, in all levels, on the floor and in the air") {
    for (height <- ArraySeq(1.5, 0.8, 0.25)) {
      val towards = TestSuns.at(height)
      withSun(new TestSuns(ArraySeq(TestSuns.sun(towards))), SunShadows(side = 1024, levels = 6)) { sun =>
        floor(sun.scene)
        val random = new Random(1)
        val things = balls(sun.scene, random, count = 250, within = 2500)
        requireShadows(sun, things, start, towards, random, within = 2500, s"the sun at $height")
      }
    }
    for ((settings, halves, within) <- Seq((SunShadows(side = 1024, levels = 3, nearest = 20, ratio = 5), Seq(20, 100, 500), 280.0),
                                           (SunShadows(side = 1024, levels = 6, nearest = 40, ratio = 1.25), Seq(40, 50), 95.0))) {
      assert(halves.indices.map(i => Math.round(settings.texelOf(i) * 512)) == halves)
      val towards = TestSuns.at(0.8)
      withSun(new TestSuns(ArraySeq(TestSuns.sun(towards))), settings) { sun =>
        floor(sun.scene)
        val random = new Random(1)
        requireShadows(sun, balls(sun.scene, random, count = 250, within), start, towards, random, within, settings.toString)
      }
    }
  }

  /** What is kept from frame to frame against the same maps drawn at once.
   *
   * @param share of covered texels that may be of others, for a silhouette falls a texel aside when the origin of the frame is another */
  private def requireAsDrawnAtOnce(sun: SunScene, eye: Pga3dPoint, what: String, around: Int = 0, share: Double = 0.002)(using VulkanDevice): Unit = {
    sun.settle(from(eye))
    val kept = sun.maps.levels.map(LevelDepths.of)
    for (level <- sun.maps.levels) {
      level.map.forget()
      level.fresh.clear()
    }
    sun.frame(from(eye))
    for ((level, was) <- sun.maps.levels.zip(kept)) {
      val anew = LevelDepths.of(level)
      // where things that move are drawn as if they stood, they are late by half a texel
      val within = if (level.showsMoves) around else Math.max(around, 1)
      val wrong = was.missing(anew, within, steps = 4 + 32 * within) + anew.missing(was, within, steps = 4 + 32 * within)
      assert(anew.covered > 100 && wrong <= Math.max(share * anew.covered, 4), s"$what, level ${level.number}: $wrong texels of ${anew.covered}")
    }
  }

  deviceTest("after a walk of 100 m among things that move, stop, come and go the maps are those drawn at once") {
    withSun(new TestSuns(ArraySeq(TestSuns.sun(TestSuns.at(0.6))))) { sun =>
      val scene = sun.scene
      scene.framesToRest = 10
      val random = new Random(2)
      val things = balls(scene, random, count = 200, within = 400)
      for (frame <- 0 until 150) {
        for (ball <- things.take(15)) move(scene, ball, ball.center + Pga3dVector(0.4, 0, 0.1))
        if (frame % 30 < 5) for (ball <- things.slice(15, 25)) move(scene, ball, ball.center + Pga3dVector(0, 0.2, -0.3))
        if (frame % 20 == 3) scene.show(things(25 + frame / 20).node, isShown = false)
        if (frame % 20 == 13) scene.show(things(25 + frame / 20).node)
        if (frame % 20 == 5) scene.remove(things(40 + frame / 20).node)
        val eye = start + Pga3dVector(0.67 * frame, 0.1 * Math.sin(frame), 0.1 * frame)
        sun.frame(from(eye))
      }
      requireAsDrawnAtOnce(sun, start + Pga3dVector(100, 0, 15), "a walk")
      requireAsDrawnAtOnce(sun, start + Pga3dVector(100, 0, 60), "a jump along z")
      requireAsDrawnAtOnce(sun, start + Pga3dVector(60, 0, 60), "a jump along x")
    }
  }

  deviceTest("towards a low sun the depth runs out, and the maps are drawn anew by pieces; the shadows stay") {
    val towards = TestSuns.at(0.15, side = 0.2)
    withSun(new TestSuns(ArraySeq(TestSuns.sun(towards)))) { sun =>
      floor(sun.scene)
      val random = new Random(3)
      val things = balls(sun.scene, random, count = 150, within = 200)
      sun.frame(from(start))
      val before = sun.maps.levels(0).map
      var renewals = 0
      var last = before
      for (frame <- 1 to 100) {
        val eye = start + towards * (1.2 * frame) - Pga3dVector(0, towards.y * 1.2 * frame, 0)
        sun.frame(from(eye))
        if (sun.maps.levels(0).map ne last) renewals += 1
        last = sun.maps.levels(0).map
        if (frame % 25 == 0) requireShadows(sun, things, eye, towards, random, within = 60, s"after $frame frames")
      }
      assert(renewals >= 2 && renewals <= 8)
      requireAsDrawnAtOnce(sun, start + towards * 120 - Pga3dVector(0, towards.y * 120, 0), "towards the sun")
    }
  }

  /** on the ground, as evenly over each level and a little past its border */
  private def field(eye: Pga3dPoint, settings: SunShadows): ArraySeq[(place: Pga3dPoint, triangle: Pga3dVector)] = {
    val side = 60
    ArraySeq.tabulate(settings.levels * side * side) { i =>
      val half = 1.1 * settings.texelOf(i / (side * side)) * settings.side / 2
      def off(k: Int): Double = half * ((k + 0.5) * 2 / side - 1)
      (Pga3dPoint(eye.x + off(i % side), 0, eye.z + off(i / side % side)), up)
    }
  }

  /** a level field without things
   *
   * @param turn of the sun, radians a frame
   * @param way  of the eye from its place in the frame before, by the number of the frame */
  private def requireLit(what: String, turn: Double, frames: Int = 80)(way: Int => Pga3dVector)(using VulkanDevice): Unit = {
    val height = 0.7
    val suns = new TestSuns(ArraySeq(TestSuns.sun(TestSuns.at(height))))
    val settings = SunShadows()
    withSun(suns, settings) { sun =>
      floor(sun.scene)
      var eye = start
      sun.frame(from(eye))
      var last = sun.maps.levels.map(_.map)
      var renewals, darkFrames, dark = 0
      for (frame <- 1 to frames) {
        eye += way(frame)
        suns.lights = ArraySeq(TestSuns.sun(TestSuns.at(height + turn * frame)))
        val inShadow = sun.frame(from(eye), field(eye, settings)).count(_ < 0.99)
        dark += inShadow
        if (inShadow > 0) darkFrames += 1
        val now = sun.maps.levels.map(_.map)
        renewals += now.zip(last).count(_ ne _)
        last = now
      }
      info(s"$what: $renewals maps have taken the place of others; $dark places in the shadow, in $darkFrames frames")
      assert(renewals > 0 && dark == 0, what)
    }
  }

  /** on the ground, a unit vector */
  private val toSun = Pga3dVector(TestSuns.at(0).x, 0, TestSuns.at(0).z)
  private val acrossSun = Pga3dVector(-toSun.z, 0, toSun.x)

  deviceTest("a level field has no shadow in any frame, however fast the eye goes over it and however long a frame is") {
    for ((name, direction) <- ArraySeq(("to the sun", toSun), ("from it", -toSun), ("across", acrossSun), ("aslant", (acrossSun - toSun) * Math.sqrt(0.5)));
         (speed, seconds) <- ArraySeq((40.0, 1 / 60.0), (40.0, 1 / 20.0), (90.0, 1 / 60.0))) {
      requireLit(f"$name, $speed m/s, frames of $seconds%.3f s", turn = quickTurn)(_ => direction * (speed * seconds))
    }
    requireLit("from a sun that stands, 40 m/s", turn = 0)(_ => toSun * (-40 / 60.0))
    requireLit("from a sun that stands, 40 m/s, each 13th frame of 0.25 s", turn = 0)(frame => toSun * (if (frame % 13 == 0) -10 else -40 / 60.0))
    requireLit("from a sun as quick as maps can go, 40 m/s", turn = 1e-3)(_ => toSun * (-40 / 60.0))
  }

  deviceTest("a level field has no shadow when the eye is put to another place while a map is drawn anew") {
    for ((name, cut) <- ArraySeq(("across", acrossSun * 30), ("far across", acrossSun * 700), ("from the sun", toSun * -60), ("far from the sun", toSun * -500), ("to the sun", toSun * 60))) {
      requireLit(s"$name each 11th frame", turn = quickTurn)(frame => if (frame % 11 == 0) cut else toSun * (if (cut == toSun * 60) -4 else 4))
    }
  }

  /** Balls that stand on a floor.
   *
   * @param way of the eye from its place in the frame before, by the number of the frame */
  private def requireShadowsOnWay(what: String, frames: Int)(way: Int => Pga3dVector)(using VulkanDevice): Unit = {
    val suns = new TestSuns(ArraySeq(TestSuns.sun(TestSuns.at(0.6))))
    withSun(suns) { sun =>
      floor(sun.scene)
      val random = new Random(8)
      val things = balls(sun.scene, random, count = 400, within = 150)
      var eye = start
      sun.frame(from(eye))
      var last = sun.maps.levels(0).map
      var renewals, dark = 0
      for (frame <- 1 to frames) {
        eye += way(frame)
        // all of the turn moves no shadow by a texel
        val towards = TestSuns.at(0.6 + 1e-5 * frame)
        suns.lights = ArraySeq(TestSuns.sun(towards))
        dark += shadowsOfFrame(sun, things, eye, towards, random, within = 150, s"$what, frame $frame").dark
        if (sun.maps.levels(0).map ne last) renewals += 1
        last = sun.maps.levels(0).map
      }
      info(s"$what: the first level drawn anew $renewals times, $dark places in the shadow")
      assert(renewals > 0 && dark > 30 * frames)
    }
  }

  deviceTest("what stands has its shadows in each frame while maps take the place of others around an eye at 40 m/s") {
    for ((name, direction) <- ArraySeq(("to the sun", toSun), ("from it", -toSun), ("across", acrossSun))) {
      requireShadowsOnWay(name, frames = 120)(_ => direction * (40 / 60.0))
    }
  }

  deviceTest("a map that is begun between two cuts and out of its depth after them does not take the place of one that will do") {
    for ((name, direction) <- ArraySeq(("to the sun", toSun), ("from it", -toSun))) {
      requireShadowsOnWay(s"58 m $name and 126 m back", frames = 20) { frame =>
        if (frame == 1) direction * 58 else if (frame == 3) direction * -126 else Pga3dVector.zero
      }
    }
  }

  deviceTest("a ball that moves takes its shadow along, one that stops, is hidden or taken away too; meanwhile what stands is not drawn, and nothing when all stands") {
    withSun(new TestSuns(ArraySeq(TestSuns.sun(up))), SunShadows(side = 1024, levels = 5)) { sun =>
      val scene = sun.scene
      floor(scene)
      scene.framesToRest = 5
      val model = scene.load(Model(TestShapes.sphere(rings = 24), Material("ball")))
      val first = start + Pga3dVector(5, 0.3, 2)
      val ball = scene.add(model, placed(first, 1))

      def under(places: Pga3dPoint*): Seq[Double] = {
        sun.frame(from(start), places.map(place => (Pga3dPoint(place.x, 0, place.z), up)).to(ArraySeq)).map(share => Math.rint(share * 100) / 100)
      }

      assert(under(first, first + Pga3dVector(3, 0, 0)) == Seq(0, 1))
      assert(sun.drawn > 0)
      under(first)
      assert(sun.drawn == 0)
      var at = first
      for (step <- 1 to 20) {
        val was = at
        at = first + Pga3dVector(2.5 * step, 0, 0)
        scene.move(ball, placed(at, 1))
        assert(under(at, was) == Seq(0, 1), s"step $step")
        assert(sun.drawn > 0 && (step == 1 || sun.maps.levels.filter(_.showsMoves).forall(_.map.rectangles.size == 0)), s"step $step")
      }
      assert(under(at) == Seq(0) && sun.drawn == 0, "it may go on, and has not yet")
      sun.maps.drawn(tag = sun.maps.levels.size + 1 + 2, commands = 5000, isWhole = false)
      assert(under(at) == Seq(0) && sun.maps.levels.map(_.rectangles.size > 0) == ArraySeq(false, false, true, false, false), "it lacked room")
      for (_ <- 0 until 10) assert(under(at) == Seq(0))
      assert(sun.drawn == 0)
      scene.show(ball, isShown = false)
      assert(under(at) == Seq(1))
      scene.show(ball)
      assert(under(at) == Seq(0))
      scene.remove(ball)
      assert(under(at) == Seq(1))
      under(at)
      assert(sun.drawn == 0)
    }
  }

  deviceTest("a penumbra is as wide as the way to what casts makes it, and the same of what moves and of what stands") {
    val settings = SunShadows(levels = 3, filter = ShadowFilter.Penumbra)
    withSun(new TestSuns(ArraySeq(TestSuns.sun(up))), settings, compiler = new ReplacingCompiler(glsl, ArraySeq(LightGlsl.penumbra))) { sun =>
      val scene = sun.scene
      floor(scene)
      scene.framesToRest = 5
      val model = scene.load(Model(TestShapes.sphere(rings = 24), Material("ball")))
      val ball = scene.add(model, placed(start, 1))

      def seen(center: Pga3dPoint, side: Int, step: Double): ArraySeq[Double] =
        sun.frame(from(start), ArraySeq.tabulate(side * side)(i => (Pga3dPoint(center.x + (i % side - side / 2) * step, 0, center.z + (i / side - side / 2) * step), up)))

      for ((height, i) <- ArraySeq(3.0, 12.0, 25.0).zipWithIndex) {
        val center = Pga3dPoint(start.x + 1.7 * i - 2, height, start.z + 0.9 * i)
        scene.move(ball, placed(center + Pga3dVector(0.5, 0, 0), 1))
        seen(center, side = 1, step = 1)
        scene.move(ball, placed(center, 1))
        val moving = seen(center, side = 300, step = 0.009)
        assert(sun.maps.levels(0).rectangles.size > 0)
        for (_ <- 0 until 12) seen(center, side = 1, step = 1)
        assert(sun.drawn == 0 && sun.maps.levels(0).movingRight == 0)
        assert(moving.zip(seen(center, side = 300, step = 0.009)).forall((one, other) => Math.abs(one - other) < 0.005), height)

        val line = moving.slice(150 * 300 + 150, 151 * 300)
        val edge = 0.009 * line.count(share => share > 0.1 && share < 0.9)
        val expected = 1.37 * Math.max(0.00465 * height, 2 * settings.texelOf(0))
        assert(Math.abs(edge - expected) < 0.025, s"$height: $edge and not $expected")
      }
    }
  }

  deviceTest("a mesh that its bones take away takes its shadow along and leaves none, while its node stands still") {
    withSun(new TestSuns(ArraySeq(TestSuns.sun(up))), SunShadows(side = 1024, levels = 5)) { sun =>
      val scene = sun.scene
      floor(scene)
      scene.framesToRest = 5
      val model = scene.load(Model(TestShapes.sphere(rings = 24).onBone(0), Material("ball")))
      val first = start + Pga3dVector(5, 0.3, 2)
      scene.add(model, placed(first, 1))
      val bones = FlatArray.from(ArraySeq(Placement.id))
      def under(places: Pga3dPoint*): Seq[Double] =
        sun.frame(from(start), places.map(place => (Pga3dPoint(place.x, 0, place.z), up)).to(ArraySeq)).map(share => Math.rint(share * 100) / 100)

      assert(under(first) == Seq(0))
      under(first)
      assert(sun.drawn == 0)
      var way = 0.0
      for (step <- 1 to 12) {
        val was = way
        way = 2.5 * step
        bones(0) = Placement.at(way, 0, 0)
        scene.bend(model, bones)
        assert(under(first + Pga3dVector(way, 0, 0), first + Pga3dVector(was, 0, 0)) == Seq(0, 1), s"step $step")
      }
      for (_ <- 0 until 10) assert(under(first, first + Pga3dVector(way, 0, 0)) == Seq(1, 0))
      assert(sun.drawn == 0, "the pose stays")
    }
  }

  deviceTest("a thing past its end casts no shadow, from the frame on in which its node is told to end") {
    withSun(new TestSuns(ArraySeq(TestSuns.sun(up))), SunShadows(side = 1024, levels = 5)) { sun =>
      val scene = sun.scene
      floor(scene)
      val place = start + Pga3dVector(5, 0.3, 2)
      val ball = scene.add(scene.load(Model(TestShapes.sphere(rings = 24), Material("ball"))), placed(place, 1))
      def share(): Double = sun.frame(from(start), ArraySeq((Pga3dPoint(place.x, 0, place.z), up))).head

      assert(share() < 0.01)
      scene.lod(ball, NodeLod(end = 3))
      assert(share() > 0.99)
      scene.lod(ball, NodeLod(end = 30))
      assert(share() < 0.01)
    }
  }

  deviceTest("versions that come and go under what stands still are in its shadow, for a mesh of one model and of two") {
    val whole = LeveledShapes.ball()
    val suns = new TestSuns(ArraySeq(TestSuns.sun(TestSuns.at(0.8))))
    val random = new Random(1)
    val asked = ArraySeq.fill(3000)((place = Pga3dPoint(start.x + random.between(-5.0, 5.0), 0, start.z + random.between(-5.0, 5.0)), triangle = up))

    def stand(sun: SunScene, first: Int, modelCount: Int): ArraySeq[(model: SceneModel, mesh: Mesh)] = {
      floor(sun.scene)
      val mesh = LeveledShapes.from(first, whole)
      ArraySeq.tabulate(modelCount) { i =>
        val model = sun.scene.load(Model(mesh, Material("ball")))
        for (k <- 0 until 2) sun.scene.add(model, placed(Pga3dPoint(start.x + 2.5 * i, 1.5, start.z + 2.5 * k), 1))
        (model, mesh)
      }
    }

    def shares(sun: SunScene): ArraySeq[Double] = {
      sun.settle(from(start))
      sun.frame(from(start), asked)
    }

    for (modelCount <- 1 to 2) withSun(suns) { sun =>
      val (model, mesh) = stand(sun, first = 3, modelCount)(0)
      // so that they are among what stands
      for (_ <- 0 to sun.scene.framesToRest) sun.frame(from(start))
      var before = shares(sun)
      for (first <- ArraySeq(0, 2, 3)) {
        sun.scene.change(sun.scene.loadLevels(model, ArraySeq((of = mesh, now = LeveledShapes.from(first, whole))), ArraySeq.empty))
        val after = shares(sun)
        withSun(suns) { fresh =>
          stand(fresh, first, modelCount)
          for (_ <- 0 to fresh.scene.framesToRest) fresh.frame(from(start))
          assert(after == shares(fresh), s"from $first on")
        }
        assert(after.zip(before).count(_ != _) > 5, s"from $first on")
        before = after
      }
    }
  }

  deviceTest("a hill that moves far away, where all is drawn as if it stood, leaves no shadow behind") {
    withSun(new TestSuns(ArraySeq(TestSuns.sun(up))), SunShadows(side = 1024, levels = 5)) { sun =>
      floor(sun.scene)
      var at = start + Pga3dVector(600, 0, 100)
      val hill = sun.scene.add(sun.scene.load(Model(TestShapes.sphere(rings = 24), Material("hill"))), placed(at, 30))
      sun.frame(from(start))
      for (step <- 1 to 5) {
        val was = at
        at += Pga3dVector(0, 0, 80)
        sun.scene.move(hill, placed(at, 30))
        val shares = sun.frame(from(start), ArraySeq(at, was).map(place => (Pga3dPoint(place.x, 0, place.z), up)))
        assert(shares(0) < 0.01 && shares(1) > 0.99, s"step $step")
      }
    }
  }

  deviceTest("a valley straight under the eye, deeper than the near levels, has its shadows") {
    withSun(new TestSuns(ArraySeq(TestSuns.sun(up)))) { sun =>
      val ball = start - Pga3dVector(0, 500, 0)
      sun.scene.add(sun.scene.load(Model(TestShapes.sphere(rings = 24), Material("ball"))), placed(ball, 40))
      val places = ArraySeq(ball - Pga3dVector(0, 60, 0), ball + Pga3dVector(0, 60, 0), start).map(place => (place, air))
      assert(sun.frame(from(start), places).map(Math.round) == ArraySeq(0, 1, 1))
    }
  }

  deviceTest("what changes while a map is drawn anew by pieces is in the pieces that are drawn already") {
    val suns = new TestSuns(ArraySeq(TestSuns.sun(TestSuns.at(0.7))))
    withSun(suns) { sun =>
      val things = balls(sun.scene, new Random(7), count = 200, within = 500)
      sun.settle(from(start))
      val before = sun.maps.levels.map(_.map)
      val hill = things.drop(50).maxBy(_.radius)
      move(sun.scene, hill, start + Pga3dVector(500, 0, 500))
      for (frame <- 0 until 45) {
        suns.lights = ArraySeq(TestSuns.sun(TestSuns.at(if (frame == 0) 0.74 else 0.78)))
        sun.scene.show(things(frame).node, isShown = false)
        if (sun.maps.levels(3).framesOld == 0 && (sun.maps.levels(4).map eq before(4))) move(sun.scene, hill, hill.center - Pga3dVector(100, 0, 100))
        sun.frame(from(start))
      }
      assert(sun.maps.levels.map(_.map).zip(before).forall(_ ne _))
      requireAsDrawnAtOnce(sun, start, "changes meanwhile")
    }
  }

  deviceTest("the sun turns by steps: a slow one is followed by all levels, one that has jumped at once, and what lags is told") {
    val suns = new TestSuns(ArraySeq(TestSuns.sun(TestSuns.at(0.7))))
    withSun(suns) { sun =>
      floor(sun.scene)
      val random = new Random(4)
      val things = balls(sun.scene, random, count = 150, within = 300)
      sun.settle(from(start))
      assert(sun.maps.lag == 0)
      suns.lights = ArraySeq(TestSuns.sun(TestSuns.at(0.7 + 0.1 * small512.texelOf(0) / 30)))
      sun.frame(from(start))
      assert(sun.drawn == 0 && sun.maps.lag > 0, "less than half a texel")

      var height = 0.7
      for (_ <- 0 until 200) {
        height += 1e-3
        suns.lights = ArraySeq(TestSuns.sun(TestSuns.at(height)))
        sun.frame(from(start))
      }
      info(s"lag ${sun.maps.lag}")
      assert(sun.maps.lag > 0.004 && sun.maps.lag < 0.1)
      sun.settle(from(start))
      assert(sun.maps.lag < 0.5 * small512.texelOf(4) / 30 + 1e-9)
      requireAsDrawnAtOnce(sun, start, "it has stopped")

      height -= 0.4
      suns.lights = ArraySeq(TestSuns.sun(TestSuns.at(height)))
      requireShadows(sun, things, start, TestSuns.at(height), random, within = 300, "it has jumped")
      assert(sun.maps.lag == 0)
    }
  }

  /** radians a frame of a clock that goes 36 times as fast */
  private val quickTurn = 36 * 2 * Math.PI / 86400 / 60

  deviceTest("the shadow of a far tall thing goes evenly as the sun turns") {
    val suns = new TestSuns(ArraySeq(TestSuns.sun(TestSuns.at(0.25, side = 0))))
    withSun(suns, SunShadows(side = 1024, levels = 5)) { sun =>
      floor(sun.scene)
      val (height, radius) = (400.0, 60.0)
      sun.scene.add(sun.scene.load(Model(TestShapes.sphere(rings = 64), Material("hill"))), placed(Pga3dPoint(start.x, height, start.z), radius))
      def edgeOf(angle: Double): Double = height / Math.tan(angle) - radius / Math.sin(angle)
      val eye = Pga3dPoint(start.x - edgeOf(0.25) + 200, 2, start.z)
      val cell = 0.5
      val line = ArraySeq.tabulate(400)(i => (Pga3dPoint(start.x - edgeOf(0.25) + 100 - i * cell, 0, start.z), up))
      var angle = 0.25
      val edges = ArraySeq.fill(120) {
        val edge = sun.frame(from(eye), line).sum * cell
        angle += quickTurn
        suns.lights = ArraySeq(TestSuns.sun(TestSuns.at(angle, side = 0)))
        edge
      }
      val ways = edges.tail.zip(edges).map((after, before) => before - after)
      val whole = edgeOf(0.25) - edgeOf(0.25 + 120 * quickTurn)
      info(s"${edges.head - edges.last} of $whole m, at most ${ways.max} in a frame")
      assert(whole > 25 && Math.abs(edges.head - edges.last - whole) < 6)
      assert(ways.max < 6 && ways.min > -0.5)
    }
  }

  deviceTest("edges near by do not tremble while the maps go after the sun for the sake of a far hill") {
    val suns = new TestSuns(ArraySeq(TestSuns.sun(TestSuns.at(0.3))))
    withSun(suns, SunShadows(side = 1024, levels = 5)) { sun =>
      floor(sun.scene)
      val model = sun.scene.load(Model(TestShapes.sphere(rings = 24), Material("ball")))
      for (i <- 0 until 5) sun.scene.add(model, placed(start + Pga3dVector(1.5 * i - 3, -1, 3), 0.4))
      sun.scene.add(model, placed(start + Pga3dVector(-3000, 500, 0), 100))
      val around = ArraySeq.tabulate(80 * 80)(i => (Pga3dPoint(start.x - 6 + 0.15 * (i % 80), 0, start.z - 4 + 0.15 * (i / 80)), up))
      var angle = 0.3
      var last = sun.frame(from(start), around)
      var drawn, jumps = 0
      for (_ <- 0 until 100) {
        angle += quickTurn / 36
        suns.lights = ArraySeq(TestSuns.sun(TestSuns.at(angle)))
        val now = sun.frame(from(start), around)
        if (sun.drawn > 0) drawn += 1
        jumps += now.zip(last).count((a, b) => Math.abs(a - b) > 0.03)
        last = now
      }
      info(s"$drawn frames draw, $jumps places jump")
      assert(drawn > 50 && last.count(_ < 0.5) > 50 && jumps < 100)
    }
  }

  deviceTest("after a jump of the sun the shares are those of maps that are new, to the bit") {
    val (day, evening) = (TestSuns.sun(TestSuns.at(1.0)), TestSuns.sun(TestSuns.at(0.3)))
    def shares(suns: DirectionalLight*): ArraySeq[Double] = {
      val lights = new TestSuns(ArraySeq(suns.head))
      var found = ArraySeq.empty[Double]
      withSun(lights) { sun =>
        floor(sun.scene)
        balls(sun.scene, new Random(5), count = 150, within = 60)
        for (light <- suns) {
          lights.lights = ArraySeq(light)
          found = sun.frame(from(start), places(new Random(6), start, count = 4000, within = 60))
        }
      }
      found
    }
    val known = shares(evening)
    assert(known.exists(share => share > 0.01 && share < 0.99) && shares(day, evening) == known)
  }

  deviceTest("the first light casts, the others shine through; without a light nothing is drawn") {
    val (day, night) = (TestSuns.sun(TestSuns.at(1.0)), TestSuns.sun(TestSuns.at(0.5, side = 3), lux = 0.2))
    val suns = new TestSuns(ArraySeq(day, night))
    withSun(suns) { sun =>
      sun.scene.add(sun.scene.load(Model(TestShapes.sphere(rings = 24), Material("ball"))), placed(start + Pga3dVector(0, 20, 0), 10))
      def behind(light: Int, of: Int): Double = {
        val place = start + Pga3dVector(0, 20, 0) - suns.lights(of).towards * 15
        sun.frame(from(start), ArraySeq((place, air)), light).head
      }
      assert(behind(light = 0, of = 0) == 0 && behind(light = 1, of = 1) == 1)
      suns.lights = ArraySeq(night)
      assert(behind(light = 0, of = 0) == 0)
      suns.lights = ArraySeq.empty
      assert(sun.frame(from(start), ArraySeq((start, up))).head == 1 && sun.drawn == 0)
      suns.lights = ArraySeq(day, night)
      assert(behind(light = 0, of = 0) == 0)
      assert(sun.frame(from(start), ArraySeq((start - Pga3dVector(0, 60, 0), Pga3dVector(0, -1, 0)))).head == 0, "away from the sun")
    }
  }

  deviceTest("a light that is less bright casts none, however much red or blue it has: smoke has its shadows from the same first light") {
    val grey = DirectionalLight(TestSuns.at(1.0), Illuminance(0.9, 0.9, 0.9))
    for (second <- ArraySeq(Illuminance(0, 0, 5), Illuminance(2, 0.5, 0.5))) {
      withSun(new TestSuns(ArraySeq(grey, DirectionalLight(TestSuns.at(0.5, side = 3), second)))) { sun =>
        assert(second.luminance < grey.illuminance.luminance)
        sun.maps.settings = sun.maps.settings.copy(leastLux = 0.5)
        sun.frame(from(start))
        assert(sun.maps.light == 0, s"$second")
      }
    }
  }

  deviceTest("without `SunMaps.write` in a list its lamps are not written, for the rows of an earlier list are gone") {
    withSun(new TestSuns(ArraySeq(TestSuns.sun(TestSuns.at(0.9))))) { sun =>
      sun.frame(from(start))
      val refused = intercept[IllegalStateException](summon[VulkanDevice].queue.run("test/forgotten") { list =>
        new FrameLamps().write(list, from(start), count = 0, sun = sun.maps)(_ => throw new NoSuchElementException)
      })
      assert(refused.getMessage.nn.contains("`SunMaps.write` goes before `FrameLamps.write`"))
    }
  }

  deviceTest("a frame that is given up is drawn by the next one, a map that lacked room is drawn anew") {
    withSun(new TestSuns(ArraySeq(TestSuns.sun(TestSuns.at(0.9))))) { sun =>
      floor(sun.scene)
      val random = new Random(5)
      val things = balls(sun.scene, random, count = 150, within = 300)
      sun.giveUp(from(start))
      requireShadows(sun, things, start, TestSuns.at(0.9), random, within = 300, "the first was given up")
      sun.settle(from(start))
      val ball = things(0)
      move(sun.scene, ball, Pga3dPoint(start.x + 4, 2, start.z))
      sun.giveUp(from(start))
      requireShadows(sun, things, start, TestSuns.at(0.9), random, within = 300, "one of a move was given up")
      sun.settle(from(start))
      val further = start + Pga3dVector(40, 0, 30)
      sun.giveUp(from(further))
      requireAsDrawnAtOnce(sun, further, "one of a walk was given up")

      sun.settle(from(start))
      sun.maps.drawn(tag = sun.maps.levels(2).map.number, commands = 5000, isWhole = false)
      sun.frame(from(start))
      assert(sun.maps.levels.map(_.map.rectangles.size > 0) == ArraySeq(false, false, true, false, false))
    }
  }

  deviceTest("after more changes than are told one by one all is drawn anew") {
    withSun(new TestSuns(ArraySeq(TestSuns.sun(TestSuns.at(0.9))))) { sun =>
      sun.settle(from(start))
      val berry = sun.scene.load(Model(TestShapes.sphere(rings = 4), Material("berry")))
      sun.scene.add(berry, FlatArray.from(ArraySeq.tabulate(70_000)(i => placed(start + Pga3dVector(i % 300 - 150, 0, i / 300 - 120), 0.3))))
      requireAsDrawnAtOnce(sun, start, "many changes")
    }
  }

  deviceTest("with versions chosen by their error a walk leaves maps that differ from those drawn at once by a texel at most") {
    withSun(new TestSuns(ArraySeq(TestSuns.sun(TestSuns.at(0.6)))), lods = new LodByError(pixels = 1)) { sun =>
      val random = new Random(6)
      val rock = sun.scene.load(SwitchShapes.rock())
      for (_ <- 0 until 300) {
        sun.scene.add(rock, placed(start + Pga3dVector(random.between(-80.0, 180.0), 0, random.between(-130.0, 130.0)), random.between(0.5, 3.0)))
      }
      for (frame <- 0 to 100) sun.frame(from(start + Pga3dVector(frame, 0, 0.1 * frame)))
      requireAsDrawnAtOnce(sun, start + Pga3dVector(100, 0, 10), "a walk among rocks", around = 1, share = 0.01)
    }
  }
}
