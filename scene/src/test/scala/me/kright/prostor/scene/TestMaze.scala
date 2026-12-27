package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.importer.{ImportSettings, ModelImport}
import me.kright.prostor.model.*
import me.kright.prostor.scene.TestScenes.at

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** Boards at random, some with holes, and between them things of all coverages, near and far, and a flag that waves.
 *
 * @param meshletTriangles what stands is cut into pieces of so many, and dense balls stand between; 0: nothing is cut */
final class TestMaze(scene: Scene, scope: CloseableScope, meshletTriangles: Int = 0)(using Arena) {
  private val random = new Random(4)

  /** thirty places each */
  val boards: ArraySeq[SceneNode] = ArraySeq.fill(4)(scatter(30, TestShapes.wall(6), Material("board", doubleSided = true), limit = 40, up = 1, scale = (0.5, 2)))
  val balls: ArraySeq[SceneNode] = ArraySeq.fill(4)(scatter(700, TestParts.mesh(random, "ball", lods = 4), Material("ball"), limit = 60, up = 4, scale = (0.02, 0.4)))
  private val sieve = Material("sieve", MaterialState.CutOut(0.5), doubleSided = true, baseColorMap = StreetShapes.leaves)
  scatter(60, TestShapes.wall(5), sieve, limit = 40, up = 1, scale = (0.5, 1.5))
  scatter(60, TestShapes.wall(1), Material("pane", MaterialState.Blended, opacity = 0.5), limit = 50, up = 2, scale = (0.5, 2))
  scene.add(load(TestShapes.wall(200, cells = 3), Material("ground", doubleSided = true)), lying(0, 0))
  val paints: SceneNode = scene.add(load(TestShapes.wall(1), Material("paint", MaterialState.Marking(0), doubleSided = true)),
    FlatArray.from(ArraySeq.fill(100)(lying(random.between(-40.0, 40.0), random.between(-40.0, 40.0)))))
  private val flag = scope(scene.live(TestFlag.mesh, Material("cloth", doubleSided = true, baseColor = color()), at(2, 0, 9)))
  if (meshletTriangles > 0) {
    for (material <- ArraySeq(Material("dense"), Material("dense, two sides", doubleSided = true), Material("dense sieve", MaterialState.CutOut(0.5), baseColorMap = StreetShapes.leaves))) {
      scatter(60, TestShapes.sphere(rings = 24), material, limit = 30, up = 3, scale = (0.3, 2))
    }
  }

  /** the second boards go round, each on a circle of its own */
  def move(frame: Int): Unit = {
    for (stand <- 0 until 30) {
      val (angle, away) = (stand + 0.2 * frame, 8.0 + stand)
      scene.move(boards(1), stand, Placement.at(Math.cos(angle) * away, 0, Math.sin(angle) * away, yaw = stand))
    }
    TestFlag.wave(flag, height = 0.3, phase = frame)
    scene.update(flag)
  }

  private def color(): LinearColor = LinearColor(random.nextDouble(), random.nextDouble(), random.nextDouble())

  private def load(mesh: Mesh, material: Material): SceneModel = {
    val model = ModelImport.prepare(Model(mesh, material.copy(baseColor = color())), _.run(), ImportSettings(compress = false))
    scene.load(if (meshletTriangles > 0) TestMeshlets.cut(model, meshletTriangles) else model)
  }

  private def scatter(count: Int, mesh: Mesh, material: Material, limit: Double, up: Double, scale: (Double, Double)): SceneNode = {
    scene.add(load(mesh, material), FlatArray.from(ArraySeq.fill(count) {
      Placement.at(random.between(-limit, limit), random.between(-up, up), random.between(-limit, limit), yaw = random.nextDouble() * 6, scale = random.between(scale._1, scale._2))
    }))
  }

  /** on the ground, three metres under the eye */
  private def lying(x: Double, z: Double): Placement =
    Placement(Pga3dTranslator.addVector(Pga3dVector(x, -3, z)).geometric(Pga3dRotor(s = Math.sqrt(0.5), xy = 0, xz = 0, yz = Math.sqrt(0.5))))
}
