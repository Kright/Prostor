package me.kright.prostor.light

import me.kright.gametools.pga3d.*
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.model.*
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.VulkanDevice
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** Cars of rods over a floor, far from zero. */
class PreciseBoxesSuite extends SceneSuite {
  private val start = Pga3dPoint(300_000.3, 1.7, -700_000.6)
  private val up = Pga3dVector(0, 1, 0)
  private val overhead = TestSuns.sun(up)
  /** texels of 4.7 cm at the eye */
  private val coarse = SunShadows(side = 512, levels = 4, nearest = 12)
  private val cabin = around(Pga3dPoint(0, 0, 0), 0.9, 0.6, 1.1)
  /** its lower side is the floor of the car, 0.4 m under the rod */
  private val shelf = -0.4

  private def around(center: Pga3dPoint, x: Double, y: Double, z: Double): Pga3dAABB = {
    Pga3dAABB(center - Pga3dVector(x, y, z), center + Pga3dVector(x, y, z))
  }

  private def rod(name: String, center: Pga3dPoint, width: Double, length: Double): Mesh = SolidMesh.box(name, around(center, width / 2, width / 2, length / 2))

  private def withBoxes(suns: TestSuns = new TestSuns(ArraySeq(overhead)), precise: PreciseShadows = PreciseShadows())(body: SunScene => Unit)(using VulkanDevice): Unit = {
    withScope(scope => body(scope(new SunScene(glsl, suns, coarse, new OneVersion(0), precise))))
  }

  /** its rod goes along z */
  private def car(scene: Scene, at: Pga3dMotor, width: Double = 0.01, x: Double = 0): SceneNode = {
    scene.add(scene.load(Model(rod("rod", Pga3dPoint(x, 0, 0), width, length = 1.6), Material("rod"))), at)
  }

  private def at(place: Pga3dPoint, yaw: Double = 0): Pga3dMotor = Placement.at(place.x, place.y, place.z, yaw).pose

  private def from(eye: Pga3dPoint) = looking(eye, 1280, 800)

  /** the shares at places of the space of a node, on what looks up there */
  private def sharesIn(sun: SunScene, node: SceneNode, eye: Pga3dPoint = start)(places: Pga3dPoint*): ArraySeq[Double] = {
    val placement = node.inWorld()
    sun.frame(from(eye), places.map(place => (placement(place), placement.pose.sandwich(up))).to(ArraySeq))
  }

  private def onShelf(x: Double, z: Double = 0.1): Pga3dPoint = Pga3dPoint(x, shelf, z)

  deviceTest("a rod of 1 cm casts its shadow in a box, and is lost in the common map") {
    withBoxes() { sun =>
      val node = car(sun.scene, at(start + Pga3dVector(0.31, 0, 2.17), yaw = 0.4))
      val places = Seq(onShelf(0), onShelf(0.02), onShelf(-0.02), onShelf(0.3))
      assert(sharesIn(sun, node)(places*).head > 0.6, "nobody has named a box")
      assert(sun.boxes.bytes == 0)
      sun.boxes.ask(node, cabin)
      val named = sharesIn(sun, node)(places*)
      assert(named(0) < 0.05 && named.tail.forall(_ > 0.99), named.toString)
      sun.boxes.ask(node.inWorld(), cabin, priority = 0)
      assert(sharesIn(sun, node)(places*) == named, "by its place")
      assert(sharesIn(sun, node)(places*).head > 0.6, "it is named no more")
    }
  }

  deviceTest("over 5 cm at the sides of a box its map takes over, outside nothing changes") {
    withBoxes() { sun =>
      val node = car(sun.scene, at(start + Pga3dVector(0.3, 0, 2)))
      // the rod sticks out of a box that ends at z = 0.5
      val short = Pga3dAABB(cabin.min, Pga3dPoint(0.9, 0.6, 0.5))
      val places = ArraySeq.tabulate(61)(i => onShelf(0, z = 0.4 + 0.0025 * i))
      val common = sharesIn(sun, node)(places*)
      sun.boxes.ask(node, around(short.center, 3, 3, 3))
      sharesIn(sun, node)(places*)
      sun.boxes.ask(node, short)
      val shares = sharesIn(sun, node)(places*)
      assert(shares.head < 0.05)
      for (i <- places.indices if places(i).z > 0.5) assert(shares(i) == common(i))
      for ((a, b) <- shares.zip(shares.tail)) assert(b >= a - 0.01 && b - a < 0.08)
    }
  }

