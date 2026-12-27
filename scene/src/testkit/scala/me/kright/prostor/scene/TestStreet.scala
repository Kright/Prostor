package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dSphere}
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.gltf.GltfReader
import me.kright.prostor.importer.{ImportSettings, MeshShapes, ModelImport}
import me.kright.prostor.model.*

import java.awt.Color
import java.lang.foreign.Arena
import java.nio.file.{Files, Path}
import java.util.concurrent.ForkJoinPool
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** A road through a wood, with lanterns, cars, rocks and helmets of stone: what a scene of a game is, of the models `tools/models` fetches
 * and some made here. Prepared once, for as many scenes as ask.
 *
 * @param compress whether the device has BC7
 * @param folder   where `tools/models` has put them
 * @param meshlets as of [[ModelImport]] */
final class TestStreet(compress: Boolean, folder: Path = TestStreet.folder, meshlets: Boolean = false)(using Arena) {
  val lantern: Model = read("Lantern/Lantern.glb")
  val toyCar: Model = read("ToyCar/ToyCar.glb")
  val helmet: Model = read("FlightHelmet/FlightHelmet.gltf")
  val rocks: Model = read("coast_rocks_02/coast_rocks_02.gltf")

  private val greens = Material("leaves", MaterialState.CutOut(0.5), doubleSided = true, roughness = 0.7, baseColorMap = StreetShapes.leaves)
  private val bark = Material("bark", baseColor = LinearColor(0.12, 0.09, 0.07), roughness = 0.9)
  val tree: Model = prepared {
    val crown = StreetShapes.crown(new Random(1), count = 260, half = Pga3dVector(2.6, 3.2, 2.6), leaf = 0.75)
    val trunk = MeshShapes.beveledPost(width = 0.4, length = 5, bevel = 0.1, cells = 12)
    Node("tree", Placement.id, ArraySeq(MeshPart(trunk, bark)), ArraySeq(Node("crown", TestScenes.at(0, 5.6, 0), ArraySeq(MeshPart(crown, greens)), ArraySeq.empty)))
  }
  val bush: Model = prepared {
    val crown = StreetShapes.crown(new Random(2), count = 70, half = Pga3dVector(1.1, 0.8, 1.1), leaf = 0.42)
    Node("bush", TestScenes.at(0, 0.5, 0), ArraySeq(MeshPart(crown, greens)), ArraySeq.empty)
  }
  val land: Model = prepared {
    val grass = Material("grass", roughness = 0.95, baseColorMap = StreetShapes.ground("grass", new Color(92, 108, 58), contrast = 16),
      uv = UvTransform(scale = Uv(0.125, 0.125)))
    val asphalt = Material("asphalt", roughness = 0.85, baseColorMap = StreetShapes.ground("asphalt", new Color(82, 82, 86), contrast = 12),
      uv = UvTransform(scale = Uv(0.25, 0.25)))
    val paint = Material("paint", baseColor = LinearColor(0.8, 0.8, 0.75), roughness = 0.6)
    Node("land", Placement.id, ArraySeq(MeshPart(StreetShapes.hills, grass), MeshPart(StreetShapes.road, asphalt), MeshPart(StreetShapes.line, paint)), ArraySeq.empty)
  }

  /** The sun is before the viewer and to the right, behind the trees. */
  val environment = new PlainEnvironment(Radiance(3500, 6000, 11000), Radiance(4200, 4100, 3700),
    DirectionalLight(Pga3dVector(-0.45, 0.62, -0.35).normalizedByNorm, Illuminance(88_000, 80_000, 66_000)))

  def models: ArraySeq[Model] = ArraySeq(land, tree, bush, lantern, toyCar, rocks, helmet)

