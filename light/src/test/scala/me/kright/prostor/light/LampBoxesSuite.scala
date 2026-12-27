package me.kright.prostor.light

import me.kright.gametools.pga3d.*
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.view.{DirectionalLight, Illuminance, TestCameras}
import me.kright.prostor.model.*
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.VulkanDevice
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** Rods and balls in boxes under lamps, far from zero. */
class LampBoxesSuite extends SceneSuite {
  private val start = Pga3dPoint(300_000.3, 1.7, -700_000.6)
  private val up = Pga3dVector(0, 1, 0)
  private val down = Pga3dVector(0, -1, 0)
  private val cabin = around(Pga3dPoint(0, 0, 0), 0.9, 0.6, 1.1)
  private val shelf = -0.4
  private val atOnce = LampShadows(texelsAFrame = Int.MaxValue)
  private val street = Lamp(Beam.cone(4000, inner = 1.1, outer = 1.3), LampColor.white, reach = 60)

  private def around(center: Pga3dPoint, x: Double, y: Double, z: Double): Pga3dAABB = {
    Pga3dAABB(center - Pga3dVector(x, y, z), center + Pga3dVector(x, y, z))
  }

  private def withLamps(suns: TestSuns | Null = null, settings: LampShadows = atOnce, precise: PreciseShadows = PreciseShadows())(body: LampScene => Unit)(using VulkanDevice): Unit = {
    withScope(scope => body(scope(new LampScene(glsl, settings, suns = suns, precise = precise))))
  }

  private def from(eye: Pga3dPoint) = looking(eye, 1280, 800)

  private def at(place: Pga3dPoint, yaw: Double = 0): Pga3dMotor = Placement.at(place.x, place.y, place.z, yaw).pose

  private def facing(place: Pga3dPoint, towards: Pga3dVector): Pga3dMotor = {
    Pga3dTranslator.addVector(place.toVectorUnsafe).geometric(TestNight.facing(towards.normalizedByNorm))
  }

  /** its rod goes along z */
  private def car(scene: Scene, at: Pga3dMotor, width: Double = 0.01): SceneNode = {
    val rod = SolidMesh.box("rod", around(Pga3dPoint(0, 0, 0), width / 2, width / 2, 0.8))
    scene.add(scene.load(Model(rod, Material("rod"))), at)
  }

  /** where the shadow of the middle of the rod is on the shelf */
  private def shadowOf(node: SceneNode, lamp: Pga3dPoint): Pga3dPoint = {
    val place = node.inWorld()
    val middle = place(Pga3dPoint(0, 0, 0))
    val ray = middle - lamp
    middle + ray * (shelf / ray.y)
  }

  /** in the shadow of the rod and 2 cm beside it */
  private def shares(scene: LampScene, node: SceneNode, lamp: Pga3dPoint, number: Int = 0): ArraySeq[Double] = {
    val middle = shadowOf(node, lamp)
    val aside = node.inWorld().pose.axisX * 0.02
    scene.frame(from(start), ArraySeq(middle, middle + aside, middle - aside).map(ProbedPlace(_, up, number)))
  }

  private def isSharp(shares: ArraySeq[Double]): Boolean = shares.head < 0.25 && shares.tail.forall(_ > 0.9)

  deviceTest("a rod of 1 cm casts its shadow under a lamp in a box, and is lost in the common map") {
    withLamps() { scene =>
      val node = car(scene.scene, at(start + Pga3dVector(0.31, 0, 2.17), yaw = 0.4))
      val lamp = start + Pga3dVector(2, 7, 4)
      scene.light.still.put(0, street, facing(lamp, down))
      assert(shares(scene, node, lamp).head > 0.5, "nobody has named a box")
      assert(scene.boxes.bytes == 0)
      for (drawn <- Seq(1, 0)) {
        scene.boxes.ask(node, cabin)
        val named = shares(scene, node, lamp)
        assert(isSharp(named) && scene.boxes.drawn == drawn, named.toString)
      }
      assert(shares(scene, node, lamp).head > 0.5, "it is named no more")
    }
  }

  deviceTest("over the last 5 cm of a box its map gives way to the common one") {
    withLamps() { scene =>
      val node = car(scene.scene, at(start + Pga3dVector(0.31, 0, 2.17)))
      val lamp = start + Pga3dVector(2, 7, 4)
      scene.light.still.put(0, street, facing(lamp, down))

      def shareIn(box: Pga3dAABB | Null): Double = {
        if (box != null) scene.boxes.ask(node, box)
        shares(scene, node, lamp).head
      }

      val (common, precise) = (shareIn(null), shareIn(cabin))
      val between = shareIn(around(Pga3dPoint(0, 0, 0), 0.9, 0.025 - shelf, 1.1))
      assert(common - precise > 0.4 && Math.abs(between - (common + precise) / 2) < 0.1, s"$common, $between, $precise")
    }
  }

