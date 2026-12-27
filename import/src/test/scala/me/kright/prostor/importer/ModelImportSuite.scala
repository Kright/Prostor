package me.kright.prostor.importer

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.importer.files.ImageDecoder
import me.kright.prostor.importer.leaves.CutOutCoverage
import me.kright.prostor.model.*
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.util.concurrent.{CompletableFuture, ConcurrentLinkedQueue, ExecutionException, Executor, TimeUnit}
import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*
import scala.util.Using

class ModelImportSuite extends AnyFunSuite {
  import ModelAssertions.*

  private given Arena = Arena.ofAuto()

  private val alone: Executor = _ => ()

  private val cutAfterHeader = TestModels.texture(EncodedImage("leaf", TestImages.bytes("images/rgba8.png").take(50)))

  private lazy val varied = TestModels.varied
  private lazy val prepared = ModelImport.prepare(varied, alone)

  test("the same bytes whatever the executor does, compressed or not") {
    val plain = ModelImport.prepare(varied, alone, ImportSettings(compress = false))
    TestExecutors.each { (name, executor) =>
      assertSameModel(ModelImport.prepare(varied, executor), prepared, name)
      assertSameModel(ModelImport.prepare(varied, executor, ImportSettings(compress = false)), plain, s"$name, not compressed")
    }
  }

  test("asked for meshlets it cuts each mesh that is drawn, one that is a collision mesh too, into the same bytes whatever the executor does") {
    val cut = ModelImport.prepare(varied, alone, ImportSettings(meshlets = true))
    val drawn = parts(cut).filter(_.use == MeshUse.Drawn).map(_.mesh).toSet
    assert(parts(prepared).forall(_.mesh.meshlets == null))
    assert(drawn.size == 2 && parts(cut).forall(part => (part.mesh.meshlets != null) == drawn(part.mesh)))
    TestExecutors.each((name, executor) => assertSameModel(ModelImport.prepare(varied, executor, ImportSettings(meshlets = true)), cut, name))

    val both = parts(varied)(0).mesh
    val body = ArraySeq(MeshPart(both, Material("body"), MeshUse.Collision), MeshPart(both, Material("body")))
    assert(ModelImport.prepare(new Model(Node("body", parts = body), ArraySeq.empty), alone, ImportSettings(meshlets = true)).root.parts.forall(_.mesh.meshlets != null))
    assert(parts(ModelImport.prepare(cut, alone)).forall(_.mesh.meshlets == null), "cut before, and not asked to be")
  }

  test("every image and every mesh is told of once when it is ready, whatever the executor does") {
    val meshes = parts(prepared).map(_.mesh).distinct.size
    TestExecutors.each { (name, executor) =>
      val told = new ConcurrentLinkedQueue[(Int, Int)]
      ModelImport.prepare(varied, executor, tell = (ready, total) => told.add((ready, total)))
      val total = told.peek.nn(1)
      assert(total > meshes && told.asScala.toSeq.sorted == (0 to total).map((_, total)), name)
    }
  }

  test("a tree keeps its names, places, copies, uses and notes") {
    def shape(node: Node): String = {
      val copies = if (node.copies == null) "" else node.copies.toArray.mkString(" ")
      s"${node.name} ${node.place} $copies ${node.parts.map(part => (part.mesh.name, part.material.name, part.use))} ${node.children.map(shape)}"
    }
    assert(shape(prepared.root) == shape(varied.root))
    assert(prepared.notes == varied.notes)
  }

  test("a mesh in several parts is prepared once, with tangents if one of its materials asks for them") {
    def meshes(model: Model): ArraySeq[Mesh] = parts(model).map(_.mesh)
    assert(meshes(prepared).distinct.size == meshes(varied).distinct.size)
    assert(meshes(prepared).forall(_.lods.size > 1))

    val mesh = TestModels.ground(minX = 0)
    val plain = Material("plain")
    val bumpy = Material("bumpy", normalMap = TestModels.resource("normals.jpg"))
    for ((materials, use, expected) <- Vector(
      (Vector(plain, bumpy), MeshUse.Drawn, true), (Vector(bumpy, plain), MeshUse.Drawn, true),
      (Vector(plain), MeshUse.Drawn, false), (Vector(bumpy), MeshUse.Collision, false))) {
      val root = Node("ground", Placement.id, ArraySeq.from(materials).map(MeshPart(mesh, _, use)), children = ArraySeq.empty)
      val result = parts(ModelImport.prepare(new Model(root, ArraySeq.empty), alone))
      assert(result.map(_.mesh).distinct.size == 1)
      assert(result(0).mesh.hasTangents == expected)
    }
  }