  deviceTest("a wheel turns in a car that stands, and takes its shadow along; when it rests nothing is drawn") {
    withBoxes() { sun =>
      val scene = sun.scene
      val steel = Material("steel")
      val spoke = Node("wheel", Placement.id, ArraySeq(MeshPart(rod("spoke", Pga3dPoint(0, 0, 0), width = 0.012, length = 0.4), steel)), children = ArraySeq.empty)
      val body = Node("car", Placement.id, ArraySeq(MeshPart(rod("sill", Pga3dPoint(0.7, 0, 0), width = 0.05, length = 1), steel)), children = ArraySeq(spoke))
      val node = scene.add(scene.load(new Model(body, notes = ArraySeq.empty[String])), at(start + Pga3dVector(0.3, 0, 2), yaw = 1))
      val wheel = node.node("wheel")

      /** at the ends of the spoke as it stands at two angles */
      def at0And(angle: Double): Seq[Double] = {
        sun.boxes.ask(node, cabin)
        val end = Placement.at(0, 0, 0, angle)(Pga3dPoint(0, 0, 0.17))
        sharesIn(sun, node)(onShelf(0, 0.17), onShelf(end.x, end.z)).map(share => Math.rint(share * 10) / 10)
      }

      assert(at0And(0.5) == Seq(0, 1))
      for (i <- 1 to 5) {
        scene.move(wheel, Placement.at(0, 0, 0, yaw = 0.3 * i).pose)
        assert(at0And(0.3 * i) == Seq(1, 0), s"step $i")
        assert(sun.boxes.drawn == 1, s"step $i")
      }
      for (_ <- 0 until 3) {
        assert(at0And(1.5) == Seq(1, 0))
        assert(sun.boxes.drawn == 0)
      }
    }
  }

  deviceTest("a box that goes, turns or grows over what stands is drawn once, and has its shadows") {
    withBoxes() { sun =>
      // at zero, or the turn moves the center by the last bit too
      val place = Pga3dPoint(0, 0, 0)
      val node = car(sun.scene, at(place))
      val boxes = Seq("first" -> Placement(at(place)), "turned" -> Placement(at(place, yaw = 0.1)), "grown" -> Placement(at(place, yaw = 0.1), scale = 1.05),
        "gone" -> Placement(at(place + Pga3dVector(0.2, 0, 0), yaw = 0.1), scale = 1.05))
      for ((name, box) <- boxes; drawn <- Seq(1, 0)) {
        sun.boxes.ask(box, cabin, priority = 0)
        val shares = sharesIn(sun, node, eye = Pga3dPoint(-0.31, 0, -2.17))(onShelf(0), onShelf(0.02), onShelf(-0.02))
        assert(shares.head < 0.05 && shares.tail.forall(_ > 0.99), s"$name: $shares")
        assert(sun.boxes.drawn == drawn, name)
      }
    }
  }

