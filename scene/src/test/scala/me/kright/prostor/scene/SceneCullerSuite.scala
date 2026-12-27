package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.{Camera, TestCameras, ViewGroup, Viewpoint}
import me.kright.prostor.model.*
import me.kright.prostor.scene.cull.{DrawnObject, SceneCuller}
import me.kright.prostor.scene.gpu.SceneTables
import me.kright.prostor.scene.TestScenes.{at, cockpit, models, stand}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Random

class SceneCullerSuite extends SceneCullingSuite {
  /** around `center`: near, far and very far ones, in blocks of one mesh and one by one, with holes between them */
  private def fill(random: Random, tables: SceneTables, center: Pga3dPoint, count: Int): Unit = {
    val of = models(random, tables)
    val roots = ArrayBuffer[SceneNode]()
    var left = count
    while (left > 0) {
      val inBlock = Math.min(left, if (random.nextBoolean()) 1 + random.nextInt(4) else 1 + random.nextInt(300))
      val places = ArraySeq.fill(inBlock) {
        val distance = random.nextInt(20) match {
          case 0 => 1e6
          case 1 => 20.0
          case _ => 2000.0
        }
        val place = TestParts.placement(random)
        val moved = center + TestCameras.vector(random, distance)
        at(moved.x, moved.y, moved.z, scale = place.scale * (if (distance == 1e6) 1000 else 1))
      }
      roots += tables.objects.add(of(random.nextInt(of.size)), FlatArray.from(places))
      left -= inBlock
    }
    for (root <- roots if random.nextInt(8) == 0) tables.objects.remove(root)
  }

  deviceTest("100 000 random spheres, some of them 1e6 m away, for one to three displays and all numbers of samples") {
    withCuller { (tables, culler) =>
      val random = new Random(1)
      val center = Pga3dPoint(300_000, 50, -700_000)
      fill(random, tables, center, count = 100_000)
      for ((displays, samples) <- ArraySeq((1, 1), (2, 2), (3, 4), (3, 8))) {
        val found = culled(culler, cockpit(random, center, displays), samples)
        requireRight(tables, found)
        val drawn = (0 until displays).map(found.drawnIn(_, hasCount).size)
        info(s"$displays displays, $samples samples: ${drawn.mkString(", ")} objects are drawn, ${found.rows.map(_.length).sum} commands")
        assert(drawn.forall(_ > 1000))
      }
    }
  }

  deviceTest("things of nodes with numbers of their own: of more and of less detail, with distances of versions, and such that end softly or at once") {
    withCuller { (tables, culler) =>
      val random = new Random(7)
      val center = Pga3dPoint(-3000, 20, 8000)
      fill(random, tables, center, count = 20_000)
      val viewpoint = cockpit(random, center, displays = 2)
      val before = culled(culler, viewpoint)
      for (root <- tables.objects.roots if random.nextInt(3) > 0) {
        root.lod = NodeLod(detail = Math.exp(2 * random.nextGaussian()), end = if (random.nextBoolean()) Double.PositiveInfinity else 3000 * random.nextDouble(),
          band = if (random.nextInt(4) == 0) 0 else random.nextDouble(),
          distances = ArraySeq.fill(random.nextInt(5))(1 + 1000 * random.nextDouble()).sorted)
        tables.objects.writeLods(root)
      }
      for (samples <- ArraySeq(1, 2, 4, 8)) {
        val found = culled(culler, viewpoint, samples)
        requireRight(tables, found)
        val (nothing, ending) = (found.chosen.count(_.isNothing) - before.chosen.count(_.isNothing), found.chosen.count(_.isEnding))
        assert(nothing > 1000 && ending > 200, s"$nothing have ended and $ending are ending")
        assert(found.drawnIn(0, hasCount).forall(slot => !found.chosen(slot).isNothing))
      }
      for (root <- tables.objects.roots) {
        root.lod = null
        tables.objects.writeLods(root)
      }
      assert(culled(culler, viewpoint).chosen == before.chosen)
    }
  }