  test("parts of one node that touch keep their border, a collision mesh in the same place locks nothing") {
    val touching = parts(prepared).take(2).map(_.mesh)
    val seams = SeamFinder.sharedPlaces(parts(varied).take(2).map(_.mesh))
    assert(seams.size == 31)
    for (mesh <- touching) {
      val coarsest = mesh.triangles(mesh.lods.size - 1).toArray.flatMap(_.vertices).toSet
      assert(seams.subsetOf(coarsest))
      assert(mesh.lods.last.indexCount * 4 < mesh.lods.head.indexCount)
    }
  }

  test("tiles of a height map keep their common edges in all versions, and get far coarser") {
    val hills = HeightMap.around(half = 256, cell = 4)((x, z) => 12 * Math.sin(x / 40) * Math.cos(z / 55) + 3 * Math.sin(x / 9 + z / 13))
    val tiles = hills.tiles("land", cells = 32)
    val made = parts(ModelImport.prepare(Model(Node("land", parts = tiles.map(MeshPart(_, Material("soil"))))), alone)).map(_.mesh)
    val seams = SeamFinder.sharedPlaces(tiles)
    assert(made.size == 16)
    for ((mesh, tile) <- made.zip(tiles)) {
      val ofTile = tile.triangles(lod = 0).toArray.flatMap(_.vertices).filter(seams).toSet
      assert(ofTile.size > 60)
      for (lod <- mesh.lods.indices) assert(ofTile.subsetOf(mesh.triangles(lod).toArray.flatMap(_.vertices).toSet))
      assert(mesh.lods.last.indexCount * 8 <= mesh.lods.head.indexCount)
    }
    info(s"triangles of a tile: ${made(5).lods.map(_.indexCount / 3).mkString(", ")}; errors, m: ${made(5).lods.map(lod => f"${lod.error}%.2f").mkString(", ")}")
  }

  test("a mesh in two nodes keeps its borders with the neighbours in both") {
    val grounds = ArraySeq(0, 2, 4).map(TestModels.ground(_))
    def node(meshes: Mesh*): Node =
      Node("ground", Placement.id, ArraySeq.from(meshes).map(MeshPart(_, Material("soil"))), children = ArraySeq.empty)
    val root = Node("both", Placement.id, ArraySeq.empty, ArraySeq(node(grounds(0), grounds(1)), node(grounds(1), grounds(2))))
    val middle = parts(ModelImport.prepare(new Model(root, ArraySeq.empty), alone))(1).mesh
    val coarsest = middle.triangles(middle.lods.size - 1).toArray.flatMap(_.vertices).toSet
    assert(SeamFinder.sharedPlaces(grounds.take(2)).subsetOf(coarsest) && SeamFinder.sharedPlaces(grounds.drop(1)).subsetOf(coarsest))
  }

  test("an image is prepared once for each use, however many materials have it") {
    val materials = parts(prepared).map(_.material).map(material => material.name -> material).toMap
    val images = materials.values.flatMap(textures).map(_.image).toVector.distinct
    assert(imageOf(materials("wall").normalMap) eq imageOf(materials("worn wall").normalMap))
    assert(imageOf(materials("wall").baseColorMap) eq imageOf(materials("wall").emissionMap))
    assert(!(imageOf(materials("wall").surfaceMap) eq imageOf(materials("worn wall").surfaceMap)))
    assert(images.size == 8)
  }

  test("formats and levels") {
    for ((compress, colors, normals) <- Vector((true, TexelFormat.Bc7, TexelFormat.Bc5), (false, TexelFormat.Rgba8, TexelFormat.Rgba8))) {
      val wall = ModelImport.prepare(varied, alone, ImportSettings(compress)).root.parts(0).material
      for ((texture, format, srgb) <- Vector(
        (wall.baseColorMap, colors, true), (wall.emissionMap, colors, true), (wall.surfaceMap, colors, false), (wall.normalMap, normals, false))) {
        val image = imageOf(texture)
        assert((image.format, image.srgb) == (format, srgb))
        assert(image.levels.size == MipChain.levelCount(image.width, image.height))
      }
    }
  }

