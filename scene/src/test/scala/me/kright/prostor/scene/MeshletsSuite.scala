package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.*
import me.kright.gametools.pga3d.geom.Pga3dViewWindow
import me.kright.prostor.view.*
import me.kright.prostor.importer.{ImportSettings, ModelImport}
import me.kright.prostor.model.*
import me.kright.prostor.scene.cull.MeshletBatch
import me.kright.prostor.scene.TestScenes.at
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*
import scala.util.{Random, Using}

/** [[Scene.cullsMeshlets]]: nothing of it is seen but the time of a frame. */
class MeshletsSuite extends MazeFlights {
  private val zero = Pga3dPoint(0, 0, 0)
  private val finest = new OneVersion(0)

  private def withCut[T](lods: LodRule[?] = finest, types: ArraySeq[MaterialType[?]] = ArraySeq.empty, room: SceneSizes | SceneLimits = small, hasMeshlets: Boolean = true, least: Int = TestMeshlets.least)
                        (body: Scene => T)(using VulkanDevice): T = {
    withScope { scope =>
      val scene = scope(new Scene(glsl, daylight, HdrPicture.formats(), lods, types, room, leastMeshlets = least, hasMeshlets = hasMeshlets))
      body(scene)
    }
  }

  private def cut(mesh: Mesh, triangles: Int, material: Material): Model =
    TestMeshlets.cut(ModelImport.prepare(Model(mesh, material), _.run(), ImportSettings(compress = false)), triangles)

  private def commandsOf(culled: Culled): ArraySeq[ArraySeq[DrawIndexed]] = culled.rows.map(row => row.commands.take(row.length))

  /** two frames each: whole, by pieces, and both once more without what is behind other things */
  private def requireSame(scene: Scene, viewpoint: Viewpoint, samples: Int, what: String)(using VulkanDevice): (whole: Culled, pieces: Culled, skipping: Culled) = {
    withPicture(viewpoint, samples) { picture =>
      scene.prepare(picture.colorOverDepth.targets)

      def shown(cullsMeshlets: Boolean, skipsCovered: Boolean): Shown = {
        scene.cullsMeshlets = cullsMeshlets
        scene.skipsCovered = skipsCovered
        val first = frameOf(scene, viewpoint, picture)
        val second = frameOf(scene, viewpoint, picture)
        for (eye <- first.pixels.indices) requireEqual(first.pixels(eye), second.pixels(eye), s"$what, two frames, pieces $cullsMeshlets, skips $skipsCovered, eye $eye")
        if (!skipsCovered) assert(commandsOf(first.seen) == commandsOf(second.seen), what)
        second
      }

      val whole = shown(cullsMeshlets = false, skipsCovered = false)
      val others = ArraySeq((true, false), (false, true), (true, true)).map(shown(_, _))
      for (other <- others; eye <- whole.pixels.indices) requireEqual(whole.pixels(eye), other.pixels(eye), s"$what, eye $eye")
      (whole.seen, others(0).seen, others(2).seen)
    }
  }

  /** folds that cover themselves */
  private val coil = {
    val bent = new TestArm(length = 2, bones = 2).coil("coil", radius = 0.6, wire = 0.12, turns = 5)
    new Mesh(bent.name, bent.positions, bent.surface, bent.hasTangents, bent.colors, bent.indices, bent.lods)
  }

  private val materials = for (doubleSided <- ArraySeq(false, true); state <- ArraySeq(MaterialState.Opaque, MaterialState.CutOut(0.5))) yield {
    Material(s"$state $doubleSided", state, doubleSided, baseColor = LinearColor(0.9, 0.4, 0.3), baseColorMap = if (state == MaterialState.Opaque) null else StreetShapes.leaves)
  }