  deviceTest("nodes that are versions of one thing, many at once and one by one, turned and scaled, with numbers of their own below them, softly or at once") {
    withCuller { (tables, culler) =>
      val random = new Random(11)
      val center = Pga3dPoint(5000, 20, -8000)
      val of = models(random, tables)
      def placeAround(): Placement = {
        val place = center + TestCameras.vector(random, 1500)
        Placement(Pga3dTranslator.addVector(place.toVectorUnsafe).geometric(TestCameras.rotor(random)), random.between(0.5, 4.0))
      }

      val alone = ArraySeq.fill(400) {
        val thing = tables.objects.add("thing", placeAround(), under = null)
        for (_ <- 0 until 1 + random.nextInt(4)) tables.objects.add(of(random.nextInt(of.size)), FlatArray.from(ArraySeq(TestParts.placement(random))), thing)
        thing
      }
      val tree = tables.load(new Model(Node("town", children = ArraySeq.fill(3)(TestParts.tree(random, "part", depth = 1)(of(random.nextInt(of.size)).model.root.parts))), ArraySeq.empty))
      val towns = ArraySeq.fill(8)(tables.objects.add(tree, FlatArray.from(ArraySeq.fill(200)(placeAround()))))
      def say(): Unit = for (thing <- alone ++ towns) {
        thing.lod = NodeLod(detail = Math.exp(random.nextGaussian()), end = if (random.nextBoolean()) Double.PositiveInfinity else 100 + 2000 * random.nextDouble(),
          band = if (random.nextInt(4) == 0) 0 else random.nextDouble(),
          distances = ArraySeq.fill(random.nextInt(5))(1 + 2000 * random.nextDouble()).sorted, childrenAreVersions = random.nextInt(8) > 0)
        for (child <- thing.children) {
          val begin = 500 * random.nextDouble()
          child.lod = if (random.nextInt(3) > 0) null else NodeLod(detail = 2, begin = begin, end = begin + 1000 * random.nextDouble() + 1, distances = ArraySeq(100, 400))
        }
        tables.objects.writeLods(thing)
      }

      val viewpoint = cockpit(random, center, displays = 2)
      for (samples <- ArraySeq(1, 4, 8)) {
        say()
        for (thing <- alone if random.nextInt(4) == 0) tables.objects.moves.move(thing, placeAround())
        for (thing <- alone; child <- thing.children if random.nextInt(8) == 0) tables.objects.moves.move(child, TestParts.placement(random))
        for (town <- towns; _ <- 0 until 20) tables.objects.moves.move(town, random.nextInt(town.standCount), placeAround())
        for (thing <- alone if thing.children.size > 1 && random.nextInt(10) == 0) tables.objects.remove(thing.children(0))
        val found = culled(culler, viewpoint, samples)
        requireRight(tables, found)
        val (coming, going) = (found.chosen.count(chosen => chosen.isBeginning && !chosen.isNothing), found.chosen.count(_.isEnding))
        info(s"$samples samples: of ${found.chosen.size} objects $coming are coming, $going are going, ${found.chosen.count(_.isNothing)} are not there")
        assert(coming > 30 && going > 30)
      }
      (alone ++ towns).foreach(tables.objects.remove)
      assert(tables.objects.slots.taken == 0)
    }
  }

  /** the only version, so what is chosen does not matter */
  private def ball(tables: SceneTables): SceneModel = tables.load(Model(TestParts.mesh(new Random(2), "ball", lods = 1), Material("plain")))

  private def objectsDrawn(found: Culled, list: Int = 0)(using VulkanDevice): Set[Int] = found.drawnIn(list, hasCount).toSet

