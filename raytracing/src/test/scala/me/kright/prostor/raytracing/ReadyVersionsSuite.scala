package me.kright.prostor.raytracing

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{Material, Model, Placement}
import me.kright.prostor.scene.*
import me.kright.prostor.scene.TestScenes.at
import me.kright.prostor.scene.cull.ChosenVersion
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.vulkan.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** What is drawn is what rays meet, in each frame and not only when all is built. */
class ReadyVersionsSuite extends FollowedSceneSuite {
  private val paint = Material("paint", roughness = 0.1)

  private def from(place: Pga3dPoint): Viewpoint = looking(place, width = 640, height = 400)

  private def withArena(body: Arena ?=> Unit): Unit = body(using Arena.ofAuto())

  /** a street of cars along z, each of 8 meshes of its own */
  private def street(scene: Scene, cars: Int, step: Double): Unit = withArena {
    for (i <- 0 until cars) scene.add(scene.load(TestCars.model(paint, seed = i)), at(3, 0, i * step))
  }

  private def sidesOf(chosen: ChosenVersion): Map[Int, Int] = {
    val whole = chosen.shownWith(1).version
    if (whole == 0) Map.empty
    else if (!chosen.isBetweenVersions) Map(whole -> 0xff)
    else Map(chosen.version -> (2 | (if (whole == chosen.version) 1 else 0)), chosen.next -> (4 | (if (whole == chosen.next) 1 else 0)))
  }

  /** Each thing around stands in the structure in the versions it is drawn in, on the sides that see them, and in no other.
   *
   * @param metres  of the rays
   * @param waiting the root of what no view shows
   * @return what is drawn of each object, and how many of these versions are not there, -1 while there are no rays */
  private def seenBy(followed: FollowedScene, viewpoint: Viewpoint, metres: Double = 300, waiting: SceneNode | Null = null): (drawn: Seq[ChosenVersion], missing: Int) = {
    val (drawn, stands) = followed.standing(viewpoint)
    if (stands == null) return (drawn, -1)
    var missing = 0
    val objects = followed.scene.tables.objects
    for (slot <- followed.slots(drawn.size) if !(objects.partAt(slot).nn.node.root eq waiting)) {
      val sphere = objects.sphere(slot)
      val away = (sphere.center - viewpoint.position).norm - sphere.r
      val found = stands.getOrElse(slot, Seq.empty)
      val expected = sidesOf(drawn(slot))
      if (away > metres + 0.01) assert(found.isEmpty, s"$slot at $away m")
      else if (away < metres - 0.01) {
        for ((version, mask) <- found) assert(expected.get(version).contains(mask), s"$slot is drawn as ${drawn(slot)} and stands as $version, seen by $mask")
        assert(found.map(_.version).distinct.size == found.size)
        missing += expected.size - found.size
      }
    }
    (drawn, missing)
  }

  private def missingOf(followed: FollowedScene, viewpoint: Viewpoint, metres: Double = 300): Int = seenBy(followed, viewpoint, metres).missing

  deviceTest("a drive past cars, at any budget: each is met in the versions it is drawn in, and none is missing; the versions do change on the way") {
    for (budget <- Seq(130_000, 1)) withFollowed(new LodByError(pixels = 1, band = 0.3)) { followed =>
      followed.rays.settings = RaySettings(trianglesAFrame = budget)
      street(followed.scene, cars = 6, step = 9)
      val begin = from(Pga3dPoint(0, 0, -30))
      followed.settle(begin)
      var versions = Set.empty[Seq[Int]]
      var switching = 0
      for (i <- 0 until 260) {
        // 30 m/s at 100 frames a second
        val viewpoint = from(Pga3dPoint(0, 0, -30 + 0.3 * i))
        val (drawn, missing) = seenBy(followed, viewpoint)
        assert(missing == 0, s"frame $i")
        versions += drawn.map(_.version)
        switching += drawn.count(_.isBetweenVersions)
      }
      assert(versions.size > 20 && switching > 100)
    }
  }

  deviceTest("until the version that is wanted has its structure a thing stays in the one it is drawn in, or in one that is there and nearer to what is wanted") {
    val lods = new OneVersion(1)
    withFollowed(lods) { followed =>
      val random = new Random(1)
      val node = followed.scene.add(followed.scene.load(Model(TestParts.mesh(random, "soup", 100, triangleCount = 270, lods = 3), paint)), at(0, 0, 4))
      val first = node.parts(0).mesh.firstVersion
      val viewpoint = from(Pga3dPoint(0, 0, 0))
      def drawn(frames: Int): Seq[Int] = Seq.fill(frames) {
        val (drawn, missing) = seenBy(followed, viewpoint)
        assert(missing == 0)
        drawn.head.version - first
      }

      followed.settle(viewpoint)
      for (to <- Seq(2, 0)) {
        lods.wanted = to
        val seen = drawn(frames = 6)
        assert(seen.head == 1 && seen.last == to && seen.distinct.size == 2, seen)
      }
      lods.wanted = 1
      assert(drawn(frames = 1) == Seq(1), "it is there from before")
    }
  }