  deviceTest("of a ball the half that is turned away goes, and what is out of view; nothing is lost for an eye anywhere") {
    withCut() { scene =>
      val ball = scene.load(Model(TestMeshlets.cut(TestShapes.sphere(rings = 64), triangles = 32), materials(0)))
      scene.add(ball, at(0, 0, 0))
      val total = 64 * 128 * 2
      val far = requireSame(scene, looking(Pga3dPoint(0, 0, -20), 200, 200, fovY = 0.2), samples = 4, "from afar")
      info(s"from afar ${trianglesOf(far.pieces)} of $total triangles in ${commandsOf(far.pieces).map(_.size).sum} commands")
      assert(trianglesOf(far.whole) == total && (!hasCount || trianglesOf(far.pieces) < total * 0.7 && trianglesOf(far.pieces) > total * 0.5))
      val near = requireSame(scene, looking(Pga3dPoint(0, 0, -1.2), 200, 200), samples = 4, "near")
      info(s"near ${trianglesOf(near.pieces)} of $total triangles")
      assert(trianglesOf(near.pieces) > 0 && (!hasCount || trianglesOf(near.pieces) < total * 0.15))
      val within = requireSame(scene, looking(zero, 100, 100), samples = 1, "from within")
      assert(!hasCount || trianglesOf(within.pieces) < total * 0.3)
    }
  }

  for (samples <- ArraySeq(1, 4)) {
    deviceTest(s"things at random are the same bit for bit with their pieces culled, of any pose, scale and material, $samples samples") {
      val random = new Random(7)
      withCut() { scene =>
        for (material <- materials; (mesh, triangles) <- ArraySeq((TestShapes.sphere(rings = 24), 12), (coil, 64), (TestShapes.wall(2, cells = 12), 7))) {
          scene.add(scene.load(cut(mesh, triangles, material)), FlatArray.from(ArraySeq.fill(30) {
            Placement(TestCameras.pose(random, 6), scale = Math.exp(random.between(-3.0, 1.0)))
          }))
        }
        var (whole, pieces, skipping) = (0L, 0L, 0L)
        for (i <- 0 until 12) {
          val camera = Camera(TestCameras.pose(random, 5), fovY = random.between(0.2, 1.5), aspect = 1.5)
          val seen = requireSame(scene, Viewpoint(camera.eye, ArraySeq(ViewGroup(camera, x = 0, y = 0, width = 330, height = 220))), samples, s"view $i")
          whole += trianglesOf(seen.whole)
          pieces += trianglesOf(seen.pieces)
          skipping += trianglesOf(seen.skipping)
        }
        info(s"of $whole triangles $pieces are drawn, $skipping if nothing is behind other things")
        assert(!hasCount || pieces < whole * 0.8 && (!canSkip(samples) || skipping < pieces * 0.9))
      }
    }
  }

  deviceTest("needles and tiny triangles of an open sheet that is seen from behind, nearly edge-on, are the same bit for bit: the grid of pixels turns some of them over") {
    assume(!isSoftware, "it turns such a triangle over or not by what else is in its draw: two pixels change when triangles go that lie 14 pixels out of view")
    for ((columns, rows, scale, far) <- ArraySeq((4, 400, 1.0, 1.0), (900, 60, 1.0, 1.0), (1500, 2, 1.0, 1.0), (900, 60, 300.0, 5000.0), (4, 400, 0.05, 5000.0))) withCut() { scene =>
      val random = new Random(1)
      val stand = Placement(TestCameras.pose(random, far), scale = scale)
      scene.add(scene.load(Model(TestMeshlets.cut(strip(columns, rows), triangles = 40, isSorted = false), Material("sheet"))), stand)
      var pieces = 0L
      for (angle <- ArraySeq(0.001, 0.002, 0.004, 0.006, 0.02, 0.03, 0.05, 0.3); i <- 0 until 12) {
        val away = Math.exp(random.between(Math.log(1.5), Math.log(60)))
        val (turn, up) = (random.between(-0.3, 0.3), random.between(0.0, 6.0))
        val eye = stand(Pga3dPoint(away * Math.sin(turn) * Math.cos(angle), -away * Math.cos(turn) * Math.cos(angle), away * Math.sin(angle)))
        val center = stand(Pga3dPoint(0, 0, 0))
        val half = 1.1 / away
        val camera = Camera(eye, center - eye, stand(Pga3dPoint(Math.sin(up), 0, Math.cos(up))) - center, Pga3dViewWindow(left = -1.5 * half, right = 1.5 * half, bottom = -half, top = half), near = 0.1 * scale)
        val viewpoint = Viewpoint(eye, ArraySeq(ViewGroup(camera, x = 0, y = 0, width = 600, height = 400)))
        pieces = trianglesOf(requireSame(scene, viewpoint, samples = if (i % 2 == 0) 4 else 1, s"$columns x $rows of scale $scale, $far away, at $angle, view $i").pieces)
      }
      assert(!hasCount || pieces < 2 * columns * rows / 2, "at the largest angle most are left out")
    }
  }