  deviceTest("spheres that reach over an edge of a display by a thousandth of their radius are seen, those as far outside are not") {
    withCuller { (tables, culler) =>
      val random = new Random(3)
      val model = ball(tables)
      val sphere = model.model.root.parts.head.mesh.sphere
      for (origin <- ArraySeq(Pga3dPoint(0, 0, 0), Pga3dPoint(1e6, -3e5, 1e6))) {
        val viewpoint = cockpit(random, origin, displays = 1)
        val camera = viewpoint.groups(0).cameras(0)
        val corners = ArraySeq((0.5, 0.0), (0.5, 1.0), (0.0, 0.5), (1.0, 0.5))
        val planes = camera.volume(camera.eye).planes
        def touching(share: Double): ArraySeq[Pga3dPoint] = for ((x, y) <- corners; distance <- ArraySeq(10.0, 300.0)) yield {
          val onEdge = camera.towards(x, y) * distance
          val plane = planes.toArray.minBy(plane => Math.abs(onEdge.toPointUnsafe v plane))
          camera.eye + onEdge - Pga3dVector(plane.x, plane.y, plane.z) * (sphere.r * share)
        }

        def nodeAt(center: Pga3dPoint): Unit = {
          val place = center - sphere.center
          stand(tables, model, at(place.x, place.y, place.z))
        }

        val first = tables.objects.slots.end
        val inside = touching(0.999)
        inside.foreach(nodeAt)
        touching(1.001).foreach(nodeAt)
        val found = culled(culler, viewpoint)
        requireRight(tables, found)
        assert(objectsDrawn(found).filter(_ >= first) == (first until first + inside.size).toSet)
      }
    }
  }

  deviceTest("a thing whose vertices move is seen as far as they reach, and has the version of one that stands still") {
    withScope { scope =>
      val tables = scope(new SceneTables(glsl, small, ArraySeq(TestTypes.swinging)))
      val culler = scope(new SceneCuller(tables, lods, glsl))
      val mesh = TestParts.mesh(new Random(6), "ball", lods = 4)
      val ball = mesh.sphere
      val still = tables.load(Model(mesh, Material("still")))
      val moving = tables.load(Model(mesh, Material("moving", slot = TestTypes.swingingSlot(0.1))))
      val scale = 0.05
      val radius = scale * ball.r
      val reach = TestTypes.swinging.reach
      assert(reach > 2 * radius)
      val camera = Camera(at(0, 0, 0).pose, fovY = 1, aspect = 1)
      val bottom = camera.volume(camera.eye).planes.toArray.minBy(plane => Math.abs(plane.y + Math.cos(0.5)))

      def stood(model: SceneModel, places: ArraySeq[Pga3dPoint]): Range = {
        val first = tables.objects.slots.end
        for (center <- places) {
          stand(tables, model, at(center.x - scale * ball.center.x, center.y - scale * ball.center.y, center.z - scale * ball.center.z, scale))
        }
        first until first + places.size
      }

      def beyond(metres: Double): ArraySeq[Pga3dPoint] = ArraySeq(Pga3dPoint(0, 0, 20) - Pga3dVector(bottom.x, bottom.y, bottom.z) *
        (metres + (Pga3dPoint(0, 0, 20) v bottom)))

      val ahead = ArraySeq.tabulate(400)(i => Pga3dPoint(0, 0, 1 + 0.25 * i))
      val (stillAhead, movingAhead) = (stood(still, ahead), stood(moving, ahead))
      val seen = ArraySeq(still -> 0.99 * radius, moving -> 0.99 * (radius + reach)).flatMap((model, metres) => stood(model, beyond(metres)))
      val unseen = ArraySeq(still -> 1.01 * radius, moving -> 1.01 * (radius + reach)).flatMap((model, metres) => stood(model, beyond(metres)))
      val found = culled(culler, Viewpoint(camera.eye, ArraySeq(ViewGroup(camera, 0, 0, 800, 800))))
      requireRight(tables, found)

      def versions(slots: Range): ArraySeq[(Int, Int)] = {
        val first = tables.objects.partAt(slots.head).nn.mesh.firstVersion
        slots.map(slot => (found.chosen(slot).version - first, found.chosen(slot).eighths)).to(ArraySeq)
      }

      assert(versions(stillAhead) == versions(movingAhead) && versions(stillAhead).distinct.size > 8)
      assert(seen.forall(objectsDrawn(found)) && !unseen.exists(objectsDrawn(found)))
    }
  }