  test("without compression the texels are the numbers of the steps") {
    val photograph = TestImages.encoded("images/photograph.jpg")
    val normals = TestImages.encoded("images/normals.jpg")
    val wall = Material("wall", roughness = 0.6, normalScale = 0.8, baseColorMap = TestModels.texture(photograph),
      normalMap = TestModels.texture(normals))
    val result = ModelImport.prepare(TestModels.oneMaterial(wall), alone, ImportSettings(compress = false)).root.parts(0).material

    val normalMips = NormalMips(ImageDecoder.decode(normals), 0.8)
    for ((texture, source) <- Vector(
      result.baseColorMap -> ColorMips(ImageDecoder.decode(photograph), opaque = true),
      result.normalMap -> normalMips,
      result.surfaceMap -> SurfaceMips(null, 0.6, null, 1, normalMips.variance))) {
      val levels = MipChain.make(source)
      assert(imageOf(texture).levels.zip(levels).forall((actual, expected) => actual.mismatch(expected.memory) == -1))
    }
  }

  test("a raw image is prepared as the file with the same texels is, in every use") {
    def prepared(image: (String, Pixels) => Image): Model = {
      val leaves = TestModels.texture(image("leaves", TestImages.leaves(side = 64, count = 30, seed = 1)))
      val noise = TestModels.texture(image("noise", TestImages.noise(48, 80, seed = 2)))
      ModelImport.prepare(TestModels.oneMaterial(Material("leaves", MaterialState.CutOut(0.5), baseColorMap = leaves, normalMap = noise,
        surfaceMap = noise, occlusionMap = leaves, emissionMap = noise)), alone)
    }
    ModelAssertions.assertSameModel(prepared(TestImages.raw), prepared(TestImages.png), "raw")
  }

  test("a material keeps all that has not gone into the texels") {
    val map = TestModels.resource("photograph.jpg")
    val everything = Material("everything", MaterialState.CutOut(0.3), doubleSided = true, LinearColor(0.1, 0.2, 0.3), opacity = 0.9,
      transmission = 0.4, metallic = 0.6, roughness = 0.7, diffuseRoughness = 0.2, specular = 0.3, diffuseTransmission = 0.25, diffuseTransmissionColor = LinearColor(0.5, 1, 0.5), LinearColor(5, 6, 7), baseColorMap = map, normalMap = map, normalScale = 0.8,
      surfaceMap = Texture(map.image, Wrap.Mirror, Wrap.Clamp, smooth = false), occlusionMap = map, occlusionStrength = 0.5, emissionMap = map,
      UvTransform(Uv(1, 2), 3, Uv(4, 5)), MaterialSlot("own", Map("number" -> 8), Map("map" -> SlotMap(map, MapRole.Data))))
    def importOf(material: Material): Material =
      ModelImport.prepare(TestModels.oneMaterial(material), alone, ImportSettings(compress = false)).root.parts(0).material

    val result = importOf(everything)
    assert(withoutTextures(result) == withoutTextures(everything).copy(roughness = 1, normalScale = 1, occlusionStrength = 1))
    assert(result.occlusionMap == null && textures(result).size == 5)
    val surface = result.surfaceMap.nn
    assert((surface.wrapU, surface.wrapV, surface.smooth) == (Wrap.Mirror, Wrap.Clamp, false))
    assert(result.slot.nn.maps("map").role == MapRole.Data)

    assert(importOf(everything.copy(normalMap = null)).roughness == 0.7)
    val bare = withoutTextures(everything).copy(slot = null, occlusionStrength = 1)
    assert(importOf(bare) == bare)
  }

  test("the colour of a solid thing keeps its alpha for a type of the program, and for no other") {
    val leaves = TestModels.texture(TestImages.png("leaves", TestImages.leaves(64, 20, seed = 3)))
    def alphas(slot: MaterialSlot | Null): Set[Int] = {
      val made = ModelImport.prepare(TestModels.oneMaterial(Material("paint", baseColorMap = leaves, slot = slot)), alone, ImportSettings(compress = false)).root.parts(0).material
      val texels = made.baseColorMap.nn.image match {
        case image: TexelImage => image.levels(0).toArray(JAVA_BYTE)
        case other => fail(s"$other")
      }
      Set.from(texels.indices.by(4).map(i => texels(i + 3) & 255))
    }
    assert(alphas(slot = null) == Set(255))
    assert(alphas(MaterialSlot("own", Map.empty, Map.empty)).contains(0) && alphas(MaterialSlot("own", Map.empty, Map.empty)).contains(255))
  }

  test("coverage of a cut-out is that of alpha times opacity") {
    val leaves = MipChain.make(ColorMips(TestImages.leaves(256, 100, seed = 3), opaque = false))
    val image = TestImages.png("leaves", leaves(0))
    val material = Material("leaves", MaterialState.CutOut(0.4), opacity = 0.5, baseColorMap = TestModels.texture(image))
    val result = imageOf(ModelImport.prepare(TestModels.oneMaterial(material), alone, ImportSettings(compress = false)).root.parts(0).material.baseColorMap)
    CutOutCoverage(0.8).keep(leaves)
    assert(result.levels.zip(leaves).forall((actual, expected) => actual.mismatch(expected.memory) == -1))
  }