  /** flat, 2 metres long and 0.2 wide, looks along -z */
  private def strip(columns: Int, rows: Int): Mesh = {
    val points = Array.tabulate((columns + 1) * (rows + 1))(i => Pga3dPoint(1 - 2.0 * (i % (columns + 1)) / columns, 0.1 - 0.2 * (i / (columns + 1)) / rows, 0))
    val triangles = Array.tabulate(columns * rows) { cell =>
      val corner = cell / columns * (columns + 1) + cell % columns
      Array(corner, corner + columns + 1, corner + columns + 2, corner, corner + columns + 2, corner + 1)
    }.flatten
    Mesh("strip", FlatArray.from(points), triangles)
  }

  private def requireFlights(samples: Int, eyes: Pga3dMotor => Viewpoint)(using VulkanDevice): Unit = {
    def flown(cullsMeshlets: Boolean, skipsCovered: Boolean): ArraySeq[Shown] = flight(samples, eyes, meshletTriangles = 9) { scene =>
      scene.cullsMeshlets = cullsMeshlets
      scene.skipsCovered = skipsCovered
    }

    val whole = flown(cullsMeshlets = false, skipsCovered = false)
    for (skipsCovered <- ArraySeq(false, true)) {
      val cut = flown(cullsMeshlets = true, skipsCovered)
      for (i <- whole.indices; eye <- whole(i).pixels.indices) requireEqual(whole(i).pixels(eye), cut(i).pixels(eye), s"frame $i, eye $eye, skips $skipsCovered")
      val (all, seen) = (whole.map(frame => trianglesOf(frame.seen)).sum, cut.map(frame => trianglesOf(frame.seen)).sum)
      info(s"of $all triangles are drawn $seen, skips $skipsCovered")
      assert(!hasCount || seen < all * 0.85)
    }
  }

  for (samples <- ArraySeq(1, 4)) {
    deviceTest(s"a flight through a maze of cut, uncut, live, blended and painted things is the same, $samples samples") {
      requireFlights(samples, oneDisplay)
    }

    displaysTest(s"the same on three displays, $samples samples") {
      requireFlights(samples, TestCameras.cockpit(_, width = 333, height = 205))
    }
  }

  displaysTest("the same for two eyes of one group") {
    assume(!isSoftware, "it dies of this scene in two layers, with nothing left out too")
    requireFlights(samples = 4, twoEyes)
  }

  deviceTest("what finds no room is drawn whole, always the same, and one bucket does not take the room of another") {
    assume(hasCount, "nothing goes by pieces, whatever the room")
    val models = materials.take(2).map(cut(TestShapes.sphere(rings = 24), triangles = 12, _))
    val seen = for (room <- ArraySeq(0, 64, 192, 700, 1 << 18)) yield withCut(room = small.copy(meshlets = room)) { scene =>
      for (model <- models) scene.add(scene.load(model), FlatArray.from(ArraySeq.tabulate(20)(i => at(i % 5 - 2.0, i / 5 - 1.5, 8 + 0.3 * i, scale = 0.4))))
      val shown = requireSame(scene, looking(zero, 300, 200), samples = 1, s"room for $room")
      assert(room != 0 || device.lifetimes.live.forall(resource => !resource.label.startsWith("scene/meshlets")))
      (trianglesOf(shown.pieces), trianglesOf(shown.whole))
    }
    info(seen.mkString(" "))
    assert(seen(0)._1 == seen(0)._2 && seen.map(_._1) == seen.map(_._1).sortBy(-_) && seen(4)._1 < seen(3)._1 && seen(3)._1 < seen(0)._1)
  }

