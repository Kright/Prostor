package me.kright.prostor.raytracing

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.{TestCameras, Viewpoint}
import me.kright.prostor.model.{Material, MaterialState, Model, Placement}
import me.kright.prostor.scene.*
import me.kright.prostor.scene.TestScenes.at
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq
import scala.util.Random

class SceneRaysSuite extends FollowedSceneSuite {
  /** far from zero, where floats of the world would be a centimetre off */
  private val middle = Pga3dPoint(100_000, 50, -70_000)

  private def from(place: Pga3dPoint): Viewpoint = looking(place, width = 640, height = 400)

  private def places(random: Random, count: Int, within: Double, around: Pga3dPoint = middle): FlatArray[Placement] = FlatArray.from(ArraySeq.fill(count) {
    val place = Pga3dTranslator.addVector(around.toVectorUnsafe + TestCameras.vector(random, within))
    Placement(place.geometric(TestCameras.rotor(random)), scale = random.between(0.5, 2.0))
  })

  deviceTest("rays meet all things around the viewpoint where they are, those behind it too, in the versions of the displays, near ones and far ones") {
    withFollowed(new LodByError(pixels = 40, band = 0.5)) { followed =>
      val random = new Random(1)
      val scene = followed.scene
      for (model <- TestScenes.models(random, scene.tables)) scene.add(model, places(random, 12, within = 40))
      val viewpoint = from(middle)
      followed.settle(viewpoint)
      val along = around(random, 1500)
      assert(requireRight(followed, viewpoint, along) > 300)
      assert(requireRight(followed, viewpoint, along.filter(_.z < -0.3)) > 50)
      val (_, shown) = followed.met(viewpoint, along)
      assert(shown.map(followed.scene.tables.geometry.meshOf(_)).distinct.size >= 4 && shown.distinct.size >= 6)

      def gather(z: Double): Unit = for ((root, i) <- scene.roots.zipWithIndex) scene.move(root, 0, at(middle.x + 0.7 * i, middle.y, middle.z + z))
      gather(z = 6)
      followed.settle(viewpoint)
      gather(z = 5.8)
      assert(requireRight(followed, viewpoint, along) > 300, "what has moved is met where it is in the same frame")
      val aside = from(middle + Pga3dVector(3, 1, -4))
      followed.settle(aside)
      requireRight(followed, aside, along)
      ()
    }
  }

  deviceTest("meshes in pieces are met as they stand, all of them, while the displays leave pieces out") {
    withFollowed(new LodByError(pixels = 40, band = 0), hasMeshlets = true) { followed =>
      val random = new Random(1)
      val rock = Material("rock")
      for (mesh <- Seq(SwitchShapes.lumps(rings = 24), TestShapes.sphere(rings = 24))) followed.scene.add(followed.scene.load(TestMeshlets.imported(mesh, rock)), places(random, 12, within = 8))
      assert(followed.scene.cullsMeshlets)
      val viewpoint = from(middle)
      followed.settle(viewpoint)
      assert(requireRight(followed, viewpoint, around(random, 1000)) > 100)
    }
  }

  deviceTest("more things than before are all met after three frames, and the rest meanwhile is right") {
    withFollowed(new OneVersion(0)) { followed =>
      val random = new Random(1)
      val scene = followed.scene
      val model = scene.load(Model(TestShapes.sphere(rings = 3), Material("plain")))
      scene.add(model, places(random, 20, within = 30))
      val viewpoint = from(middle)
      followed.settle(viewpoint)
      assert(followed.rays.things == 20)
      val added = scene.add(model, places(random, 4000, within = 100))
      for (_ <- 0 until 3) followed.frame(viewpoint)
      assert(requireRight(followed, viewpoint, around(random, 300)) > 50)
      assert(followed.rays.things == 4020)
      scene.remove(added)
      for (_ <- 0 until 3) followed.frame(viewpoint)
      assert(followed.rays.things == 20)
      requireRight(followed, viewpoint, around(random, 300))
      ()
    }
  }