  test("a cut-out of which only the full alpha is there keeps it, compressed or not; one of which nothing is there stays empty") {
    val leaves = TestImages.make(64, 64)((x, y) => Pixels.pack(40 + 2 * x, 100 + y, 30, if (x / 16 % 2 == 0) 255 else 0))
    val map = TestModels.texture(TestImages.png("leaves", leaves))
    for ((threshold, opacity, expected) <- Vector((1.0, 1.0, 0.5), (0.7, 0.7, 0.5), (0.9, 0.8, 0.0)); compress <- Vector(true, false)) {
      val material = Material("leaves", MaterialState.CutOut(threshold), opacity = opacity, baseColorMap = map)
      val result = ModelImport.prepare(TestModels.oneMaterial(material), alone, ImportSettings(compress)).root.parts(0).material
      val MaterialState.CutOut(kept) = result.state: @unchecked
      val image = imageOf(result.baseColorMap)
      val level = if (compress) BlockDecoder.decode(image.levels(0), image.format, 64, 64) else Pixels(64, 64, image.levels(0))
      val there = TestImages.texels(level).count(Pixels.alpha(_) / 255.0 * opacity >= kept)
      assert(there == expected * 64 * 64, s"threshold $threshold, opacity $opacity, compress = $compress")
    }
  }

  test("a prepared model prepared again keeps its meshes and images, and says what it cannot do with them") {
    val again = ModelImport.prepare(prepared, alone)
    for ((a, e) <- parts(again).zip(parts(prepared))) {
      assert(withoutTextures(a.material) == withoutTextures(e.material))
      for ((ours, theirs) <- textures(a.material).zip(textures(e.material))) {
        assert(!(ours.image eq theirs.image))
        assertSameImage(imageOf(ours), imageOf(theirs), a.material.name)
      }
    }
    assert(parts(prepared).forall(_.mesh.lods.size > 1))
    assert(parts(again).map(_.mesh.lods) == parts(prepared).map(_.mesh.lods))
    assert(again.notes == prepared.notes)

    val ready = parts(prepared)(0).material
    val mixed = Material("mixed", normalMap = ready.normalMap, surfaceMap = TestModels.resource("photograph.jpg"), occlusionMap = ready.surfaceMap)
    assert(ModelImport.prepare(TestModels.oneMaterial(mixed), alone).notes == ArraySeq(
      "material 'mixed': occlusion left out, for it or the surface map is prepared already",
      "material 'mixed': roughness is not widened by the normal map, for that is prepared already"))
  }

  test("a mesh that is only merged gets a note") {
    val material = Material("bumpy", normalMap = TestModels.resource("normals.jpg"))
    val model = ModelImport.prepare(Model(MeshShapes.fan(20_000), material), alone)
    assert(!model.root.parts(0).mesh.hasTangents)
    assert(model.notes == ArraySeq("mesh 'fan': no new LODs, no new tangents, for too many of its triangles meet in one place"))
  }

  test("what is refused says of which file and material it is") {
    val photograph = TestModels.resource("photograph.jpg")
    val cutInHeader = TestModels.texture(EncodedImage("bark", TestImages.bytes("images/photograph.jpg").take(200)))
    for ((material, problem) <- Vector(
      Material("wood", baseColorMap = cutInHeader) -> "image 'bark' cannot be read",
      Material("wood", emissionMap = cutAfterHeader) -> "image 'leaf' cannot be read",
      Material("wood", baseColorMap = TestModels.resource("cmyk.jpg")) -> "CMYK",
      Material("wood", MaterialState.CutOut(Double.NaN), baseColorMap = photograph) -> "threshold")) {
      TestExecutors.pool(threads = 3) { executor =>
        val error = intercept[ModelException](ModelImport.prepare(TestModels.oneMaterial(material), executor))
        assert((error.file, error.place) == ("terrain", "material 'wood'"))
        assert(error.problem.contains(problem) && !error.problem.contains("requirement"))
      }
    }
  }