  deviceTest("a version that is in the middle of a switch, one that bends and one whose type moves it go whole beside pieces") {
    val arm = new TestArm(length = 2, bones = 4)
    withCut(new LodByError(pixels = 1.5, band = 0.4), ArraySeq(TestTypes.swinging)) { scene =>
      val ball = TestMeshlets.cut(LeveledShapes.ball(), triangles = 8)
      scene.add(scene.load(Model(ball, Material("ball"))), FlatArray.from(ArraySeq.tabulate(200)(i => at(i % 20 - 10.0, i / 20 - 5.0, 10 + 0.7 * i, scale = 0.6))))
      scene.add(scene.load(Model(ball, Material("swinging", slot = TestTypes.swingingSlot(0.4)))), at(1, 0, 5))
      val bent = scene.load(Model(arm.tube("arm", radius = 0.2), Material("arm", doubleSided = true)))
      scene.add(bent, at(-1, 0, 5))
      val pose = arm.rest
      arm.bend(pose, angle = 1.5)
      scene.bend(bent, pose)
      val live = scene.live(TestMeshlets.cut(TestFlag.mesh, triangles = 20), Material("cloth", doubleSided = true), at(-3, 0, 7))
      TestFlag.wave(live, height = 0.3, phase = 1)
      scene.update(live)
      val shown = requireSame(scene, looking(zero, 600, 400), samples = 4, "beside")
      assert(shown.whole.rows.filter(_.isSwitching).map(_.length).sum > 0)
      assert((trianglesOf(shown.pieces) < trianglesOf(shown.whole)) == hasCount)
      live.close()
    }
  }

  deviceTest("levels that come and go bring their pieces and take them away") {
    val whole = LeveledShapes.ball()
    def from(first: Int): Mesh = {
      val mesh = LeveledShapes.from(first, whole)
      if (first == 2) mesh else TestMeshlets.cut(mesh, triangles = 8)
    }

    withCut() { scene =>
      val beginning = from(3)
      val model = scene.load(Model(beginning, Material("ball")))
      val root = scene.add(model, at(0, 0, 4))
      val viewpoint = looking(zero, 200, 200)
      val before = scene.tables.geometry.taken
      for (first <- ArraySeq(3, 1, 0, 2, 0, 3)) {
        scene.change(scene.loadLevels(model, ArraySeq((of = beginning, now = from(first))), ArraySeq.empty))
        val shown = requireSame(scene, viewpoint, samples = 4, s"from $first on")
        assert((trianglesOf(shown.pieces) < trianglesOf(shown.whole)) == (hasCount && first < 2), s"from $first on")
      }
      for (_ <- 0 until 3) device.queue.run("test/empty")(_ => ()).await()
      device.queue.flush()
      assert(scene.tables.geometry.taken == before)
      scene.remove(root)
      assert(scene.tables.objects.buckets.batchCount(1) == 0)
      scene.add(model, FlatArray.from(ArraySeq(at(1, 0, 4), at(-1, 0, 4))))
      assert(scene.tables.objects.buckets.batchCount(1) == 2)
      requireSame(scene, viewpoint, samples = 1, "again")
    }
  }