  deviceTest("two viewpoints of one list and of two have structures of their own") {
    withFollowed(new LodByError(pixels = 40, band = 0)) { followed =>
      val random = new Random(1)
      val scene = followed.scene
      val viewpoints = Seq(from(middle), from(middle + Pga3dVector(400, 0, 0)))
      for (model <- TestScenes.models(random, scene.tables); viewpoint <- viewpoints) scene.add(model, places(random, 5, within = 20, around = viewpoint.position))
      for (_ <- 0 until 10; viewpoint <- viewpoints) followed.settle(viewpoint)
      val along = around(random, 500)
      val alone = viewpoints.map(followed.met(_, along).met)
      assert(alone(0) != alone(1) && alone.forall(_.count(_.metres > 0) > 50))

      var ofOne = Seq.empty[FollowedReadback]
      device.queue.run("test/one list") { list =>
        val followedBy = viewpoints.map { viewpoint =>
          val seen = scene.select(list, viewpoint)
          (seen, followed.rays.follow(list, seen))
        }
        assert(followedBy(0)._2 != followedBy(1)._2)
        ofOne = followedBy.map((seen, through) => followed.trace(list, seen, through, along))
      }
      assert(ofOne.map(_.await().met) == alone)

      val lists = viewpoints.map { viewpoint =>
        var readback: FollowedReadback | Null = null
        val list = device.queue.record("test/two lists") { list =>
          val seen = scene.select(list, viewpoint)
          readback = followed.trace(list, seen, followed.rays.follow(list, seen), along)
        }
        (list, readback.nn)
      }
      lists.foreach((list, _) => device.queue.submit(list))
      assert(lists.map((_, readback) => readback.await().met) == alone)
    }
  }

  deviceTest("rays do not meet what is farther than `metres`, markings, what is hidden from them, and glass if they are told so") {
    withFollowed(new OneVersion(0)) { followed =>
      val scene = followed.scene
      def stand(material: Material, x: Double): SceneNode =
        scene.add(scene.load(Model(TestShapes.sphere(rings = 4), material)), at(middle.x + x, middle.y, middle.z))

      val solid = stand(Material("solid"), x = 30)
      val hidden = stand(Material("hidden"), x = 20)
      stand(Material("marking", MaterialState.Marking()), x = 15)
      stand(Material("glass", transmission = 1), x = 10)
      val viewpoint = from(middle)
      def met(): MetThing = {
        followed.settle(viewpoint)
        followed.met(viewpoint, Seq(Pga3dVector(1, 0.01, 0.02).normalizedByNorm)).met.head
      }
      def requireAt(metres: Double, isGlass: Boolean = false): Unit = {
        val found = met()
        assert(Math.abs(found.metres - metres) < 0.4 && found.isGlass == (if (isGlass) 1 else 0), s"$found")
      }

      requireAt(9, isGlass = true)
      followed.rays.settings = RaySettings(hasGlass = false)
      requireAt(19)
      scene.seenIn(hidden, ViewKind.Display, ViewKind.Shadow)
      requireAt(29)
      followed.rays.settings = RaySettings(hasGlass = false, metres = 28)
      assert(met().metres == -1)
      followed.rays.settings = RaySettings(hasGlass = false, metres = 29.5)
      requireAt(29)
      scene.lod(solid, NodeLod(end = 28))
      assert(met().metres == -1, "past its end")
      scene.lod(solid, NodeLod(end = 40))
      requireAt(29)
    }
  }

  deviceTest("until its version is built a thing is met in a coarser one, else in a finer one") {
    val lods = new OneVersion(1)
    withFollowed(lods) { followed =>
      val random = new Random(1)
      val node = followed.scene.add(followed.scene.load(Model(TestParts.mesh(random, "soup", 100, triangleCount = 270, lods = 3), Material("plain"))),
        at(middle.x, middle.y, middle.z + 4))
      val first = node.parts(0).mesh.firstVersion
      val viewpoint = from(middle)
      def versions(): Set[Int] = followed.met(viewpoint, around(random, 300)).met.filter(_.metres > 0).map(_.version - first).toSet

      assert(versions() == Set.empty)
      followed.settle(viewpoint)
      assert(versions() == Set(1))
      lods.wanted = 2
      assert(versions() == Set(1))
      followed.settle(viewpoint)
      assert(versions() == Set(2))
      lods.wanted = 0
      assert(versions() == Set(1))
      followed.settle(viewpoint)
      assert(versions() == Set(0))
    }
  }