  deviceTest("what stands beside a car and between it and the sun is in its map, what comes and goes there too, and what moves elsewhere is no reason to draw it") {
    val towards = TestSuns.at(0.6)
    withBoxes(new TestSuns(ArraySeq(TestSuns.sun(towards)))) { sun =>
      val scene = sun.scene
      val node = car(scene, at(start + Pga3dVector(0, 0, 3)))
      val ball = scene.load(Model(TestShapes.sphere(rings = 24), Material("ball")))
      val place = Pga3dPoint(0.5, 0, 0.2)
      val between = node.inWorld()(place) + towards.normalizedByNorm * 40

      def share(): Double = {
        sun.boxes.ask(node, cabin)
        Math.rint(sharesIn(sun, node)(place).head * 100) / 100
      }

      assert(share() == 1)
      val far = scene.add(ball, at(between))
      assert(share() == 0 && sun.boxes.drawn == 1)
      scene.move(far, at(between + Pga3dVector(0, 0, 30)))
      assert(share() == 1 && sun.boxes.drawn == 1)
      scene.move(far, at(between + Pga3dVector(0, 0, 40)))
      assert(share() == 1 && sun.boxes.drawn == 0, "beside the way")
      scene.move(far, at(node.inWorld()(place) - towards.normalizedByNorm * 10))
      assert(share() == 1 && sun.boxes.drawn == 0, "behind")
      for ((place, isShaded) <- Seq((between, true), (between + Pga3dVector(0, 0, 30), false))) {
        scene.move(far, at(place))
        assert(share() == (if (isShaded) 0 else 1) && sun.boxes.drawn == 1, "it comes and goes")
      }
      scene.remove(far)

      val aside = Pga3dVector.crossRightHanded(towards, up).normalizedByNorm
      assert(share() == 1)
      val hill = scene.add(ball, Placement(at(between + aside * 22.5), scale = 20))
      assert(share() == 1 && sun.boxes.drawn == 0, "its edge is beside the box")
      scene.move(hill, at(between + aside * 20.4))
      sun.boxes.ask(node, cabin)
      assert(sharesIn(sun, node)(place + aside * 0.7).head < 0.01 && sun.boxes.drawn == 1, "its edge is over the box")
    }
  }

  deviceTest("a plane in a box has no shadow on itself, however low the sun") {
    val random = new Random(6)
    for (height <- Seq(0.9, 0.3, 0.1)) {
      withBoxes(new TestSuns(ArraySeq(TestSuns.sun(TestSuns.at(height))))) { sun =>
        val slab = SolidMesh.box("slab", Pga3dAABB(Pga3dPoint(-0.85, shelf - 0.02, -1.05), Pga3dPoint(0.85, shelf, 1.05)))
        val node = sun.scene.add(sun.scene.load(Model(slab, Material("slab"))), at(start + Pga3dVector(0.3, 0, 2), yaw = 0.6))
        sun.boxes.ask(node, cabin)
        val shares = sharesIn(sun, node)(Seq.fill(2000)(onShelf(random.between(-0.8, 0.8), random.between(-1.0, 1.0)))*)
        assert(shares.min > 0.99, s"the sun at $height")
      }
    }
  }

  deviceTest("the shadows of a car on itself do not change while it drives and turns under the sun") {
    withBoxes() { sun =>
      val node = car(sun.scene, at(start + Pga3dVector(0.3, 0, 2)))
      val places = ArraySeq.tabulate(200)(i => onShelf(0.0002 * i - 0.02, z = 0.01 * (i % 7)))

      def drive(isNamed: Boolean): ArraySeq[ArraySeq[Double]] = ArraySeq.tabulate(20) { i =>
        val way = Pga3dVector(0.8137 * i, 0.011 * Math.sin(i), 0.677 * i)
        sun.scene.move(node, at(start + Pga3dVector(0.3, 0, 2) + way, yaw = 0.37 * i))
        if (isNamed) sun.boxes.ask(node, cabin)
        sharesIn(sun, node, eye = start + way)(places*)
      }

      def change(frames: ArraySeq[ArraySeq[Double]]): Double = frames.zip(frames.tail).map((a, b) => a.zip(b).map((x, y) => Math.abs(x - y)).max).max

      val named = drive(isNamed = true)
      assert(named.head.min < 0.05)
      assert(change(named) < 0.03)
      assert(change(drive(isNamed = false)) > 0.1)
    }
  }

  deviceTest("the sun turns around a box: it is drawn when an edge has gone half a texel, and its shadows are where they should be") {
    val suns = new TestSuns(ArraySeq(TestSuns.sun(TestSuns.at(1.3))))
    withBoxes(suns) { sun =>
      val node = car(sun.scene, at(start + Pga3dVector(0.3, 0, 2)))
      var drawn = 0
      // it goes over the zenith
      for (i <- 0 until 600) {
        val towards = TestSuns.at(1.3 + 1e-3 * i)
        suns.lights = ArraySeq(TestSuns.sun(towards))
        sun.boxes.ask(node, cabin)
        val shadow = towards.x / towards.y * shelf
        val shares = sharesIn(sun, node)(onShelf(shadow), onShelf(shadow + 0.025), onShelf(shadow - 0.025))
        assert(shares(0) < 0.1 && shares(1) > 0.95 && shares(2) > 0.95, s"$i: $shares")
        drawn += sun.boxes.drawn
      }
      assert(drawn == 600)
      for (i <- 0 until 100) {
        suns.lights = ArraySeq(TestSuns.sun(TestSuns.at(1.9 + 5e-6 * i)))
        sun.boxes.ask(node, cabin)
        sharesIn(sun, node)(onShelf(0))
        drawn += sun.boxes.drawn
      }
      assert(drawn >= 601 && drawn <= 603)
    }
  }

