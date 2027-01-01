package me.kright.prostor.nature

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.importer.ModelSource
import me.kright.prostor.model.{LinearColor, Mesh, Model}
import me.kright.prostor.nature.plant.*
import me.kright.prostor.nature.scatter.ScatterEye
import me.kright.prostor.scene.{MaterialType, Scene, SceneModel}
import me.kright.prostor.vulkan.struct.GpuAddress

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** Trees and bushes for places of your own; a wood is [[Woods]]. */
object Plants {
  /** for the `types` of the app */
  val types: ArraySeq[MaterialType[?]] = ArraySeq(PlantMaterial.materialType)

  /** Grows one, a second of work for `app.build`. It stands at zero.
   *
   * @param shape another number, another plant of the kind */
  def model(kind: PlantKind, shape: Int = 1)(using Arena): Model = {
    val painted = new PlantPainter(kind)
    val grower = new PlantGrower(kind, shape, painted.outlines)
    val versions = details(kind).map(grower.mesh)
    val views = new PlantViews(grower.mesh(details(kind)(0).copy(trunk = 1.35)), painted)
    val errors = if (kind.isLow) Array(0.0, 0.012, 0.022, 0.035) else Array(0.0, 0.012, 0.03, 0.09)
    val meshes = (versions :+ afar(views)).zipWithIndex.map((version, i) => version.mesh(s"version $i") -> errors(i))
    Model(Mesh.ofVersions(kind.name, meshes*), PlantMaterial.of(kind, painted, views))
  }

  /** the finest first */
  private[nature] def details(kind: PlantKind): ArraySeq[PlantDetail] = {
    // a spruce has few boughs, and a gap between them is seen
    val (fewer, fewest) = if (kind.habit == PlantHabit.Spruce) (1, 2) else (3, 11)
    ArraySeq(PlantDetail(keep = 1, sides = 14, segments = 3, isFolded = true), PlantDetail(keep = fewer, sides = 5, segments = 1, isFolded = false),
      PlantDetail(keep = fewest, sides = 3, segments = 1, isFolded = false))
  }

  /** the same, which is made once and then found in the cache of the app: for `app.load`, or a `PartFile` of a world, at however many places */
  def source(kind: PlantKind, shape: Int = 1): ModelSource = ModelSource(s"prostor-nature/plant/$kind/$shape", version = 16)(_ => model(kind, shape))

  /** From here on it sways in the wind, wherever it stands; `wind.follow()` in each frame moves it. */
  def blow(scene: Scene, plant: SceneModel, wind: Wind): Unit = {
    val parameters = plant.parameters(plant.model.root.parts(0).material.name, PlantMaterial.materialType)
    val own = parameters.value
    // of the wind in place of none, which is refused, though no shader reads it
    val eye = if (own.isThinned == 0) GpuAddress[ScatterEye](wind.address.bits) else own.eye
    val ground = if (own.isShaded == 0) GpuAddress[GroundView](wind.address.bits) else own.ground
    scene.change(parameters, own.copy(wind = wind.address, eye = eye, ground = ground, isBlown = 1))
  }

  /** two pictures across each other: rays see both, all others the first one, turned */
  private def afar(views: PlantViews): PlantMesh = {
    val made = new PlantMesh
    for (column <- Array(0, 2)) {
      val turn = 2 * Math.PI * column / PlantAtlas.columns
      val corners = for ((u, v) <- Array((0, 1), (1, 1), (1, 0), (0, 0))) yield {
        val aside = (2 * u - 1) * views.halfWidth
        made.point(Pga3dPoint(aside * Math.cos(turn), views.middle + (1 - 2 * v) * views.halfHeight, -aside * Math.sin(turn)), Pga3dVector(Math.sin(turn), 0, Math.cos(turn)), PlantAtlas.view(column, row = 0, u, v), LinearColor.white)
      }
      made.quad(corners(0), corners(1), corners(2), corners(3))
    }
    made
  }
}
