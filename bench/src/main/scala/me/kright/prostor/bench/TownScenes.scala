package me.kright.prostor.bench

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.engine.{AppSettings, ProstorApp}
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.examples.street.StreetModels
import me.kright.prostor.view.{Exposure, TestCameras}
import me.kright.prostor.model.{LinearColor, Placement}
import me.kright.prostor.scene.TestStreet

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** Blocks of houses side by side, with trees and statues of 40 000 triangles in their yards: nearly all of it is behind a house. */
object TownScenes {
  /** metres */
  private inline val block = 75.0
  private inline val blocksOfSide = 16

  private def ofBlocks(places: (Double, Double) => ArraySeq[Placement]): FlatArray[Placement] = FlatArray.from(
    for (i <- ArraySeq.range(-blocksOfSide / 2, blocksOfSide / 2); j <- -blocksOfSide / 2 until blocksOfSide / 2; place <- places(i * block, j * block)) yield place)

  /** the fronts look at the streets */
  private def houses(x: Double, z: Double): ArraySeq[ArraySeq[Placement]] = ArraySeq(
    row(along => Placement.at(x + along, 0.1, z + 12, yaw = Math.PI)),
    row(along => Placement.at(x + along, 0.1, z + 63, yaw = 0)),
    row(along => Placement.at(x + 12, 0.1, z + along, yaw = -Math.PI / 2)),
    row(along => Placement.at(x + 63, 0.1, z + along, yaw = Math.PI / 2)))

  private def row(at: Double => Placement): ArraySeq[Placement] = ArraySeq.tabulate(4)(n => at(12.5 + 15 * n))

  private def build(app: ProstorApp, models: BenchModels): Unit = {
    val random = new Random(3)
    val scene = app.scene

    def inYard(x: Double, z: Double, y: Double, scale: Double = 1): Placement =
      Placement.at(x + random.between(22.0, 53.0), y, z + random.between(22.0, 53.0), yaw = random.nextDouble() * 6, scale = scale)

    app.build("ground")(StreetModels.square(side = 2000))
    for (side <- 0 until 4) {
      app.build(s"house $side", ofBlocks((x, z) => houses(x, z)(side)))(StreetModels.house(windows = 4, floors = 3 + side % 3, LinearColor(0.6, 0.5, 0.4)))
    }
    app.build("tree", ofBlocks((x, z) => ArraySeq.fill(8)(inYard(x, z, y = 0.1))))(StreetModels.tree(new Random(1)))
    scene.add(scene.load(models.street.helmet), ofBlocks((x, z) => ArraySeq.fill(4)(inYard(x, z, y = 1, scale = 3))))
    scene.add(scene.load(models.street.lantern), ofBlocks { (x, z) =>
      ArraySeq.tabulate(4)(n => Placement.at(x + 4 + n * 18, 0.1, z + 3.5, scale = 0.17)) ++ ArraySeq.tabulate(4)(n => Placement.at(x + 3.5, 0.1, z + 4 + n * 18, scale = 0.17))
    })
    scene.add(scene.load(models.street.toyCar), ofBlocks((x, z) => ArraySeq.tabulate(3)(n => Placement.at(x + 12 + 20 * n, 0.1, z + 2.5, scale = 40))))
  }

  /** @param fall metres down for a metre ahead */
  private def looking(y: Double, z: Double, fall: Double): Pga3dMotor = {
    val camera = new FlyingCamera(Pga3dPoint(-1.5, y, z))
    camera.lookAt(Pga3dPoint(-1.5 + 0.12, y - fall, z + 1))
    camera.pose
  }

  private def town(name: String, shows: String, pose: Pga3dMotor, displays: Int = 1, isTimed: Boolean = false): BenchScene = {
    val (width, height) = if (displays == 1) (1280, 800) else (2560 * displays, 1440)
    new BenchScene(name, shows, width, height, displays, isTimed = isTimed, environment = _.street.environment)((app, models) => {
      build(app, models)
      app.exposure = Exposure.ofEv100(14)
      val viewpoint = if (displays == 1) TestStreet.oneDisplay(pose, width, height) else TestCameras.cockpit(pose, width / displays, height)
      () => BenchView(viewpoint)
    })
  }

  val all: ArraySeq[BenchScene] = ArraySeq(
    town("town", "a street of a dense town: what is behind the houses is not drawn", looking(y = 1.4, z = -200, fall = 0), isTimed = true),
    town("town-three", "the same on three displays", looking(y = 1.4, z = -200, fall = 0), displays = 3, isTimed = true),
    town("town-air", "the town from 150 metres, where little is behind other things", looking(y = 150, z = -500, fall = 0.25), displays = 3))
}