  deviceTest("a map is as fine as its box is seen, two boxes read their own, and what has no room is told") {
    withBoxes(precise = PreciseShadows(megabytes = 8, boxes = 3)) { sun =>
      val near = car(sun.scene, at(start + Pga3dVector(0, 0, 0.5)))
      val unnamed = car(sun.scene, at(start + Pga3dVector(2.5, 0, 3)))
      val far = car(sun.scene, at(start + Pga3dVector(0, 0, 12)))
      val boxes = sun.boxes

      def shares(asks: => Unit): Seq[Double] = Seq(near, unnamed, far).map { node =>
        asks
        Math.rint(sharesIn(sun, node)(onShelf(0)).head * 10) / 10
      }

      def sides: Seq[Int] = boxes.sides

      shares(boxes.ask(far, cabin))
      assert(sides == Seq(512) && boxes.smaller == 0 && boxes.withoutMap == 0)

      shares {
        boxes.ask(far, cabin)
        boxes.ask(near, cabin)
      }
      assert(sides == Seq(2048) && boxes.smaller == 0 && boxes.withoutMap == 1, "the near one takes all")

      val both = shares {
        boxes.ask(near, cabin)
        boxes.ask(far, cabin, priority = 1)
      }
      assert(sides == Seq(512, 1024) && boxes.smaller == 1 && boxes.withoutMap == 0)
      assert(both(0) < 0.2 && both(1) == 1 && both(2) < 0.6)
    }
    withBoxes(precise = PreciseShadows(side = 512)) { sun =>
      val node = car(sun.scene, at(start + Pga3dVector(0, 0, 0.5)), width = 0.05)
      for (step <- 0 to 1) {
        sun.boxes.ask(node, cabin)
        assert(sharesIn(sun, node)(onShelf(0)).head < 0.1)
        assert(sun.boxes.sides == Seq(512) && sun.boxes.smaller == 0 && sun.boxes.drawn == 1 - step)
      }
    }
    withBoxes(precise = PreciseShadows(megabytes = 24, boxes = 2)) { sun =>
      val cars = ArraySeq.tabulate(4)(i => car(sun.scene, at(start + Pga3dVector(2.5 * i, 0, 2)), width = 0.03))
      val found = cars.map { asked =>
        for (node <- cars) sun.boxes.ask(node, cabin, priority = if (node eq cars(3)) 1 else 0)
        Math.rint(sharesIn(sun, asked)(onShelf(0)).head * 2) / 2
      }
      assert(found.map(_ == 0) == ArraySeq(true, false, false, true) && sun.boxes.withoutMap == 2)
    }
  }

  deviceTest("an eye that sways does not make maps change to and fro") {
    withBoxes(precise = PreciseShadows(boxes = 1)) { sun =>
      val cars = Seq(-1, 1).map(side => car(sun.scene, at(start + Pga3dVector(1.5 * side, 0, 0))))
      def drawnFrom(x: Double, z: Double): Int = {
        for (node <- cars) sun.boxes.ask(node, cabin)
        sun.frame(from(start + Pga3dVector(x, 0, -z)))
        sun.boxes.drawn
      }

      val sides = (0 until 60).map { i =>
        val far = 3 * Math.pow(1.05, i)
        (0 until 4).map(k => drawnFrom(x = 0, far * (1 + 0.04 * (k % 2)))).sum
      }
      assert(sides.sum >= 5 && sides.sum <= 7, "a map for each side, from 2048 to 64")
      drawnFrom(x = 0, z = 3)
      assert((0 until 10).map(i => drawnFrom(x = 0.05 * (i % 2 * 2 - 1), z = 3)).sum <= 1)
      assert(drawnFrom(x = 2.5, z = 0) + drawnFrom(x = -2.5, z = 0) >= 1, "the nearer one")
    }
  }