  deviceTest("pieces take 32 bytes of the words of a scene that keeps them, and count for its limits") {
    val mesh = TestMeshlets.cut(TestShapes.sphere(rings = 24), triangles = 12)
    val plain = GeometrySize.of(mesh)
    val pieces = GeometrySize.ofMeshlets(mesh)
    assert(pieces == GeometrySize(0, words = 8 * Math.ceilDiv(24 * 48 * 2, 12), 0))
    for ((hasMeshlets, size) <- ArraySeq(false -> plain, true -> (plain + pieces))) {
      withCut(hasMeshlets = hasMeshlets) { scene =>
        val empty = scene.tables.geometry.taken
        val ball = scene.load(Model(mesh, Material("ball")))
        assert(scene.tables.geometry.taken == empty + size)
        val bucket = scene.add(ball, at(0, 0, 4)).parts(0).bucket
        assert(scene.tables.objects.buckets.batchCount(bucket) == (if (hasMeshlets) MeshletBatch.countFor(mesh.meshlets.nn.count(0)) else 0), "nobody counts what is not used")
      }
    }
  }

  deviceTest("a scene without the option, or with it switched off, makes the passes of a scene that knows no pieces, and the former its buffers too") {
    val mesh = TestMeshlets.cut(TestShapes.sphere(rings = 24), triangles = 12)

    def made(mesh: Mesh, hasMeshlets: Boolean, cullsMeshlets: Boolean, skipsCovered: Boolean): (passes: ArraySeq[String], live: Set[(String, Long)]) =
      withCut(hasMeshlets = hasMeshlets) { scene =>
        scene.cullsMeshlets = cullsMeshlets
        scene.skipsCovered = skipsCovered
        scene.add(scene.load(Model(mesh, Material("ball"))), at(0, 0, 4))
        val viewpoint = looking(zero, 100, 100)
        withPicture(viewpoint, samples = 1) { picture =>
          scene.prepare(picture.colorOverDepth.targets)
          val passes = ArraySeq.newBuilder[String]
          // of uploads
          device.queue.run("test/first")(draw(_, scene, viewpoint, picture))
          device.queue.run("test/frame") { list =>
            draw(list, scene, viewpoint, picture)
            for (row <- 0 until list.record.rowCount) passes += list.record.labelOf(row)
          }
          (passes.result(), device.lifetimes.live.map(resource => (resource.label, resource.allocatedBytes)).toSet)
        }
      }

    val uncut = new Mesh(mesh.name, mesh.positions, mesh.surface, mesh.hasTangents, mesh.colors, mesh.indices, mesh.lods)
    for (skipsCovered <- ArraySeq(false, true)) {
      val (without, plain) = (made(mesh, hasMeshlets = false, cullsMeshlets = true, skipsCovered), made(uncut, hasMeshlets = false, cullsMeshlets = false, skipsCovered))
      assert(without.passes == plain.passes && without.live == plain.live && plain.passes.forall(!_.contains("meshlets")))
      assert(made(mesh, hasMeshlets = true, cullsMeshlets = false, skipsCovered).passes == plain.passes)
      assert(made(uncut, hasMeshlets = true, cullsMeshlets = true, skipsCovered).passes == plain.passes)
      assert(made(mesh, hasMeshlets = true, cullsMeshlets = true, skipsCovered).passes.count(_.startsWith("meshlets/cull")) == (if (!hasCount) 0 else if (skipsCovered) 2 else 1))
    }
  }

  deviceTest("a scene without the option compiles nothing of pieces, and one with it all the same texts and those of pieces beside them") {
    def texts(hasMeshlets: Boolean): Set[String] = withScope { scope =>
      val recording = new RecordingCompiler(glsl)
      val scene = scope(new Scene(recording, daylight, HdrPicture.formats(), new LodByError(pixels = 1), room = small, compiling = ShaderCompiling.Beforehand, hasMeshlets = hasMeshlets))
      for (model <- TestScenes.models(new Random(1), scene.tables)) scene.add(model, at(0, 0, 5))
      scene.add(scene.load(Model(TestMeshlets.cut(TestShapes.sphere(rings = 24), triangles = 12), materials(0))), at(0, 0, 5))
      scene.preparePicks()
      for (skips <- ArraySeq(false, true)) {
        scene.skipsCovered = skips
        drawn(scene, looking(zero, 100, 100))
      }
      recording.texts.asScala.keySet.toSet
    }

    val (without, all) = (texts(hasMeshlets = false), texts(hasMeshlets = true))
    val ofPieces = "(?i)meshlet|\\b(pieces?|runs?|gaps?|batch(es)?)\\b".r
    assert(without.size > 10 && without.flatMap(ofPieces.findFirstIn).isEmpty)
    assert(without.subsetOf(all) && (all -- without).size == 7 && (all -- without).forall(_.contains("Meshlet")))
  }