  deviceTest("the switch to the next version goes by eighths, and a picture of fewer samples rounds them") {
    withCuller { (tables, culler) =>
      val model = tables.load(Model(TestParts.mesh(new Random(4), "ball", lods = 2), Material("plain")))
      val mesh = model.model.root.parts.head.mesh
      val viewpoint = Viewpoint(Pga3dPoint(0, 0, 0), ArraySeq(ViewGroup(Camera(at(0, 0, 0).pose, fovY = 1, aspect = 1.6), 0, 0, 1280, 800)))
      val first = mesh.lods(1).error / (viewpoint.pixelAngle * lods.pixels)
      val shares = ArraySeq(-0.1, 0.05) ++ ArraySeq.tabulate(7)(i => (i + 1.5) / 8) :+ 1.1
      for (share <- shares) {
        val distance = first * (1 + lods.band * share) + mesh.sphere.r
        stand(tables, model, at(-mesh.sphere.center.x, -mesh.sphere.center.y, distance - mesh.sphere.center.z))
      }
      val inEighths = ArraySeq(0, 0, 1, 2, 3, 4, 5, 6, 7, 8)
      for ((samples, expected) <- ArraySeq(
        1 -> ArraySeq(0, 0, 0, 0, 0, 8, 8, 8, 8, 8),
        2 -> ArraySeq(0, 0, 0, 4, 4, 4, 4, 8, 8, 8),
        4 -> ArraySeq(0, 0, 2, 2, 4, 4, 6, 6, 8, 8),
        8 -> inEighths)) {
        val found = culled(culler, viewpoint, samples)
        requireRight(tables, found)
        val firstVersion = tables.objects.partAt(0).nn.mesh.firstVersion
        assert(found.chosen.map(chosen => (chosen.version - firstVersion) * 8 + chosen.eighths) == inEighths)
        val shown = found.rows.flatMap { row =>
          for (command <- row.shown(hasCount) if (command.firstInstance >>> 26) == 0; i <- 0 until command.instanceCount) yield {
            val drawn = found.drawn(command.firstInstance + i)
            val isSecond = command.firstIndex == tables.objects.partAt(0).nn.mesh.firstIndex + mesh.lods(1).firstIndex
            DrawnObject.objectNumber.of(drawn.bits) -> ((if (isSecond) 8 else 0) + DrawnObject.eighths.of(drawn.bits))
          }
        }
        assert(shown.sortBy(_._1).map(_._2) == expected, s"$samples samples")
      }
    }
  }

  deviceTest("two eyes share a list: what either sees is in it once") {
    withCuller { (tables, culler) =>
      val random = new Random(5)
      fill(random, tables, Pga3dPoint(0, 0, 0), count = 5000)
      val eyes = ArraySeq(-0.4, 0.4).map(angle => Camera(TestParts.motor(random), fovY = 1.0 + angle, aspect = 1))
      val viewpoint = Viewpoint(eyes(0).eye, ArraySeq(ViewGroup(eyes, x = 0, y = 0, width = 1000, height = 1000)))
      val found = culled(culler, viewpoint)
      requireRight(tables, found)
      val ofEach = eyes.map(eye => objectsDrawn(culled(culler, viewpoint.copy(groups = ArraySeq(ViewGroup(eye, 0, 0, 1000, 1000))))))
      assert(objectsDrawn(found) == ofEach(0) ++ ofEach(1) && ofEach(0) != ofEach(1))
    }
  }

  deviceTest("two objects are drawn in one order whatever else is seen") {
    withCuller { (tables, culler) =>
      val random = new Random(6)
      fill(random, tables, Pga3dPoint(0, 0, 0), count = 3000)
      val viewpoint = cockpit(random, Pga3dPoint(0, 0, 0), displays = 1)
      val orders = ArraySeq.fill(8) {
        val straight = Camera(at(0, 0, 0).pose, fovY = random.between(0.5, 2.5), aspect = 2)
        val turned = straight.copy(eye = viewpoint.position, forward = TestCameras.vector(random, 1))
        // the finest pixel stays, and with it the versions
        val width = (turned.window.width / viewpoint.pixelAngle).toInt
        val found = culled(culler, Viewpoint(viewpoint.position, ArraySeq(ViewGroup(turned, 0, 0, width, 1))))
        found.drawnIn(0, hasCount)
      }
      var common = 0
      for (one <- orders; other <- orders) {
        val both = one.toSet.intersect(other.toSet)
        common += both.size
        assert(one.filter(both) == other.filter(both))
      }
      assert(common > 1000)
    }
  }
}


class SceneCullerWithoutCountSuite extends SceneCullerSuite, WithoutDrawCount