  deviceTest("a map of a box is drawn when the box, the lamp or a thing in its light moves, and its shadows are where they should be") {
    withLamps() { scene =>
      val place = start + Pga3dVector(0.31, 0, 2.17)
      val node = car(scene.scene, at(place))
      val ball = scene.scene.add(scene.scene.load(Model(TestShapes.sphere(rings = 24), Material("ball"))), at(place + Pga3dVector(0, 0, 50)))
      var lamp = start + Pga3dVector(2, 7, 4)
      scene.light.still.put(0, street, facing(lamp, down))

      def requireSharp(drawn: Int, what: String): Unit = {
        scene.boxes.ask(node, cabin)
        val found = shares(scene, node, lamp)
        assert(isSharp(found) && scene.boxes.drawn == drawn, s"$what: $found")
      }

      requireSharp(drawn = 1, "first")
      requireSharp(drawn = 0, "all stands")
      for (i <- 1 to 40) {
        // it goes by right under the lamp
        scene.scene.move(node, at(place + Pga3dVector(0.05 * i, 0, 0.1 * i), yaw = 0.05 * i))
        requireSharp(drawn = 1, s"step $i")
      }
      requireSharp(drawn = 0, "it has stopped")
      lamp += Pga3dVector(0.3, 0, 0)
      scene.light.still.put(0, street, facing(lamp, down))
      requireSharp(drawn = 1, "the lamp moves")
      requireSharp(drawn = 0, "and stops")

      val middle = node.inWorld()(Pga3dPoint(0, 0, 0))
      scene.scene.move(ball, Placement(at(middle + (lamp - middle) * 0.5), scale = 0.8))
      scene.boxes.ask(node, cabin)
      assert(shares(scene, node, lamp).forall(_ < 0.01) && scene.boxes.drawn == 1, "between it and the lamp")
      scene.scene.move(ball, Placement(at(middle + (middle - lamp) * 0.5), scale = 0.8))
      requireSharp(drawn = 1, "and away")
      scene.scene.move(ball, Placement(at(middle + (middle - lamp) * 0.4), scale = 0.8))
      requireSharp(drawn = 0, "behind it")
    }
  }

  deviceTest("a lamp or a box moves in a list that is given up: the next one draws the map") {
    withLamps() { scene =>
      val node = car(scene.scene, at(start + Pga3dVector(0.31, 0, 2.17)))
      var lamp = start + Pga3dVector(2, 7, 4)
      var place = Placement.at(start.x + 0.31, start.y, start.z + 2.17)

      def requireDrawn(count: Int): Unit = {
        scene.boxes.ask(place, cabin, priority = 0)
        val found = shares(scene, node, lamp)
        assert(isSharp(found) && scene.boxes.drawn == count, found.toString)
      }

      def giveUp(): Unit = {
        scene.boxes.ask(place, cabin, priority = 0)
        scene.giveUp(from(start))
      }

      scene.light.still.put(0, street, facing(lamp, down))
      requireDrawn(1)
      requireDrawn(0)
      lamp += Pga3dVector(0.5, 0, 0)
      scene.light.still.put(0, street, facing(lamp, down))
      giveUp()
      requireDrawn(1)
      place = Placement.at(start.x + 0.4, start.y, start.z + 2.3)
      giveUp()
      requireDrawn(1)
      requireDrawn(0)
    }
  }

  deviceTest("a thing left out of a lamp casts none in a box either") {
    withLamps() { scene =>
      val node = car(scene.scene, at(start + Pga3dVector(0.31, 0, 2.17)), width = 0.1)
      val lamp = start + Pga3dVector(1, 6, 3)
      scene.light.still.put(0, street, facing(lamp, down))
      scene.boxes.ask(node, cabin)
      assert(shares(scene, node, lamp).head < 0.01 && scene.boxes.drawn == 1)
      scene.maps.except(0, scene.scene.groupOf(node))
      scene.boxes.ask(node, cabin)
      val left = shares(scene, node, lamp)
      assert(left.forall(_ > 0.99) && scene.boxes.drawn == 1, left.toString)
    }
  }