  deviceTest("what no ray could meet for 600 calls is freed, what is around stays, and it is there again when somebody comes back") {
    withFollowed(new OneVersion(0)) { followed =>
      val random = new Random(1)
      val scene = followed.scene
      for (x <- Seq(0, 1000); i <- 0 until 10) {
        scene.add(scene.load(Model(TestParts.mesh(random, s"soup $i", 100, triangleCount = 270, lods = 1), Material("plain"))), at(middle.x + x, middle.y, middle.z + i))
      }
      val (here, there) = (from(middle), from(middle + Pga3dVector(1000, 0, 0)))
      def count: Int = device.lifetimes.live.count {
        case structure: VulkanStructure => structure.kind == VulkanStructureKind.Triangles
        case _ => false
      }

      followed.settle(here)
      assert(count == 10)
      followed.settle(there)
      assert(count == 20)
      for (_ <- 0 until 500) followed.frame(there)
      assert(count == 20)
      for (_ <- 0 until 260) followed.frame(there)
      assert(count == 10)
      requireRight(followed, there, around(random, 200))
      followed.settle(here)
      assert(count == 20)
      requireRight(followed, here, around(random, 200))
      ()
    }
  }

  deviceTest("a list that is given up, the first one too, leaves the next ones right") {
    withFollowed(new OneVersion(0)) { followed =>
      val random = new Random(1)
      val scene = followed.scene
      val viewpoint = from(middle)
      def giveUp(): Unit = intercept[IllegalStateException](device.queue.run("test/given up") { list =>
        followed.rays.follow(list, scene.select(list, viewpoint))
        throw new IllegalStateException("nobody wants it")
      })

      for (model <- TestScenes.models(random, scene.tables)) scene.add(model, places(random, 5, within = 20))
      for (_ <- 0 until 12) {
        giveUp()
        followed.frame(viewpoint)
      }
      followed.settle(viewpoint)
      assert(requireRight(followed, viewpoint, around(random, 500)) > 50)
    }
  }

  deviceTest("what a frame builds and copies does not depend on how soon the GPU is done: it hears of frames that were waited for") {
    withFollowed(new OneVersion(0)) { followed =>
      val random = new Random(1)
      val scene = followed.scene
      val viewpoint = from(middle)
      for (model <- TestScenes.models(random, scene.tables)) scene.add(model, places(random, 5, within = 20))

      def frameOnFastCard(): VulkanTicket = {
        val ticket = device.queue.run("test/frame")(list => followed.rays.follow(list, scene.select(list, viewpoint)))
        while (!ticket.isDone) Thread.onSpinWait()
        ticket
      }
      def structures: Set[Long] = device.lifetimes.live.collect {
        case structure: VulkanStructure if structure.kind == VulkanStructureKind.Triangles => structure.address.bits
      }.toSet

      val first = frameOnFastCard()
      for (_ <- 0 until 3) frameOnFastCard()
      assert(structures.isEmpty)
      first.await()
      val second = frameOnFastCard()
      val built = structures
      assert(built.nonEmpty)
      for (_ <- 0 until 3) frameOnFastCard()
      assert(structures == built)
      second.await()
      frameOnFastCard()
      val isCopied = !built.subsetOf(structures)
      followed.settle(viewpoint)
      assert(isCopied || built.subsetOf(structures), "llvmpipe has no smaller copies")
    }
  }

  deviceTest("a scene without things has no rays, and a selection of another list is refused") {
    withFollowed(new OneVersion(0)) { followed =>
      val scene = followed.scene
      val viewpoint = from(middle)
      device.queue.run("test/empty")(list => assert(followed.rays.follow(list, scene.select(list, viewpoint)).bits == 0))
      scene.add(scene.load(Model(TestShapes.wall(1), Material("plain"))), at(0, 0, 0))
      var old: SceneSelection | Null = null
      device.queue.run("test/first")(list => old = scene.select(list, viewpoint))
      val refused = intercept[IllegalStateException](device.queue.run("test/second")(followed.rays.follow(_, old.nn)))
      assert(refused.getMessage == "the list \"test/second\" follows a selection of another list, or of one that is submitted or given up")
    }
  }
}
