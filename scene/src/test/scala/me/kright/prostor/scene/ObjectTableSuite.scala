package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.GpuPlaces.*
import me.kright.prostor.model.*
import me.kright.prostor.scene.gpu.{ObjectBounds, ObjectPlace, SceneTables}
import me.kright.prostor.scene.TestParts.{motor, placement, placements, standing, tree, withDescendants}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.GpuArray

import java.lang.foreign.ValueLayout
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer
import scala.util.Random

class ObjectTableSuite extends SceneTablesSuite {
  private given CanEqual[SceneNode, SceneNode] = CanEqual.derived

  private def at(x: Double): FlatArray[Placement] = FlatArray.from(ArraySeq(Placement(Pga3dTranslator.addVector(Pga3dVector(x, 0, 0)).toMotor)))

  private def node(name: String, parts: MeshPart*): Node = Node(name, Placement.id, parts.to(ArraySeq), ArraySeq.empty)

  private def model(nodes: Node*): Model = new Model(Node("root", Placement.id, ArraySeq.empty, nodes.to(ArraySeq)), notes = ArraySeq.empty)

  private def slotsOf(part: ScenePart): Range = part.firstSlot until part.firstSlot + part.node.objectCount

  private def partsOf(root: SceneNode): Seq[ScenePart] = withDescendants(root).flatMap(_.parts)

  /** each object of `alive` where its poses put it, by the CPU and by the GPU, and all other slots empty */
  private def requireObjects(tables: SceneTables, alive: Iterable[SceneNode], what: String)(using VulkanDevice): Unit = {
    update(tables)
    val objects = tables.objects
    val end = objects.slots.end
    if (end == 0) return
    val bounds = records(objects.bounds, 0, end)
    val places = records(objects.places, 0, end)
    val extras = records(objects.extras, 0, end)
    val taken = mutable.HashSet[Int]()
    val counts = mutable.HashMap[Int, Int]()
    val roots = mutable.HashMap[Int, (SceneNode, Int)]()

    for (root <- alive; part <- partsOf(root) if part.isPlaced; (slot, i) <- slotsOf(part).zipWithIndex) {
      val where = s"$what: ${part.node}, object $i"
      assert(taken.add(slot) && (objects.partAt(slot) eq part), where)
      val place = standing(part.node, i)
      val origin = place.pose.origin
      assert(places(slot) == rounded(ObjectPlace(origin.wholeMetres, part.material.number, origin.insideMetre, place.scale.toFloat, place.pose.bulk)), where)

      val center = place(part.mesh.mesh.sphere.center)
      val radius = place.scale * part.mesh.mesh.sphere.r
      val sphere = objects.sphere(slot)
      assert(sphere.center == center && sphere.r == radius, where)
      val found = bounds(slot)
      assert(found.metres == center.wholeMetres && found.radius == radius.toFloat && found.inside == rounded(center.insideMetre), where)
      assert(ObjectBounds.firstVersion.of(found.chain) == part.mesh.firstVersion && ObjectBounds.seenIn.of(found.chain) == (ViewKind.all & ~ViewKind.MovingShadow.bit), where)
      val bucket = ObjectBounds.bucket.of(found.chain)
      assert(bucket == objects.buckets.numberOf(DrawBucket.of(part.mesh, part.material), part.material.materialType.reach), where)
      counts(bucket) = counts.getOrElse(bucket, 0) + 1

      assert(extras(slot).emission == 1f && extras(slot).colors == part.mesh.colorShift, where)
      val stand = (root, i / (part.node.objectCount / root.standCount))
      assert(roots.getOrElseUpdate(extras(slot).group, stand) == stand, where)
    }
    assert(roots.values.toSet.size == roots.size, s"$what: one number for each stand of each tree")
    assert(taken.size == objects.slots.taken, what)
    for (slot <- 0 until end if !taken(slot)) assert(bounds(slot) == ObjectBounds.none && objects.partAt(slot) == null, s"$what: slot $slot")
    for (bucket <- 1 to objects.buckets.size) assert(objects.buckets.objectCount(bucket) == counts.getOrElse(bucket, 0), s"$what: bucket $bucket")
  }