  deviceTest("the brightest lamps have maps in a box: not those far weaker, nor one that stands in it, and none by day") {
    val suns = new TestSuns(ArraySeq(TestSuns.sun(up)))
    withLamps(suns, precise = PreciseShadows(megabytes = 64, lamps = 3)) { scene =>
      val place = start + Pga3dVector(0, 0, 2)
      val node = car(scene.scene, at(place))
      val moonless = ArraySeq(DirectionalLight(up, Illuminance(0.001, 0.001, 0.001)))

      def chosen(lamps: (Lamp, Pga3dVector)*): Set[Int] = {
        for (i <- 0 until 10) scene.light.still.remove(i)
        for (((lamp, from), i) <- lamps.zipWithIndex) scene.light.still.put(i, lamp, facing(place + from, -from))
        scene.boxes.ask(node, cabin)
        scene.frame(from(start))
        (0 until scene.boxes.lamps.count).map(i => scene.boxes.lamps(i).lamp).toSet
      }

      def bulb(reach: Double) = Lamp(Beam.point(100), LampColor.white, reach)

      val near = Pga3dVector(0, 5, 1)
      suns.lights = moonless
      assert(chosen(bulb(30) -> near * 2, bulb(30) -> near, bulb(30) -> near * 1.5, bulb(30) -> near * 1.2) == Set(1, 2, 3))
      assert(chosen(bulb(30) -> near * 1.45, bulb(30) -> near, bulb(30) -> near * 1.5, bulb(30) -> near * 1.2) == Set(1, 2, 3), "a little brighter is not enough")
      assert(chosen(bulb(30) -> near * 1.1, bulb(30) -> near, bulb(30) -> near * 1.5, bulb(30) -> near * 1.2) == Set(0, 1, 3))
      assert(chosen(bulb(30) -> near, bulb(6.5) -> near) == Set(0))
      assert(chosen(bulb(30) -> near, bulb(30) -> near * 0.25) == Set(0), "it stands in the ball around the box")
      assert(chosen(bulb(30) -> near * 0.25) == Set.empty)
      scene.light.still.put(0, street, facing(place + near, up))
      scene.boxes.ask(node, cabin)
      scene.frame(from(start))
      assert(scene.boxes.lamps.count == 0, "it shines away")
      suns.lights = ArraySeq(TestSuns.sun(up))
      assert(chosen(bulb(30) -> near) == Set.empty)
    }
  }

  deviceTest("the brightest in a box is by candela towards it: a strong beam that goes past gives way, by its side in the box it does not") {
    withScope { scope =>
      val high = Lamp(Beam.cone(40_000, inner = 0.05, outer = 0.1), LampColor.white, reach = 400)
      val beams = Array(high.beam, street.beam)
      val axes = Array(Pga3dVector(0, 0, 1), down)
      val candela = new LampCandela {
        override def candela(number: Int, toX: Double, toY: Double, toZ: Double): Double = {
          val axis = axes(number)
          beams(number).towards(0, 0, toX * axis.x + toY * axis.y + toZ * axis.z)
        }
      }
      val byLight = scope(new LampScene(glsl, atOnce, precise = PreciseShadows(lamps = 1), candela = candela))
      val byReach = scope(new LampScene(glsl, atOnce, precise = PreciseShadows(lamps = 1)))
      val place = start + Pga3dVector(0, 0, 2)

      /** @param aside radians from the middle of the box to the axis of the beam, 30 m behind it */
      def chosen(scene: LampScene, aside: Double): Int = {
        axes(0) = Pga3dVector(Math.sin(aside), 0, Math.cos(aside))
        scene.light.still.put(0, high, facing(place + Pga3dVector(0, 0, -30), axes(0)))
        scene.light.still.put(1, street, facing(place + Pga3dVector(0, 7, 1), down))
        scene.boxes.ask(Placement(at(place)), cabin, priority = 0)
        scene.frame(from(start))
        assert(scene.boxes.lamps.count == 1)
        scene.boxes.lamps(0).lamp
      }

      // the ball around the box takes up 0.05 radians to a side
      assert(Seq(0.149, 0.0, 0.12, 0.149).map(chosen(byLight, _)) == Seq(1, 1, 1, 1) && chosen(byReach, 0.149) == 0)
      beams(1) = Beam.cone(400, inner = 1.1, outer = 1.3)
      assert(Seq(0.149, 0.0, 0.12, 0.149).map(chosen(byLight, _)) == Seq(1, 0, 0, 1))
    }
  }

