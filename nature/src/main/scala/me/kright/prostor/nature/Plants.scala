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
    val details = this.details(kind)
    // the trunk of the last one grows as thick as its pictures have it
    val afterAll = details.last.copy(trunk = 1.35)
    val versions = details.zip(details.tail :+ afterAll).map(grower.mesh)
    val views = new PlantViews(grower.mesh(afterAll, afterAll), painted, kind.crownFrom * kind.height)
    val errors = if (kind.isLow) Array(0.0, 0.012, 0.022, 0.035) else Array(0.0, 0.012, 0.03, 0.09)
    val ways = new PlantWays(versions.map(_.longestWay(areLeaves = true)).max, versions.map(_.longestWay(areLeaves = false)).max)
    val meshes = (versions :+ afar(views)).zipWithIndex.map((version, i) => version.mesh(s"version $i", ways, i) -> errors(i))
    val mesh = Mesh.ofVersions(kind.name, meshes*)
    Model(mesh, PlantMaterial.of(kind, painted, views, mesh, ways))
  }

  /** The finest first. Each has a part of what the one before has. */
  private[nature] def details(kind: PlantKind): ArraySeq[PlantDetail] = {
    // a spruce has few boughs, and a gap between them is seen
    val (fewer, fewest) = if (kind.habit == PlantHabit.Spruce) (1.0, 0.5) else (1 / 3.0, 1 / 9.0)
    val isBare = kind.habit == PlantHabit.Bare
    ArraySeq(PlantDetail(share = 1, sides = 14, boughSides = 10, segments = 3, rings = 1, leastBough = 0),
      PlantDetail(share = fewer, sides = 5, boughSides = 3, segments = 1, rings = 1, leastBough = 0.0012 * kind.height),
      PlantDetail(share = fewest, sides = 5, boughSides = 3, segments = 1, rings = 2, leastBough = if (isBare) 0.0025 * kind.height else Double.PositiveInfinity))
  }

  /** the same, which is made once and then found in the cache of the app: for `app.load`, or a `PartFile` of a world, at however many places */
  def source(kind: PlantKind, shape: Int = 1): ModelSource = ModelSource(s"prostor-nature/plant/$kind/$shape", version = 17)(_ => model(kind, shape))

  /** From here on it sways in the wind, wherever it stands; `wind.follow()` in each frame moves it.
   *
   * @param eye with it, and `eye.follow(viewpoint)` in each frame, no switch of its versions is seen; without it each comes by a leap, twigs by a half larger and fewer */
  def blow(scene: Scene, plant: SceneModel, wind: Wind, eye: PlantsEye | Null = null): Unit = {
    val parameters = plant.parameters(plant.model.root.parts(0).material.name, PlantMaterial.materialType)
    val own = parameters.value
    // of the wind in place of none, which is refused, though no shader reads it
    val thinned = if (own.isThinned == 0) GpuAddress[ScatterEye](wind.address.bits) else own.eye
    val ground = if (own.isShaded == 0) GpuAddress[GroundView](wind.address.bits) else own.ground
    val from = if (eye != null) eye.address else if (own.isFollowed == 0) GpuAddress[PlantsEyeView](wind.address.bits) else own.from
    scene.change(parameters, own.copy(wind = wind.address, eye = thinned, ground = ground, from = from, isBlown = 1, isFollowed = if (eye != null) 1 else own.isFollowed))
  }

  /** two pictures across each other: rays see both, all others the first one, turned */
  private def afar(views: PlantViews): PlantMesh = {
    val made = new PlantMesh
    for (column <- Array(0, 2)) {
      val turn = 2 * Math.PI * column / PlantAtlas.columns
      val corners = for ((u, v) <- Array((0, 1), (1, 1), (1, 0), (0, 0))) yield {
        val aside = (2 * u - 1) * views.halfWidth
        val place = Pga3dPoint(aside * Math.cos(turn), views.middle + (1 - 2 * v) * views.halfHeight, -aside * Math.sin(turn))
        made.point(place, goal = place, Pga3dVector(Math.sin(turn), 0, Math.cos(turn)), PlantAtlas.view(column, row = 0, u, v), LinearColor.white)
      }
      made.quad(corners(0), corners(1), corners(2), corners(3))
    }
    made
  }
}