  for (compiling <- ShaderCompiling.values) {
    deviceTest(s"passes of pieces are made by the first model that has enough of them, or beforehand, and never by a frame: $compiling") {
      val fine = TestMeshlets.cut(TestShapes.sphere(rings = 24), triangles = 12)
      val coarse = TestMeshlets.cut(TestShapes.sphere(rings = 4), triangles = 124)
      val uncut = TestShapes.sphere(rings = 24)
      assert(coarse.meshlets.nn.count(0) < SceneSizes.leastMeshlets && fine.meshlets.nn.count(0) >= SceneSizes.leastMeshlets)
      withScope { scope =>
        val recording = new RecordingCompiler(glsl)
        val scene = scope(new Scene(recording, daylight, HdrPicture.formats(), new LodByError(pixels = 1), room = small, compiling = compiling, hasMeshlets = true))

        def countOfPasses: Int = recording.texts.asScala.keysIterator.count(_.contains("MeshletFrame"))

        val beforehand = if (compiling == ShaderCompiling.Beforehand) 6 else 0
        assert(countOfPasses == beforehand)
        for (mesh <- ArraySeq(uncut, coarse)) scene.add(scene.load(Model(mesh, materials(0))), at(0, 0, 5))
        drawn(scene, looking(zero, 100, 100))
        assert(countOfPasses == beforehand)
        val ball = scene.load(Model(fine, materials(0)))
        assert(countOfPasses == 6)
        scene.add(ball, at(2, 0, 5))
        drawn(scene, looking(zero, 100, 100))
        assert(countOfPasses == 6 && scene.shaderHalt == null)
      }
    }
  }

  deviceTest("things of fewer pieces than go by them take no room from others, and alone make no pass") {
    assume(hasCount, "nothing goes by pieces, whatever its number of them")
    val dense = Model(TestMeshlets.cut(TestShapes.sphere(rings = 64), triangles = 12), materials(0))
    // in a bucket of its own, that would share the room
    val prop = Model(TestMeshlets.cut(TestShapes.sphere(rings = 4), triangles = 12), materials(2))
    val (ofDense, ofProp) = (dense.root.parts(0).mesh.meshlets.nn.count(0), prop.root.parts(0).mesh.meshlets.nn.count(0))
    assert(ofProp > TestMeshlets.least && ofProp < SceneSizes.leastMeshlets)

    def seenOf(least: Int, hasDense: Boolean, props: Int): (dense: Long, passes: Int) = withCut(room = small.copy(meshlets = 2 * MeshletBatch.size * MeshletBatch.countFor(ofDense)), least = least) { scene =>
      if (hasDense) scene.add(scene.load(dense), FlatArray.from(ArraySeq(at(-1.2, 0, 6), at(1.2, 0, 6))))
      if (props > 0) scene.add(scene.load(prop), FlatArray.from(ArraySeq.tabulate(props)(i => at(i * 0.1 - 5, 3, 8, scale = 0.05))))
      val viewpoint = looking(zero, 200, 200, fovY = 1.2)
      withPicture(viewpoint, samples = 1) { picture =>
        scene.prepare(picture.colorOverDepth.targets)
        var passes = 0
        device.queue.run("test/frame") { list =>
          draw(list, scene, viewpoint, picture)
          passes = (0 until list.record.rowCount).count(list.record.labelOf(_).startsWith("meshlets/"))
        }
        (trianglesOf(frameOf(scene, viewpoint, picture).seen), passes)
      }
    }

    val least = SceneSizes.leastMeshlets
    val alone = seenOf(least, hasDense = true, props = 0)
    val whole = 2L * 64 * 128 * 2
    val props = 100L * prop.root.parts(0).mesh.lods(0).indexCount / 3
    assert(alone.passes > 0 && alone.dense < whole * 0.7)
    val beside = seenOf(least, hasDense = true, props = 100)
    assert(beside.dense > alone.dense && beside.dense <= alone.dense + props, "each ball goes by pieces as before")
    assert(seenOf(least = TestMeshlets.least, hasDense = true, props = 100).dense > whole / 2 + alone.dense / 2, "if they count, there is no room for one ball")
    assert(seenOf(least, hasDense = false, props = 100).passes == 0 && seenOf(least = TestMeshlets.least, hasDense = false, props = 1).passes > 0)
  }