  deviceTest("the sun has room first, then lamps by their light; what has none reads the common maps and is told") {
    val suns = new TestSuns(ArraySeq(DirectionalLight(up, Illuminance(0.1, 0.1, 0.1))))
    val lamps = ArraySeq(Pga3dVector(1, 4, 1), Pga3dVector(-1, 5, 2), Pga3dVector(1, 6, 3))

    def requireSides(precise: PreciseShadows, ofSun: Seq[Int], ofLamps: Seq[Int], common: Int): Unit = withLamps(suns, precise = precise) { scene =>
      val node = car(scene.scene, at(start + Pga3dVector(0, 0, 1.2)), width = 0.1)
      for ((lamp, i) <- lamps.zipWithIndex) scene.light.still.put(i, street, facing(start + lamp, down))
      for (step <- 0 to 1; (lamp, i) <- lamps.zipWithIndex) {
        scene.boxes.ask(node, cabin)
        assert(shares(scene, node, start + lamp, i).head < 0.05, s"$precise, lamp $i")
      }
      val sides = (0 until scene.boxes.lamps.count).map(i => scene.boxes.lamps(i).map.side)
      assert(scene.boxes.sides == ofSun && sides == ofLamps && scene.boxes.withoutMap == common && scene.boxes.smaller == 0, s"$precise: $sides")
    }

    requireSides(PreciseShadows(), ofSun = Seq(2048), ofLamps = Seq(1024, 1024, 1024), common = 0)
    requireSides(PreciseShadows(megabytes = 8), ofSun = Seq(2048), ofLamps = Seq.empty, common = 3)
    requireSides(PreciseShadows(megabytes = 8, side = 1024), ofSun = Seq(1024), ofLamps = Seq(1024, 1024, 1024), common = 0)
    requireSides(PreciseShadows(lampSide = 512), ofSun = Seq(2048), ofLamps = Seq(512, 512, 512), common = 0)
    requireSides(PreciseShadows(lamps = 1), ofSun = Seq(2048), ofLamps = Seq(1024), common = 0)
    requireSides(PreciseShadows(lamps = 0), ofSun = Seq(2048), ofLamps = Seq.empty, common = 0)
  }

  deviceTest("from within a box a rod of 4 mm has a shadow under lamps with maps of 4096, and with texels so fine; not all find room for them") {
    val lamps = ArraySeq(Pga3dVector(2, 7, 4), Pga3dVector(-2, 6, 3))

    def sidesAndRods(precise: PreciseShadows): (Seq[Int], Seq[Boolean]) = {
      var found = (Seq.empty[Int], Seq.empty[Boolean])
      withLamps(precise = precise) { scene =>
        val node = car(scene.scene, at(start + Pga3dVector(0.31, 0, 0.3), yaw = 0.4), width = 0.004)
        for ((lamp, i) <- lamps.zipWithIndex) scene.light.still.put(i, street, facing(start + lamp, down))
        val sharp = for (step <- 0 to 1; (lamp, i) <- lamps.zipWithIndex) yield {
          scene.boxes.ask(node, cabin)
          isSharp(shares(scene, node, start + lamp, i))
        }
        found = ((0 until scene.boxes.lamps.count).map(i => scene.boxes.lamps(i).map.side), sharp)
      }
      found
    }

    assert(sidesAndRods(PreciseShadows()) == (Seq(1024, 1024), Seq(false, false, false, false)))
    assert(sidesAndRods(PreciseShadows(megabytes = 64, lampSide = 4096)) == (Seq(4096, 4096), Seq(true, true, true, true)))
    assert(sidesAndRods(PreciseShadows(megabytes = 48, lampSide = 4096))._1 == Seq(4096, 2048))
    assert(sidesAndRods(PreciseShadows(megabytes = 64, lampSide = 4096, finestTexel = 0.004)) == (Seq(1024, 1024), Seq(false, false, false, false)))
  }

  test("sides and texels of precise shadows out of bounds are refused by the bound") {
    for ((made, told) <- Seq[(() => PreciseShadows, String)](
      (() => PreciseShadows(lampSide = 8192)) -> "of lamps of 8192 texels: a power of two from 256 to 4096",
      (() => PreciseShadows(side = 1000)) -> "of the sun of 1000 texels: a power of two from 256 to 4096",
      (() => PreciseShadows(finestTexel = 0)) -> "texels of 0.0 m: from 0.0001 to 1")) {
      assert(intercept[IllegalArgumentException](made()).getMessage.nn.contains(told))
    }
  }