  private def rounded(vector: Pga3dVector): Pga3dVector = Pga3dVector(vector.x.toFloat, vector.y.toFloat, vector.z.toFloat)

  private def rounded(place: ObjectPlace): ObjectPlace = {
    val rotor = place.rotor
    place.copy(inside = rounded(place.inside), rotor = rotor.copy(rotor.s.toFloat, rotor.xy.toFloat, rotor.xz.toFloat, rotor.yz.toFloat))
  }

  deviceTest("random trees added, moved, removed, their materials changed, lists given up: each object stands where its poses put it, other slots are empty") {
    for (seed <- 0 until 6) withTables { tables =>
      val random = new Random(seed)
      val meshes = ArraySeq.tabulate(5)(i => TestParts.mesh(random, s"$i", vertexCount = if (i == 4) 65_600 else 30, isColored = i % 2 == 0))
      val materials = ArraySeq(Material("plain"), Material("leaves", MaterialState.CutOut(0.5)), Material("two sides", doubleSided = true))

      def part(): MeshPart = {
        MeshPart(meshes(random.nextInt(5)), materials(random.nextInt(3)), if (random.nextInt(4) == 0) MeshUse.Collision else MeshUse.Drawn)
      }

      val models = ArraySeq.tabulate(3)(i => tables.load(new Model(tree(random, s"model$i", depth = 3)(ArraySeq.fill(random.nextInt(3))(part())), ArraySeq.empty)))
      val alive = ArrayBuffer[SceneNode]()
      val moves = tables.objects.moves
      for (round <- 0 until 25) {
        for (_ <- 0 until random.nextInt(4)) random.nextInt(5) match {
          case 0 | 1 => alive += tables.objects.add(models(random.nextInt(3)), placements(random, if (random.nextBoolean()) 1 else random.between(2, 40)))
          case 2 if alive.nonEmpty =>
            val root = alive(random.nextInt(alive.size))
            if (random.nextBoolean()) alive -= root
            tables.objects.remove(if (alive.contains(root)) withDescendants(root)(random.nextInt(withDescendants(root).size)) else root)
          case 3 =>
            val entry = models(random.nextInt(3)).materials.find(_.value.name == "two sides")
            for (material <- entry) {
              tables.materials.change(material, material.value.copy(doubleSided = random.nextBoolean()))
              tables.objects.rebucket(material)
            }
          case _ =>
        }
        for (root <- alive; node <- withDescendants(root) if random.nextInt(5) == 0) {
          if (node.parent != null || root.standCount == 1) moves.move(node, placement(random))
          else moves.move(root, random.nextInt(root.standCount), motor(random))
        }
        if (random.nextInt(3) == 0) device.queue.record("test/unwanted")(tables.update(_)).close()
        else requireObjects(tables, alive, s"seed $seed, round $round")
      }
      requireObjects(tables, alive, s"seed $seed, at last")
      assert(alive.exists(root => partsOf(root).exists(_.isPlaced)))
      models.foreach(_.close())
      requireObjects(tables, Seq.empty, s"seed $seed, closed")
    }
  }

  deviceTest("the slots of a forest go mesh by mesh, and bucket by bucket before that") {
    withTables { tables =>
      val random = new Random(1)
      val meshes = ArraySeq.tabulate(3)(i => TestParts.mesh(random, s"$i"))
      val (plain, leaves) = (Material("plain"), Material("leaves", MaterialState.CutOut(0.5)))
      val forest = tables.objects.add(
        tables.load(model(
          node("a", MeshPart(meshes(0), plain), MeshPart(meshes(1), leaves), MeshPart(meshes(2), plain)),
          node("b", MeshPart(meshes(1), leaves), MeshPart(meshes(0), plain), MeshPart(meshes(0), leaves)))),
        placements(random, 100))
      update(tables)
      val chains = records(tables.objects.bounds, 0, 600).map(_.chain)
      val runs = 1 + (1 until 600).count(i => chains(i) != chains(i - 1))
      assert(runs == 4 && chains.distinct.size == 4)
      val buckets = chains.map(ObjectBounds.bucket.of)
      assert(buckets == buckets.sorted && buckets.distinct.size == 2)
      requireObjects(tables, Seq(forest), "forest")
    }
  }

