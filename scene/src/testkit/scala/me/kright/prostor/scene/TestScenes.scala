package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.{Camera, TestCameras, ViewGroup, Viewpoint}
import me.kright.prostor.model.*
import me.kright.prostor.scene.gpu.SceneTables

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** what is culled, and who looks */
object TestScenes {
  /** who sits in a car before three monitors, or before the first of them */
  def cockpit(random: Random, around: Pga3dPoint, displays: Int): Viewpoint = {
    val car = Pga3dTranslator.addVector(around.toVectorUnsafe + TestCameras.vector(random, 100)).geometric(TestCameras.rotor(random))
    val head = car.sandwich(Pga3dPoint(0.1, 0.05, -0.1)).toPointUnsafe
    Viewpoint(head, TestCameras.monitors.take(displays).zipWithIndex.map { (monitor, i) =>
      ViewGroup(Camera.through(car.sandwich(monitor), head), x = i * 1280, y = 0, width = 1280, height = 800)
    })
  }

  def at(x: Double, y: Double, z: Double, scale: Double = 1): Placement = {
    Placement(Pga3dTranslator.addVector(Pga3dVector(x, y, z)).toMotor, scale)
  }

  def stand(tables: SceneTables, model: SceneModel, places: Placement*): SceneNode = tables.objects.add(model, FlatArray.from(places))

  /** of meshes with one to four versions, the last of them with indices of 32 bits, and of materials of four buckets */
  def models(random: Random, tables: SceneTables)(using Arena): ArraySeq[SceneModel] = {
    val materials = for (state <- ArraySeq(MaterialState.Opaque, MaterialState.CutOut(0.5)); doubleSided <- ArraySeq(false, true)) yield {
      Material(s"$state $doubleSided", state, doubleSided)
    }
    val meshes = ArraySeq.tabulate(4) { i =>
      TestParts.mesh(random, s"mesh $i", vertexCount = if (i == 3) 70_000 else 50, triangleCount = 27, lods = 1 + i)
    }
    for (mesh <- meshes; material <- materials) yield tables.load(Model(mesh, material))
  }
}