  deviceTest("a mirror shows the same with pieces, bit for bit, and draws less") {
    withCut() { scene =>
      val random = new Random(3)
      for (material <- materials) scene.add(scene.load(cut(TestShapes.sphere(rings = 24), triangles = 12, material)), FlatArray.from(ArraySeq.fill(20) {
        at(random.between(-5.0, 5.0), random.between(-3.0, 3.0), random.between(-12.0, -2.0), scale = random.between(0.3, 1.0))
      }))
      scene.add(scene.load(Model(TestShapes.wall(2), MirrorMaterial(Material("silver")))), at(0, 0, 2))
      val viewpoint = looking(zero, 300, 300, fovY = 1.0)

      def reflected(cullsMeshlets: Boolean): (pixels: HdrTestPixels, triangles: Long) = withPicture(viewpoint) { picture =>
        scene.prepare(picture.colorOverDepth.targets)
        scene.cullsMeshlets = cullsMeshlets
        withScope { scope =>
          var readback: CulledReadback | Null = null
          device.queue.run("test/mirrors") { list =>
            val seen = scene.select(list, viewpoint)
            scene.mirrors.draw(list, seen, picture) { draws =>
              readback = new CulledReadback(scope, list, seen, draws, CullView.of(draws.groups, viewpoint.origin, ViewKind.Mirror))
            }
            val draws = scene.prepass(list, seen, picture)
            scene.opaque(list, draws)
            picture.resolve(list)
          }
          (HdrTestPixels.of(picture), trianglesOf(readback.nn.await()))
        }
      }

      val (whole, pieces) = (reflected(cullsMeshlets = false), reflected(cullsMeshlets = true))
      requireEqual(whole.pixels, pieces.pixels, "in the mirror")
      info(s"${pieces.triangles} of ${whole.triangles} triangles in the mirror")
      assert(whole.triangles > 1000 && pieces.triangles > 0 && (!hasCount || pieces.triangles < whole.triangles * 0.9))
    }
  }

