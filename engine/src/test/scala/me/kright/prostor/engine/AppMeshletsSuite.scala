package me.kright.prostor.engine

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.importer.{ImportSettings, ModelCache, TestFolders}
import me.kright.prostor.loading.{ModelReaders, PartFile, PartModel, WorldPart}
import me.kright.prostor.model.{Material, Mesh, Model, Placement, SolidMesh}
import me.kright.prostor.scene.{SceneLimits, SceneNode}
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.vulkan.*
import org.scalatest.BeforeAndAfterAll

import java.lang.foreign.Arena
import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** `hasMeshlets` of an app and `cullsMeshlets` of its settings, over a hill of a file, on which the viewer stands, and balls of the program that hide each other. */
class AppMeshletsSuite extends ProstorAppTests with BeforeAndAfterAll {
  private val folder = Files.createTempDirectory("prostor-app-meshlets")
  private lazy val hill = TestHillFile.write(folder.resolve("hill.gltf"))
  private val balls = FlatArray.from(ArraySeq(Placement.at(0, 0, 3.5), Placement.at(0.4, 0.1, 6), Placement.at(-1.5, 0, 5)))
  /** the finest versions, so that there is something to leave out */
  private val finest = AppSettings(lodPixels = 0.01)

  override def afterAll(): Unit = try super.afterAll() finally TestFolders.delete(folder)

  /** @param hasMeshlets null for an app that says nothing of it */
  private def withApp[T](card: VulkanPhysicalDevice, hasMeshlets: Boolean | Null, cache: Path | Null = null, limits: SceneLimits | Null = null)(body: ProstorApp => T): T = {
    val run = new HeadlessRun(Int.MaxValue)
    val app =
      if (hasMeshlets == null) new ProstorApp("test", 320, 200, run, validation = VulkanValidation.Core, card = sameAs(card), startWith = _ => finest, sceneLimits = _ => limits, cache = cache)
      else new ProstorApp("test", 320, 200, run, validation = VulkanValidation.Core, card = sameAs(card), startWith = _ => finest, sceneLimits = _ => limits, cache = cache, hasMeshlets = hasMeshlets)
    Using.resource(app)(body)
  }

  private def ball(using Arena): Model = Model(SolidMesh.sphere("ball", radius = 0.8, rings = 48), Material("ball"))

  private def fill(app: ProstorApp): ArraySeq[SceneNode] =
    ArraySeq(app.load(hill, FlatArray.from(ArraySeq(Placement.at(0, -1.2, 1)))).root, app.build("balls", balls)(ball).root)

  private def eye(app: ProstorApp, frame: Int): Viewpoint = app.look(Placement.looking(Pga3dPoint(0.15 * frame, 0.3, 0), Pga3dPoint(0.1 * frame, 0, 5)).pose)

  /** the light of each frame of a short way */
  private def flight(app: ProstorApp, frames: Int = 6): ArraySeq[ArraySeq[Byte]] = ArraySeq.tabulate(frames) { frame =>
    assert(app.nextFrame())
    app.draw(eye(app, frame))
    ArraySeq.unsafeWrapArray(LightBytes.of(app))
  }

  private def meshesOf(nodes: ArraySeq[SceneNode]): ArraySeq[Mesh] = nodes.flatMap(node => node.parts.map(_.mesh.mesh) ++ meshesOf(node.children))

  private def triangles(app: ProstorApp): Long = app.counts.displays(0).triangles

  private def passes(app: ProstorApp): ArraySeq[String] = {
    app.report
    VulkanReport.of(app.frames.history.completed.nn).rows.map(_.label).to(ArraySeq)
  }

  private def prepared(cache: Path): Int = TestFolders.files(cache.resolve("models")).count(_.toString.endsWith(".model"))

  cardTest("without the option nothing is cut and no pass is more, whatever the settings say: the picture and the numbers of a frame are the same") { card =>
    withApp(card, hasMeshlets = null) { app =>
      val nodes = fill(app)
      val first = flight(app)
      assert(meshesOf(nodes).size == 3 && meshesOf(nodes).forall(_.meshlets == null))
      assert(app.settings.cullsMeshlets && !app.scene.cullsMeshlets && !app.limits.hasMeshlets)
      val (before, drawn) = (passes(app), triangles(app))
      assert(!before.exists(_.contains("meshlet")) && !app.device.lifetimes.live.exists(_.label.contains("meshlet")))
      app.settings = app.settings.copy(cullsMeshlets = false)
      assert(flight(app) == first && passes(app) == before && triangles(app) == drawn)
    }
  }

  cardTest("with it what is loaded, built and streamed is cut, and of one file one model is prepared") { card =>
    val cache = folder.resolve(s"cache-${card.name.hashCode}")
    withApp(card, hasMeshlets = true, cache, SceneLimits(geometryBytes = 32 << 20)) { app =>
      val nodes = fill(app)
      val box = Pga3dAABB(Pga3dPoint(-2, -2, 6), Pga3dPoint(2, 2, 10))
      val part = app.world.add(new WorldPart("part", box, PartFile(hill, Placement.at(0, -1.2, 8)), PartModel(Placement.at(1, 0, 8))(ball)))
      assert(app.nextFrame())
      app.world.follow(eye(app, 0))
      app.draw(eye(app, 0))
      assert(part.isThere && meshesOf(part.nodes).size == 3)
      for (mesh <- meshesOf(nodes) ++ meshesOf(part.nodes)) assert(mesh.meshlets != null, mesh)
      assert(app.limits.hasMeshlets && app.scene.cullsMeshlets)
      val compress = app.device.has(VulkanFeature.TextureCompressionBc)
      assert(prepared(cache) == 1 && Files.exists(ModelCache(cache).file(new ModelReaders().source(hill), ImportSettings(compress, meshlets = true))))
    }
  }

  cardTest("pieces are left out while the setting is on, from the next frame, and the picture is the same to the last bit") { card =>
    val whole = withApp(card, hasMeshlets = true) { app =>
      app.settings = app.settings.copy(cullsMeshlets = false)
      fill(app)
      val seen = flight(app)
      assert(!app.scene.cullsMeshlets && !passes(app).exists(_.contains("meshlet")) && app.counts.displays(0).meshlets == 0)
      (light = seen, triangles = triangles(app))
    }
    withApp(card, hasMeshlets = true) { app =>
      fill(app)
      val pieces = flight(app)
      for (frame <- pieces.indices) assert(pieces(frame) == whole.light(frame), s"frame $frame")
      val counts = app.counts.displays(0)
      info(s"$card: of ${whole.triangles} triangles ${counts.triangles} are drawn, ${counts.meshlets} pieces, ${counts.meshletsLeftOut} left out")
      val hasCount = app.device.has(VulkanFeature.DrawIndirectCount)
      assert(!hasCount || passes(app).exists(_.contains("meshlets/cull")) && counts.meshlets > 0 && counts.meshletsLeftOut > 0 && counts.triangles < 0.7 * whole.triangles)
      for (isOn <- ArraySeq(false, true)) {
        app.settings = app.settings.copy(cullsMeshlets = isOn)
        assert(flight(app).last == whole.light.last && app.scene.cullsMeshlets == isOn, s"switched to $isOn")
        assert((triangles(app) < whole.triangles) == (hasCount && isOn))
      }
    }
  }
}