  deviceTest("removed and moved while a list in flight reads: that list finds what was there, the next one does not") {
    withScope { scope =>
      val tables = scope(new SceneTables(glsl, small))
      val random = new Random(1)
      val box = tables.load(Model(TestParts.mesh(random, "box"), Material("plain")))
      val (leaving, staying) = (tables.objects.add(box, at(1.25)), tables.objects.add(box, at(2.25)))
      val readbacks = Seq.fill(2)(scope(new VulkanReadback("test/bounds", 64)))
      def reading(list: VulkanCommandList, to: VulkanReadback): Unit = {
        tables.update(list)
        list.read(tables.objects.bounds.complete(list).slice(0, 2), to)
      }

      device.queue.flush().await()
      scope(new VulkanTestGate).holding {
        device.queue.run("test/early")(reading(_, readbacks(0)))
        tables.objects.remove(leaving)
        tables.objects.moves.move(staying, Pga3dTranslator.addVector(Pga3dVector(100, 0, 0)).toMotor)
        device.queue.run("test/late")(reading(_, readbacks(1)))
      }
      val found = readbacks.map { readback =>
        val bounds = GpuArray[ObjectBounds](aligned(java.lang.foreign.MemorySegment.ofArray(readback.await().toArray(ValueLayout.JAVA_BYTE))))
        Seq(bounds(0), bounds(1))
      }
      val center = box.model.root.parts.head.mesh.sphere.center.x
      assert(found(0).map(_.chain) == Seq.fill(2)(ObjectBounds.shadowOf(staying.parts.head.chain, isMoving = false)))
      assert(found(0).map(_.metres.x) == Seq(Math.floor(1.25 + center).toInt, Math.floor(2.25 + center).toInt))
      assert(found(1).head == ObjectBounds.none && found(1)(1).metres.x == Math.floor(100 + center).toInt)
    }
  }

  deviceTest("a slot of a removed object is given to the next one in the same frame; a node removed twice is removed once") {
    withTables { tables =>
      val box = tables.load(Model(TestParts.mesh(new Random(1), "box"), Material("plain")))
      val (first, second) = (tables.objects.add(box, at(1)), tables.objects.add(box, at(2)))
      update(tables)
      tables.objects.remove(first)
      val third = tables.objects.add(box, at(3))
      assert(third.parts.head.firstSlot == 0)
      tables.objects.remove(first)
      tables.objects.moves.move(first, Pga3dMotor.id)
      requireObjects(tables, Seq(second, third), "after")
    }
  }

  deviceTest("more buckets than a record has bits for are refused by name") {
    withTables { tables =>
      val box = tables.load(Model(TestParts.mesh(new Random(1), "box"), Material("plain")))
      tables.objects.add(box, at(1))
      for (i <- 0 until 254) tables.objects.buckets.numberOf(DrawBucket(s"type $i", MaterialCoverage.Opaque, doubleSided = false, wideIndices = false), reach = 0)
      val refused = intercept[IllegalStateException] {
        tables.objects.buckets.numberOf(DrawBucket("the last", MaterialCoverage.Blended, doubleSided = false, wideIndices = false), reach = 0)
      }
      assert(refused.getMessage == "no number for the last, Blended, one-sided: a scene has 255 buckets at most, 8 for each type of materials and 4 for each layer of its markings")
      tables.objects.add(box, at(2))
    }
  }

  deviceTest("a forest that comes in pieces finds the room that was reserved for it, with what stood before in its place") {
    withTables { tables =>
      val tree = tables.load(model(node("tree", MeshPart(TestParts.mesh(new Random(1), "tree"), Material("plain")))))
      val objects = tables.objects
      val before = objects.add(tree, at(3))
      objects.reserve(50_000)
      val rooms = Seq(objects.bounds, objects.places, objects.extras).map(_.count)
      assert(rooms.min >= 50_001 && objects.room >= 50_001)
      val pieces = for (i <- 0 until 50) yield objects.add(tree, placements(new Random(i), 1000))
      assert(Seq(objects.bounds, objects.places, objects.extras).map(_.count) == rooms)
      requireObjects(tables, before +: pieces, "after the forest")
    }
  }
}