  deviceTest("counts are those of the commands of a frame, pieces of cut things too, with and without what is behind other things") {
    withCut() { scene =>
      val random = new Random(5)
      val models = materials.map(cut(TestShapes.sphere(rings = 24), triangles = 12, _))
      for (model <- models) scene.add(scene.load(model), FlatArray.from(ArraySeq.fill(40) {
        at(random.between(-4.0, 4.0), random.between(-3.0, 3.0), random.between(3.0, 15.0), scale = random.between(0.3, 1.0))
      }))
      scene.add(scene.load(Model(TestShapes.wall(2), Material("wall"))), at(0, 0, 4))
      val viewpoint = looking(zero, 300, 300, fovY = 1.0)
      withPicture(viewpoint, samples = 1) { picture =>
        scene.prepare(picture.colorOverDepth.targets)
        for (skipsCovered <- ArraySeq(false, true)) {
          def framed(cullsMeshlets: Boolean): (counts: ViewCounts, frame: Culled) = {
            scene.cullsMeshlets = cullsMeshlets
            scene.skipsCovered = skipsCovered
            frameOf(scene, viewpoint, picture)
            val frame = frameOf(scene, viewpoint, picture).seen
            (Using.resource(scene.count(viewpoint, picture))(_.await()).displays(0), frame)
          }

          val (whole, pieces) = (framed(cullsMeshlets = false), framed(cullsMeshlets = true))
          for ((counts, frame) <- ArraySeq((whole.counts, whole.frame), (pieces.counts, pieces.frame))) {
            assert(counts.triangles == trianglesOf(frame) && counts.draws == commandsOf(frame).map(_.size).sum && counts.triangles == counts.meshes.map(_.triangles).sum)
          }
          assert(whole.counts.meshlets == 0 && whole.counts.meshletsLeftOut == 0 && pieces.counts.objects == whole.counts.objects)
          assert(pieces.counts.trianglesLeftOut == whole.counts.triangles - pieces.counts.triangles)
          if (hasCount) {
            assert(pieces.counts.trianglesLeftOut > whole.counts.triangles / 8)
            assert(pieces.counts.meshlets + pieces.counts.meshletsLeftOut == models(0).root.parts(0).mesh.meshlets.nn.count(0) * whole.counts.meshes.filter(_.triangles > 2).map(_.objects).sum)
            assert(pieces.counts.toString.contains(s"pieces: ${CountText.of(pieces.counts.meshlets)} drawn"))
          }
          info(pieces.counts.toString.linesIterator.take(3).mkString(";"))
        }
      }
    }
  }

  for (cullsMeshlets <- ArraySeq(false, true)) {
    deviceTest(s"an answer counts what was asked about, whatever frames and levels came since, pieces $cullsMeshlets") {
      val whole = LeveledShapes.ball()
      def from(first: Int): Mesh = TestMeshlets.cut(LeveledShapes.from(first, whole), triangles = 8)

      withCut() { scene =>
        scene.cullsMeshlets = cullsMeshlets
        val beginning = from(0)
        val model = scene.load(Model(beginning, Material("ball")))
        scene.add(model, FlatArray.from(ArraySeq.tabulate(300)(i => at(12 * Math.sin(i * 0.7), (i % 9) - 4.0, 12 * Math.cos(i * 0.7), scale = 0.5))))
        val three = TestCameras.cockpit(Pga3dMotor.id, width = 333, height = 205)
        withPicture(three, samples = 1) { picture =>
          scene.prepare(picture.colorOverDepth.targets)
          withScope { scope =>
            val expected = Using.resource(scene.count(three, picture))(_.await())
            assert(expected.displays.forall(view => view.triangles > 0 && (view.meshletsLeftOut > 0) == (hasCount && cullsMeshlets)))
            // the next lists take the buffers of those before
            for (_ <- 0 until 3) device.queue.run("test/empty")(_ => ()).await()
            device.queue.flush()
            val counting = scope(scene.count(three, picture))
            scene.change(scene.loadLevels(model, ArraySeq((of = beginning, now = from(3))), ArraySeq.empty))
            for (_ <- 0 until 3) device.queue.run("test/empty")(_ => ()).await()
            device.queue.flush()
            frameOf(scene, looking(zero, 100, 100), picture)
            assert(counting.await() == expected)
          }
        }
      }
    }
  }

  deviceTest("where the number of draws is not read from the GPU all goes whole, and a list has no more commands to clear") {
    val lacking = new VulkanDevice(device.physical.instance, VulkanNeeds(without = Set(VulkanFeature.DrawIndirectCount)), device.physical)
    try {
      given VulkanDevice = lacking
      withCut() { scene =>
        scene.add(scene.load(cut(TestShapes.sphere(rings = 24), triangles = 12, Material("ball"))), at(0, 0, 4))
        val shown = requireSame(scene, looking(zero, 100, 100), samples = 1, "without a count")
        assert(scene.cullsMeshlets && commandsOf(shown.pieces) == commandsOf(shown.whole))
      }
    } finally lacking.close()
  }
}