  test("maxImageBytes is compared with the images of all uses, unpacked, before one is decoded") {
    val photograph = TestImages.encoded("images/photograph.jpg")
    val wall = Material("wall", baseColorMap = TestModels.texture(photograph), surfaceMap = TestModels.texture(photograph))
    val bytes = 2L * 256 * 256 * 4
    ModelImport.prepare(TestModels.oneMaterial(wall), alone, ImportSettings(maxImageBytes = bytes))
    val error = intercept[ModelException](ModelImport.prepare(TestModels.oneMaterial(wall), alone, ImportSettings(maxImageBytes = bytes - 1)))
    assert(error.problem == s"its images take $bytes bytes, the limit is ${bytes - 1}: `maxImageBytes` of ImportSettings, and of ProstorApp")

    val wide = EncodedImage("wide", TestImages.withSize(TestImages.bytes("images/rgba8.png"), 16384, 1))
    val high = EncodedImage("high", TestImages.withSize(TestImages.bytes("images/rgba8.png"), 1, 16384))
    val crossed = Material("crossed", surfaceMap = TestModels.texture(wide), occlusionMap = TestModels.texture(high))
    val gigabyte = intercept[ModelException](ModelImport.prepare(TestModels.oneMaterial(crossed), alone, ImportSettings(maxImageBytes = 1L << 29)))
    assert(gigabyte.problem.contains(s"${1L << 30} bytes"))

    val drawn = Material("drawn", baseColorMap = TestModels.texture(TestImages.raw("noise", TestImages.noise(64, 32, seed = 1))))
    val small = intercept[ModelException](ModelImport.prepare(TestModels.oneMaterial(drawn), alone, ImportSettings(maxImageBytes = 8000)))
    assert(small.problem.contains("8192 bytes"))
  }

  test("an image of the program with a side over the limit is refused as one of a file is, by its place") {
    val tape = Material("tape", baseColorMap = TestModels.texture(TestImages.raw("long", TestImages.noise(ImageDecoder.maxSide + 1, 1, seed = 1))))
    val error = intercept[ModelException](ModelImport.prepare(TestModels.oneMaterial(tape), alone))
    assert(error.problem.contains("it is 16385 × 1, the limit is 16384") && error.place.contains("tape"))
  }

  test("confined memory is refused, a closed arena too") {
    val model = TestModels.oneMaterial(Material("plain"))
    Using.resource(Arena.ofConfined()) { confined =>
      assert(intercept[IllegalArgumentException](ModelImport.prepare(model, alone)(using confined)).getMessage.nn.contains("ofShared"))
    }
    val closed = Arena.ofShared()
    closed.close()
    intercept[IllegalStateException](ModelImport.prepare(model, alone)(using closed))
  }

  test("a spoilt image beside a slow helper: thrown when it is done, and nobody touches the memory after that") {
    withHeldHelper(Material("wood", baseColorMap = cutAfterHeader)) { (memory, _, outcome) =>
      Thread.sleep(200)
      assert(!outcome.isDone)
      memory.release.countDown()
      val thrown = intercept[ExecutionException](outcome.get(20, TimeUnit.SECONDS)).getCause
      assert(thrown.isInstanceOf[ModelException])
    }
  }

  test("an interrupt beside a slow helper: thrown when it is done") {
    withHeldHelper(Material("wood", baseColorMap = TestModels.resource("photograph.jpg"))) { (memory, caller, outcome) =>
      caller.interrupt()
      Thread.sleep(50)
      assert(!outcome.isDone)
      memory.release.countDown()
      val thrown = intercept[ExecutionException](outcome.get(20, TimeUnit.SECONDS)).getCause
      assert(thrown.isInstanceOf[InterruptedException])
    }
  }

  /** The caller closes the memory as soon as `prepare` throws; a job that still used it would fail in the pool, or crash the JVM in a native call. */
  private def withHeldHelper(material: Material)(check: (HeldArena, Thread, CompletableFuture[Unit]) => Unit): Unit =
    TestExecutors.pool(threads = 3) { executor =>
      val nodes = ArraySeq.fill(8)(TestModels.oneMaterial(material).root)
      val model = new Model(Node("many", Placement.id, parts = ArraySeq.empty, children = nodes), notes = ArraySeq.empty)
      val memory = HeldArena(Arena.ofShared())
      val outcome = CompletableFuture[Unit]()
      val caller = Thread { () =>
        try {
          ModelImport.prepare(model, executor)(using memory)
          outcome.complete(())
        } catch {
          case problem: Throwable =>
            val helperWasDone = memory.ended.getCount == 0
            memory.close()
            outcome.completeExceptionally(if (helperWasDone) problem else AssertionError("thrown before the helper was done", problem))
        }
        ()
      }
      caller.start()
      assert(memory.began.await(20, TimeUnit.SECONDS))
      check(memory, caller, outcome)
      caller.join()
    }
}
