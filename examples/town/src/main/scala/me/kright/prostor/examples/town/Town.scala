package me.kright.prostor.examples.town

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.importer.ModelSource
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.{LinearColor, Model, Node, Placement}
import me.kright.prostor.scene.{MaterialType, ViewKind}

import java.lang.foreign.Arena
import java.util.stream.IntStream
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** The old town of the example `drift`: where its houses stand, and its models. */
object Town {
  /** to be raised with each change of a model, or the one of the last start is found again */
  private val version = 8

  val plan: TownPlan = OldTown.plan
  val ground: TownGround = new TownGround(plan, OldTown.tram)

  val houses: ArraySeq[ArraySeq[House]] = {
    given Random = new Random(3)
    plan.fronts.zip(plan.kinds).map(House.around(_, _))
  }

  /** for `types` of a `ProstorApp` */
  val types: ArraySeq[MaterialType[?]] = ArraySeq(FacadeMaterial.facade, PavingMaterial.paving, WindowMaterial.pane)

  val fountain: Pga3dPoint = Pga3dPoint(16, 0, 20)
  val furnishing: Furnishing = new Furnishing(plan, houses.flatten, ground, square = Placement.at(fountain.x, 0, fountain.z))

  private val bicycles = ArraySeq(LinearColor(0.10, 0.16, 0.12), LinearColor(0.35, 0.05, 0.04), LinearColor(0.05, 0.09, 0.18))
  private val church = Placement.at(1, 0, 206, yaw = Math.PI)
  private val gates = ArraySeq((at = Placement.at(3.6, 0, -101, yaw = 0.03), width = 7.5), (at = Placement.at(-150, 0, 9.7, yaw = -Math.PI / 2), width = 5.2))

  /** on the ground of the church place, from both sides of the tower */
  val floodlights: ArraySeq[Placement] = ArraySeq(-11.0, 11.0).map(x => Placement.looking(church(Pga3dPoint(x, 0.4, 7)), church(Pga3dPoint(0, 15, -3))))

  /** as high as they are */
  val buildings: ArraySeq[Obstacle] = {
    val houses = for (front <- plan.fronts; (corner, side) <- Wall.around(front); wall <- Seq(corner, side) if wall != null) yield Obstacle.behind(wall.nn, if (wall == corner) 3 else Wall.depth)
    houses ++ Landmarks.churchObstacles(church) ++ gates.flatMap(gate => Landmarks.gateObstacles(gate.at, gate.width))
  }

  val obstacles: ArraySeq[Obstacle] = buildings ++ furnishing.obstacles :+ Obstacle.post(Placement.at(fountain.x, 0, fountain.z), Landmarks.fountainRadius + 0.4)

  def model(using Arena): Model = {
    val materials = new TownMaterials
    // each house has random numbers of its own, so they are made side by side
    val blocks = ArraySeq.unsafeWrapArray(IntStream.range(0, houses.size).parallel().mapToObj(i => Node(s"block $i", children = for ((house, k) <- houses(i).zipWithIndex) yield
      made(s"house $k", materials)(new HouseModel(house, _).build()))).toArray(new Array[Node](_)).nn)
    val landmarks = ArraySeq(
      made("church", materials)(Landmarks.church(_, church)),
      made("fountain", materials)(Landmarks.fountain(_, fountain)),
      made("flags", materials)(to => for (string <- furnishing.flags) Landmarks.flags(to, string.from, string.to))) ++ gates.map(gate => made("gate", materials)(Landmarks.gate(_, gate.at, gate.width)))
    Model(Node("town", children = ground.model(materials).root +: (blocks ++ landmarks)))
  }

  private def made(name: String, materials: TownMaterials)(build: TownSurfaces => Unit)(using Arena): Node = {
    val surfaces = new TownSurfaces
    build(surfaces)
    surfaces.node(name, materials)
  }

  def build(app: ProstorApp): TownLights = {
    // found on the disk from the second start on: it is some ten seconds of work
    def loaded(name: String, places: ArraySeq[Placement])(make: Arena ?=> Model): LoadedModel =
      app.load(ModelSource(s"prostor town/$name", version)(_ => make), FlatArray.from(places))

    val town = loaded("town", ArraySeq(Placement.id))(model)

    // far too many for the lists of rays
    app.scene.seenIn(loaded("wood", furnishing.woods)(StreetThings.tree(new Random(32))).root, ViewKind.Display, ViewKind.Mirror, ViewKind.Shadow)
    for ((i, places) <- furnishing.trees.zipWithIndex.groupMap(_._2 % 2)(_._1)) loaded(s"tree $i", places)(StreetThings.tree(new Random(30 + i)))
    loaded("cafe", furnishing.cafes)(StreetThings.cafe(LinearColor(0.75, 0.70, 0.58)))
    loaded("table", furnishing.tables)(StreetThings.table)
    for ((color, i) <- Town.bicycles.zipWithIndex) loaded(s"bicycle $i", furnishing.bicycles.zipWithIndex.collect { case (place, k) if k % Town.bicycles.size == i => place })(StreetThings.bicycle(color))
    loaded("bench", furnishing.benches)(StreetThings.bench)
    loaded("tub", furnishing.tubs)(StreetThings.tub)
    new TownLights(app, town,
      lanterns = loaded("lantern", furnishing.lanterns)(StreetThings.lantern),
      wallLanterns = loaded("wall lantern", furnishing.wallLanterns)(StreetThings.wallLantern),
      shopLamps = loaded("shop lamp", houses.flatten.flatMap(_.shopLamps))(StreetThings.shopLamp),
      onChurch = floodlights,
      onFountain = ArraySeq.tabulate(4) { i =>
        val around = Placement.at(fountain.x, 1, fountain.z, yaw = i * Math.PI / 2 + 0.4)
        Placement.looking(around(Pga3dPoint(0, 0, Landmarks.fountainRadius - 0.5)), around(Pga3dPoint(0, 4, 0)))
      })
  }
}
