package me.kright.prostor.loading

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.gltf.{ComponentType, GltfBuilder}
import me.kright.prostor.importer.{ImportSettings, MeshShapes, ModelCache, TestFolders}
import me.kright.prostor.model.{Material, Mesh, Model, Placement}
import me.kright.prostor.scene.{GeometrySize, OneVersion, Scene, SceneLimitException, SceneLimits, SceneNode, SceneSizes, SceneSuite, ShownMeshes}
import me.kright.prostor.view.HdrPicture
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.{VulkanDevice, VulkanFeature}

import java.lang.foreign.Arena
import java.nio.file.{Files, Path}
import java.util.concurrent.ForkJoinPool
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Whoever loads asks the scene: what comes to it is cut if it keeps pieces, and else is as ever. */
class LoadedMeshletsSuite extends SceneSuite {
  private val executor = ForkJoinPool.commonPool
  private val places = FlatArray.from(ArraySeq(Placement.id))

  private def withFile(isCut: Boolean)(body: (Scene, ModelCache, Path) => Unit)(using device: VulkanDevice): Unit = {
    val folder = Files.createTempDirectory("prostor-meshlets").nn
    try {
      val file = Files.write(folder.resolve("hill.glb"), hillFile).nn
      val cache = new ModelCache(folder.resolve("cache").nn)
      withScope(scope => body(scope(new Scene(glsl, daylight, HdrPicture.formats(), new OneVersion(0), hasMeshlets = isCut)), cache, file))
      val compress = device.has(VulkanFeature.TextureCompressionBc)
      assert(Files.exists(cache.file(new ModelReaders().source(file), ImportSettings(compress, meshlets = isCut))) && !Files.exists(cache.file(new ModelReaders().source(file), ImportSettings(compress, meshlets = !isCut))))
    } finally TestFolders.delete(folder)
  }

  private def hill(using Arena): Mesh = MeshShapes.terrain(cells = 50, minX = -2, minZ = -2, side = 4, (x, z) => 0.3 * MeshShapes.noisy(x, z))

  private def hillFile: Array[Byte] = Using.resource(Arena.ofShared()) { memory =>
    given Arena = memory
    val mesh = hill
    val file = new GltfBuilder
    val corners = file.accessor("VEC3", ComponentType.Float, Array.tabulate(mesh.positions.size)(mesh.positions(_)).flatMap(p => Array(p.x, p.y, p.z)))
    val triangles = file.accessor("SCALAR", ComponentType.UnsignedShort, Array.tabulate(mesh.indices.size)(mesh.indices(_).toDouble))
    file.glb(s""""scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],"meshes":[{"primitives":[{"attributes":{"POSITION":$corners},"indices":$triangles}]}]""")
  }

  /** @return the only mesh below `node` */
  private def requireCut(node: SceneNode, isCut: Boolean, what: String): Mesh = {
    val meshes = ShownMeshes.of(node)
    assert(meshes.size == 1, what)
    val meshlets = meshes(0).meshlets
    assert((meshlets != null) == isCut, what)
    if (meshlets != null) assert(meshes(0).lods.indices.forall(meshlets.count(_) > 0), what)
    meshes(0)
  }

  for (isCut <- ArraySeq(false, true)) {
    val title = if (isCut) "cut for a scene that keeps pieces" else "not cut by default"

    deviceTest(s"a ModelLoader brings files, out of a cache and without one, and models of the program $title") {
      withFile(isCut) { (scene, cache, file) =>
        withScope { scope =>
          for (kept <- ArraySeq(cache, cache, null)) {
            val works = scope(new LoopWorks(executor, isAtOnce = true))
            val loader = new ModelLoader(scene, works, cache = kept)
            requireCut(loader.load(file, places).root, isCut, s"a file, $kept")
            requireCut(loader.build("hill", places)(Model(hill, Material("grass"))).root, isCut, s"a model of the program, $kept")
          }
        }
      }
    }

    deviceTest(s"a LeveledModel has its versions $title, those that come later too") {
      withFile(isCut) { (scene, cache, file) =>
        Using.resource(LeveledModel.open(new ModelReaders().source(file), cache, scene)) { tree =>
          assert(tree.prepare(grain = 1) && tree.show())
          val node = scene.add(tree.model.nn, places)
          val coarse = requireCut(node, isCut, "the first")
          assert(coarse.firstLod > 0)
          assert(tree.prepare(grain = 0) && tree.show())
          val fine = requireCut(node, isCut, "finer")
          assert(fine.firstLod == 0 && fine.lods.size == coarse.firstLod + coarse.lods.size)
          assert(tree.prepare(grain = 1) && tree.show())
          assert(requireCut(node, isCut, "coarser again").firstLod == coarse.firstLod)
        }
      }
    }

    deviceTest(s"a WorldStreamer brings files and models of the program $title") {
      withFile(isCut) { (scene, cache, file) =>
        val limits = SceneLimits(geometryBytes = 64L << 20)
        Using.resource(new WorldStreamer(scene, limits, cache, executor, isAtOnce = true)) { world =>
          val box = Pga3dAABB(Pga3dPoint(-2, -2, -2), Pga3dPoint(2, 2, 2))
          val part = world.add(new WorldPart("hills", box, PartFile(file), PartModel()(Model(hill, Material("grass")))))
          val far = looking(Pga3dPoint(0, 0, -3000), 64, 64)
          world.follow(far)
          assert(part.isThere && part.nodes.size == 2)
          val coarse = part.nodes.map(requireCut(_, isCut, "from afar"))
          assert(coarse(0).firstLod > 0 && coarse(1).firstLod == 0)
          world.follow(looking(Pga3dPoint(0, 0, -3), 64, 64))
          assert(part.nodes.map(requireCut(_, isCut, "from nearby")).head.firstLod < coarse(0).firstLod)
        }
      }
    }
  }