  deviceTest("lamps that lack room for a whole side have a half") {
    withLamps(precise = PreciseShadows(megabytes = 8, lamps = 5)) { scene =>
      for (i <- 0 until 5) scene.light.still.put(i, street, facing(start + Pga3dVector(0.5 * i, 5, 2), down))
      val (near, far) = (Placement.at(start.x, start.y, start.z + 1.2), Placement.at(start.x, start.y, start.z + 9))
      for (step <- 0 to 1) {
        scene.boxes.ask(near, cabin, priority = 0)
        scene.boxes.ask(far, cabin, priority = 1)
        scene.frame(from(start))
        val sides = (0 until scene.boxes.lamps.count).map(i => scene.boxes.lamps(i).map.side)
        assert(sides == Seq(512, 512, 512, 512, 512, 1024, 1024, 512, 512, 512), sides.toString)
        assert(scene.boxes.smaller == 3 && scene.boxes.withoutMap == 0)
      }
    }
  }

  deviceTest("a box whose sun rises takes the room of its lamps, and gives it back") {
    val suns = new TestSuns(ArraySeq.empty)
    withLamps(suns, precise = PreciseShadows(megabytes = 8)) { scene =>
      val node = car(scene.scene, at(start + Pga3dVector(0, 0, 1.2)), width = 0.1)
      val lamp = start + Pga3dVector(1, 5, 2)
      scene.light.still.put(0, street, facing(lamp, down))
      for (hasMoon <- Seq(false, true, false)) {
        suns.lights = if (hasMoon) ArraySeq(DirectionalLight(up, Illuminance(0.1, 0.1, 0.1))) else ArraySeq.empty
        for (step <- 0 to 1) {
          scene.boxes.ask(node, cabin)
          assert(shares(scene, node, lamp).head < 0.01)
          assert(scene.boxes.lamps.count == (if (hasMoon) 0 else 1) && scene.boxes.sides.size == (if (hasMoon) 1 else 0))
        }
      }
    }
  }

  deviceTest("boxes and lamps come, go and move at random: every shadow in a box is that of what stands before the lamp") {
    val suns = new TestSuns(ArraySeq(DirectionalLight(up, Illuminance(0.01, 0.01, 0.01))))
    for ((precise, name) <- Seq(PreciseShadows(megabytes = 40) -> "enough", PreciseShadows(megabytes = 8, boxes = 3) -> "short",
      PreciseShadows(megabytes = 80, lampSide = 4096) -> "large")) withLamps(suns, precise = precise) { scene =>
      val random = new Random(7)
      val sphere = scene.scene.load(Model(TestShapes.sphere(rings = 32), Material("ball")))

      def within(metres: Double) = start + Pga3dVector(random.between(-metres, metres), random.between(-1.0, 1.0), random.between(-metres, metres))

      def ball(): Placement = Placement(at(within(4)), scale = random.between(0.1, 0.4))

      val balls = Array.fill(40)(scene.scene.add(sphere, ball()))
      val boxes = Array.fill(4)(Placement.at(start.x, start.y, start.z))
      var (dark, lit, drawn, inBoxes) = (0, 0, 0, 0)
      for (frame <- 0 until 60) {
        if (frame % 3 > 0) for (_ <- 0 until 3) scene.scene.move(balls(random.nextInt(balls.length)), ball().pose)
        if (frame % 4 > 0) for (_ <- 0 until 2) {
          val middle = within(3)
          boxes(random.nextInt(boxes.length)) = Placement.at(middle.x, middle.y, middle.z, yaw = random.between(-3.0, 3.0), scale = random.between(0.5, 1.5))
        }
        if (frame % 5 == 0) for (i <- 0 until 6) {
          if (random.nextInt(4) == 0) scene.light.still.remove(i)
          else {
            val towards = TestCameras.vector(random, 1).normalizedByNorm
            val from = start - towards * random.between(6.0, 14.0)
            val lamp = Lamp(if (i % 2 == 0) Beam.point(100) else Beam.cone(100, 0.6, 1.0), LampColor.white, reach = 40)
            scene.light.still.put(i, lamp, facing(from, towards))
          }
        }
        val asked = boxes.take(2 + frame / 7 % 3)
        for (box <- asked) scene.boxes.ask(box, cabin, priority = 0)

        val places = for (box <- asked.to(ArraySeq); i <- 0 until 6; if scene.light.still.has(i); _ <- 0 until 60) yield {
          ProbedPlace(box(Pga3dPoint(random.between(-0.8, 0.8), random.between(-0.5, 0.5), random.between(-1.0, 1.0))), Pga3dVector.zero, i)
        }
        val shares = scene.frame(from(start + Pga3dVector(0, 0, -6)), places)
        for ((asked, share) <- places.zip(shares)) {
          val volume = scene.light.still.volumes(asked.number)
          val ray = asked.place - volume.place
          val towards = ray.normalizedByNorm
          val isLit = towards.x * volume.axis.x + towards.y * volume.axis.y + towards.z * volume.axis.z > volume.cosine + 0.02
          val off = balls.map { node =>
            val ball = node.inWorld()
            val to = ball.pose.origin - volume.place
            val along = Math.clamp(to.antiDotI(towards), 0.0, ray.norm)
            (to - towards * along).norm - ball.scale
          }
          // the common maps are read where there is no room for others
          val edge = 0.15
          if (isLit && off.min > edge) {
            assert(share > 0.98, s"$name, frame $frame, $asked")
            lit += 1
          } else if (isLit && balls.exists { node =>
            val ball = node.inWorld()
            val to = ball.pose.origin - volume.place
            val along = to.antiDotI(towards)
            along + ball.scale + edge < ray.norm && (to - towards * along).norm < ball.scale - edge
          }) {
            assert(share < 0.02, s"$name, frame $frame, $asked")
            dark += 1
          }
        }
        drawn += scene.boxes.drawn
        inBoxes += scene.boxes.lamps.count
      }
      info(s"$name: $dark in the shadow, $lit in the light, $inBoxes maps of lamps, $drawn drawn with those of the sun")
      assert(dark > 200 && lit > 10_000 && inBoxes > 60)
    }
  }