  /** puts all into a scene
   *
   * @return the cars, one by one */
  def fill(scene: Scene): ArraySeq[SceneNode] = {
    val random = new Random(7)

    def onGround(x: Double, z: Double, scale: Double, turn: Double): Placement = {
      val at = Pga3dTranslator.addVector(Pga3dVector(x, StreetShapes.height(x, z), z))
      Placement(at.geometric(Pga3dRotor(s = Math.cos(turn / 2), xy = 0, xz = Math.sin(turn / 2), yz = 0)), scale)
    }

    def scattered(count: Int, nearest: Double, farthest: Double, low: Double, high: Double): FlatArray[Placement] = {
      FlatArray.from(ArraySeq.fill(count) {
        val aside = nearest + (farthest - nearest) * Math.pow(random.nextDouble(), 1.6)
        onGround(if (random.nextBoolean()) aside else -aside, random.between(-60.0, 600.0), random.between(low, high), random.nextDouble() * 2 * Math.PI)
      })
    }

    scene.add(scene.load(land), Pga3dMotor.id)
    scene.add(scene.load(tree), scattered(3500, nearest = 9, farthest = 260, low = 0.7, high = 1.5))
    scene.add(scene.load(bush), scattered(3000, nearest = 7, farthest = 120, low = 0.6, high = 1.4))
    scene.add(scene.load(rocks), scattered(8, nearest = 17, farthest = 150, low = 0.12, high = 0.35))

    val ofLantern = resting(lantern, height = 4.5)
    scene.add(scene.load(lantern), FlatArray.from(ArraySeq.tabulate(48) { i =>
      val side = if (i % 2 == 0) 1 else -1
      onGround(side * (StreetShapes.halfRoad + 0.9), 14.0 * (i / 2) + 7, scale = 1, turn = if (side > 0) 0 else Math.PI) * ofLantern
    }))
    val ofHelmet = resting(helmet, height = 3)
    scene.add(scene.load(helmet), FlatArray.from(ArraySeq.tabulate(10) { i =>
      onGround(if (i % 2 == 0) -8.5 else 8.5, 12 + 45.0 * i, scale = 1, turn = Math.PI + (if (i % 2 == 0) -0.6 else 0.6)) * ofHelmet
    }))
    val ofCar = resting(toyCar, height = 1.5, "ToyCar")
    val loadedCar = scene.load(toyCar)
    ArraySeq.tabulate(40) { i =>
      val car = scene.add(loadedCar, onGround(if (i % 3 == 0) -3.4 else 3.6, 9 + 11.0 * i, scale = 1, turn = if (i % 3 == 0) 0 else Math.PI) * ofCar)
      // the cloth it stands on
      scene.show(car.node("Fabric"), isShown = false)
      car
    }
  }

  /** @param node if named, it alone stands on zero and is so high */
  private def resting(model: Model, height: Double, node: String | Null = null): Placement = {
    val whole = TestStreet.boxOf(model, node)
    val scale = height / (2 * whole.halfSize.y)
    val center = whole.center
    Placement(Pga3dTranslator.addVector(Pga3dVector(-center.x * scale, -whole.min.y * scale, -center.z * scale)).toMotor, scale)
  }

  private def prepared(root: Node): Model = prepare(new Model(root, ArraySeq.empty))

  private def prepare(model: Model): Model = ModelImport.prepare(model, ForkJoinPool.commonPool, ImportSettings(compress, meshlets))

  private def read(file: String): Model = prepare(GltfReader.read(folder.resolve(file)))
}


object TestStreet {
  val folder: Path = Path.of("../.tools/models")

  def isThere: Boolean = Files.exists(folder.resolve("Lantern"))

  /** @param node if named, of it alone */
  def boxOf(model: Model, node: String | Null = null): Pga3dAABB = {
    var box: Pga3dAABB | Null = null
    model.visit { (place, of, part) =>
      if (node == null || node == of.name) for (corner <- part.mesh.box.vertices) {
        val point = Pga3dAABB(Pga3dSphere(place(corner), 0))
        val before = box
        box = if (before == null) point else before.union(point)
      }
    }
    box.nn
  }

  /** who drives on the right, `metres` down the road, looks a little to the middle of it */
  def driver(metres: Double): Pga3dMotor = {
    val turn = 0.05
    Pga3dTranslator.addVector(Pga3dVector(-1.8, 1.7, metres)).geometric(Pga3dRotor(s = Math.cos(turn / 2), xy = 0, xz = Math.sin(turn / 2), yz = 0))
  }

  def oneDisplay(pose: Pga3dMotor, width: Int, height: Int): Viewpoint = {
    val camera = Camera(pose, fovY = 0.9, aspect = width.toDouble / height)
    Viewpoint(camera.eye, ArraySeq(ViewGroup(camera, x = 0, y = 0, width, height)))
  }
}