  deviceTest("holes between tiles are no reason to leave a box without a map") {
    withBoxes(precise = PreciseShadows(megabytes = 8, boxes = 8)) { sun =>
      def ring(count: Int, radius: Double): Seq[SceneNode] = Seq.tabulate(count) { i =>
        val turn = 2 * Math.PI / count * i
        car(sun.scene, at(start + Pga3dVector(radius * Math.cos(turn), 0, radius * Math.sin(turn))), width = 0.05)
      }
      val (near, far) = (ring(3, 5.5), ring(8, 10.5))

      def frame(nodes: Seq[SceneNode]): Seq[Double] = {
        for (node <- nodes) sun.boxes.ask(node, cabin)
        sun.frame(from(start), nodes.map(node => (node.inWorld()(onShelf(0)), up)).to(ArraySeq))
      }

      frame(far)
      assert(sun.boxes.sides == Seq.fill(8)(512))
      val shares = frame(far(0) +: near :+ far(4))
      assert(sun.boxes.sides == Seq(1024, 1024, 1024, 512, 512) && shares.max < 0.4, shares.toString)
    }
  }

  deviceTest("boxes come, go and change their sizes at random: each has the shadows it should have") {
    withBoxes(precise = PreciseShadows(megabytes = 8, boxes = 4)) { sun =>
      val random = new Random(5)
      def x(car: Int): Double = 0.2 * car - 0.5
      val cars = ArraySeq.tabulate(6)(i => car(sun.scene, at(start + Pga3dVector(2.5 * i - 6, 0, 2 + 2 * i), yaw = i), width = 0.1, x = x(i)))
      var smaller, common = 0
      for (step <- 0 until 300) {
        val eye = start + Pga3dVector(random.between(-8.0, 8.0), 0, random.between(-15.0, 10.0))
        val asked = random.shuffle(cars).take(random.nextInt(5))
        val priorities = asked.map(_ => random.nextInt(2))
        def ask(): Unit = for ((node, priority) <- asked.zip(priorities)) sun.boxes.ask(node, cabin, priority)
        ask()
        if (random.nextInt(10) == 0) {
          sun.giveUp(from(eye))
          ask()
        }
        val places = asked.flatMap(node => (0 until 6).map(i => (node.inWorld()(onShelf(x(i))), up)))
        val shares = sun.frame(from(eye), places).grouped(6).to(ArraySeq)
        smaller += sun.boxes.smaller
        common += sun.boxes.withoutMap
        assert(sun.boxes.sides.size + sun.boxes.withoutMap == asked.size)
        for ((node, ofNode) <- asked.zip(shares); i <- 0 until 6 if sun.boxes.withoutMap == 0) {
          assert(if (node eq cars(i)) ofNode(i) < 0.2 else ofNode(i) > 0.8, s"step $step, at $i of car ${cars.indexOf(node)}: ${ofNode(i)}, ${sun.boxes.sides}")
        }
      }
      info(s"$smaller smaller, $common had no room")
      assert(smaller > 5 && common > 5)
    }
  }

  deviceTest("a map that lacked room is drawn anew, a day without a light drops what was asked for") {
    val suns = new TestSuns(ArraySeq(overhead))
    withBoxes(suns) { sun =>
      val node = car(sun.scene, at(start + Pga3dVector(0.3, 0, 2)))
      def share(): Double = {
        sun.boxes.ask(node, cabin)
        sharesIn(sun, node)(onShelf(0)).head
      }
      share()
      assert(share() < 0.05 && sun.boxes.drawn == 0)
      sun.boxes.sun.drawn(tag = 0, commands = 100, isWhole = false)
      assert(share() < 0.05 && sun.boxes.drawn == 1)
      suns.lights = ArraySeq.empty
      assert(share() == 1)
      suns.lights = ArraySeq(overhead)
      assert(sharesIn(sun, node)(onShelf(0)).head > 0.6)
      assert(share() < 0.05)
    }
  }
}