  deviceTest("two cars under two lamps have fine shadows of their own, and one that turns has its own maps drawn alone") {
    withLamps(precise = PreciseShadows(megabytes = 64)) { scene =>
      val cars = ArraySeq(Pga3dVector(-1.4, 0, 2.2), Pga3dVector(1.3, 0, 2.4)).map(to => car(scene.scene, at(start + to)))
      val lamps = ArraySeq(start + Pga3dVector(2, 7, 4), start + Pga3dVector(-3, 6, 3))
      for ((lamp, i) <- lamps.zipWithIndex) scene.light.still.put(i, street, facing(lamp, down))
      for ((yaw, drawn) <- Seq(0.0 -> 4, 0.4 -> 2)) {
        scene.scene.move(cars.last, at(start + Pga3dVector(1.3, 0, 2.4), yaw))
        val counts = for (car <- cars; (lamp, i) <- lamps.zipWithIndex) yield {
          cars.foreach(scene.boxes.ask(_, cabin))
          val found = shares(scene, car, lamp, i)
          assert(isSharp(found), s"lamp $i: $found")
          scene.boxes.drawn
        }
        assert(counts == ArraySeq(drawn, 0, 0, 0))
      }
    }
  }

  deviceTest("the last lamp goes out: a list without lamps reads no maps of the list before") {
    withLamps() { scene =>
      val node = car(scene.scene, at(start + Pga3dVector(0, 0, 2)))
      val lamp = start + Pga3dVector(2, 7, 4)
      scene.light.still.put(0, street, facing(lamp, down))
      scene.boxes.ask(node, cabin)
      assert(isSharp(shares(scene, node, lamp)))
      scene.light.still.remove(0)
      scene.boxes.ask(node, cabin)
      assert(shares(scene, node, lamp).forall(_ == 1) && scene.boxes.lamps.count == 0)
    }
  }

  deviceTest("maps of lamps planned before those of the sun are refused") {
    val suns = new TestSuns(ArraySeq(TestSuns.sun(up)))
    withScope { scope =>
      val scene = scope(new Scene(glsl, suns, me.kright.prostor.view.HdrPicture.formats(), new OneVersion(0), lighting = LampLighting))
      scene.prepare(ShadowImage.formats)
      val culler = scope(new ShadowCuller(glsl))
      val boxes = scope(new PreciseBoxes)
      val sun = scope(new SunMaps(scene, SunShadows(side = 512, levels = 3), boxes))
      val lamps = scope(new LampMaps(scene, scope(new MapRowPlacer(glsl)), atOnce, boxes))
      device.queue.record("test/refused") { list =>
        val seen = scene.select(list, from(start))
        val draws = culler.begin(list, seen)
        lamps.plan(list, seen, new FrameLamps, draws)
        intercept[IllegalStateException](sun.plan(list, seen, draws))
      }.close()
    }
  }
}