  deviceTest("what a model costs has its pieces in it where the scene keeps them, at every grain, and nothing of them where it does not") {
    val folder = Files.createTempDirectory("prostor-meshlets").nn
    try {
      val file = Files.write(folder.resolve("hill.glb"), hillFile).nn
      val cache = new ModelCache(folder.resolve("cache").nn)
      val costs = for (hasMeshlets <- ArraySeq(false, true)) yield withScope { scope =>
        val scene = scope(new Scene(glsl, daylight, HdrPicture.formats(), new OneVersion(0), hasMeshlets = hasMeshlets))
        def taken: GeometrySize = scene.geometry.taken - scene.geometry.returning

        val empty = taken
        val tree = scope(LeveledModel.open(new ModelReaders().source(file), cache, scene))
        val ofGrains = for (grain <- ArraySeq(1.0, 0.0, 0.03, 1.0)) yield {
          val (before, cost) = (taken, tree.costOf(grain))
          assert(tree.prepare(grain))
          assert(taken == before + cost.comes.geometry, s"meshlets $hasMeshlets, grain $grain")
          assert(tree.show())
          assert(taken == before + cost.comes.geometry - cost.goes.geometry && taken == empty + tree.sizeAt(grain).geometry, s"meshlets $hasMeshlets, grain $grain, shown")
          cost.comes.geometry
        }
        val before = taken
        val made = scope(new MadeModel(Model(hill, Material("grass")), SceneImport.settings(scene, ImportSettings.defaultImageBytes), images = null, scene, executor))
        assert(made.prepare(0) && taken == before + made.sizeAt(0).nn.geometry, s"meshlets $hasMeshlets, a model of the program")
        ofGrains
      }
      for ((without, having) <- costs(0).zip(costs(1))) assert(having.words > without.words && having.vertices == without.vertices && having.versions == without.versions)
    } finally TestFolders.delete(folder)
  }

  deviceTest("near the limit of a scene that keeps pieces a model is let in when it fits with them, and not when it would fit without them alone") {
    val folder = Files.createTempDirectory("prostor-meshlets").nn
    try {
      val file = Files.write(folder.resolve("hill.glb"), hillFile).nn
      val cache = new ModelCache(folder.resolve("cache").nn)

      def withTree[T](limits: SceneLimits | Null, hasMeshlets: Boolean)(body: (Scene, LeveledModel) => T): T = withScope { scope =>
        val scene = scope(new Scene(glsl, daylight, HdrPicture.formats(), new OneVersion(0), room = if (limits == null) SceneSizes() else limits, hasMeshlets = hasMeshlets))
        body(scene, scope(LeveledModel.open(new ModelReaders().source(file), cache, scene)))
      }

      /** the least that have room for so many words, and more than enough for vertices */
      def limitsFor(words: Long): SceneLimits = Iterator.iterate(SceneLimits.leastGeometryBytes)(_ + 64).map(SceneLimits(_, vertexShare = 0.9)).find(_.geometry.words >= words).get

      /** @return whether a world lets it in, and whether there is room then */
      def tried(limits: SceneLimits, hasMeshlets: Boolean): (Boolean, Boolean) = withTree(limits, hasMeshlets) { (scene, tree) =>
        val isLetIn = tree.costOf(0).comes.geometry.isWithin(limits.geometry - scene.geometry.taken)
        (isLetIn, try tree.prepare(0) catch { case _: SceneLimitException => false })
      }

      val ArraySeq(whole, cut) = ArraySeq(false, true).map(withTree(null, _)((_, tree) => tree.costOf(0).comes.geometry.words)): @unchecked
      val (tight, enough) = (limitsFor((whole + cut) / 2), limitsFor(cut))
      assert(tight.geometry.words < cut)
      assert(tried(tight, hasMeshlets = false) == (true, true))
      assert(tried(tight, hasMeshlets = true) == (false, false))
      assert(tried(enough, hasMeshlets = true) == (true, true))
    } finally TestFolders.delete(folder)
  }
}