  deviceTest("rays that begin, for the first time or after a while, show the sky until all is there, and nothing waits for them meanwhile") {
    val lods = new OneVersion(0)
    withFollowed(lods) { followed =>
      followed.rays.settings = RaySettings(trianglesAFrame = 1)
      street(followed.scene, cars = 3, step = 9)
      val viewpoint = from(Pga3dPoint(0, 0, 0))
      def begin(): Int = {
        var frames = 0
        while (missingOf(followed, viewpoint) < 0) {
          assert(followed.rays.pending > 0 && frames < 60)
          frames += 1
        }
        assert(missingOf(followed, viewpoint) == 0 && followed.rays.pending == 0)
        frames
      }

      assert(begin() >= 24, "a structure a frame")
      followed.rays.settings = RaySettings(perPixel = 0)
      followed.frame(viewpoint)
      followed.rays.settings = RaySettings(trianglesAFrame = 1)
      assert(begin() == 0, "what was there a moment ago is there")
      followed.rays.settings = RaySettings(perPixel = 0)
      lods.wanted = 1
      for (_ <- 0 until 20) followed.frame(viewpoint)
      assert(followed.rays.pending == 0)
      followed.rays.settings = RaySettings(trianglesAFrame = 1)
      assert(followed.standing(viewpoint).drawn.forall(chosen => chosen.isNothing || followed.scene.geometry.meshOf(chosen.version).nn.lodOf(chosen.version) == 1))
      assert(begin() >= 23)
    }
  }

  deviceTest("what comes over the border of `metres` and goes over it again is met in the version it is drawn in, without a frame in which it is missing") {
    withFollowed(new LodByError(pixels = 1, band = 0.3)) { followed =>
      followed.rays.settings = RaySettings(metres = 40)
      street(followed.scene, cars = 1, step = 9)
      followed.settle(from(Pga3dPoint(0, 0, -80)))
      for (i <- (0 to 200) ++ (0 to 200).reverse; z = -80 + 0.3 * i) assert(missingOf(followed, from(Pga3dPoint(0, 0, z)), metres = 40) == 0, z)
    }
  }

  deviceTest("a thing that comes with nothing built is drawn at once, and rays meet it some frames later, in the version it is drawn in") {
    withFollowed(new OneVersion(0)) { followed =>
      val viewpoint = from(Pga3dPoint(0, 0, 0))
      street(followed.scene, cars = 1, step = 9)
      followed.settle(viewpoint)
      withArena(followed.scene.add(followed.scene.load(TestCars.model(paint, seed = 5)), at(-3, 0, 5)))
      val missing = Seq.fill(8) {
        val count = missingOf(followed, viewpoint)
        assert(count == 0 || followed.rays.pending > 0, "`pending` says so from the first frame on")
        count
      }
      assert(missing.head == 8 && missing.last == 0, missing)
      assert(followed.rays.pending == 0)
    }
  }

  deviceTest("a thing that waits is seen by nobody until all of it is there, and from then on in the versions that were wanted") {
    withFollowed(new OneVersion(1)) { followed =>
      val viewpoint = from(Pga3dPoint(0, 0, 0))
      val scene = followed.scene
      val root = scene.add(Placement.id)
      street(scene, cars = 1, step = 9)
      followed.settle(viewpoint)
      withArena {
        followed.rays.settings = RaySettings(trianglesAFrame = 1)
        val node = scene.addWaiting(scene.load(TestCars.model(paint, seed = 5)), at(-3, 0, 5), under = root)
        var frames = 0
        while (!scene.letStand(node)) {
          assert(seenBy(followed, viewpoint, waiting = root).missing == 0 && followed.rays.things == 8 && frames < 60)
          frames += 1
          // what waits is asked for anew when any mesh comes
          if (frames == 5) scene.load(TestCars.model(paint, seed = 6))
        }
        assert(frames >= 8, "a structure a frame")
        assert(missingOf(followed, viewpoint) == 0)
        for (_ <- 0 until 4) followed.frame(viewpoint)
        assert(followed.rays.things == 16)
      }
    }
  }

  deviceTest("nothing waits for ever: not where no frame is drawn, not far from the rays, not where they are switched off, and not where there are none") {
    withFollowed(new OneVersion(1)) { followed =>
      val viewpoint = from(Pga3dPoint(0, 0, 0))
      val scene = followed.scene
      val root = scene.add(Placement.id)
      withArena {
        def comes(z: Double, seed: Int): SceneNode = scene.addWaiting(scene.load(TestCars.model(paint, seed)), at(0, 0, z), under = root)
        assert(scene.letStand(comes(z = 5, seed = 1)), "rays have not begun")
        followed.settle(viewpoint)
        val near = comes(z = 6, seed = 2)
        assert(!scene.letStand(near) && scene.letStand(near))
        val far = comes(z = 2000, seed = 3)
        var frames = 0
        while (!scene.letStand(far) && frames < 9) {
          followed.frame(viewpoint)
          frames += 1
        }
        assert(frames > 0 && frames < 5)
        followed.rays.settings = RaySettings(perPixel = 0)
        followed.frame(viewpoint)
        assert(scene.letStand(comes(z = 7, seed = 4)))
        followed.rays.close()
        assert(scene.letStand(comes(z = 8, seed = 5)))
      }
    }
  }
}
