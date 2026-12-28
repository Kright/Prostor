package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.*
import me.kright.prostor.scene.{Scene, SceneModel, SceneNode}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** The gear in the window of the rev counter of a [[Roadster]]. All that it can show stands there as meshes, sharp at any distance, and one of them is seen. */
final class GearWindow(scene: Scene, roadster: LoadedModel) {
  private val figures: SceneModel = scene.load(Model(GearWindow.figures(using Arena.ofAuto().nn)))
  private var standing: SceneNode | Null = null
  private var shown = ' '

  /** once a frame */
  def follow(car: SlidingCar, gearbox: Gearbox): Unit = show(GearWindow.gearOf(car, gearbox, before = shown))

  /** @param gear one of [[GearWindow.gears]] */
  def show(gear: Char): Unit = if (roadster.isLoaded && gear != shown) {
    if (standing == null) standing = scene.add(figures, GearWindow.place, under = roadster.node("sprung").nn)
    for (figure <- standing.nn.children) scene.show(figure, figure.name.last == gear)
    shown = gear
  }
}


object GearWindow {
  val gears = "RN123456"

  /** That of the box, but R on the way back, also while the wheels are locked on it, and N when the car stands and nobody asks the engine for anything, or the clutch is pressed.
   *
   * @param before what it was a frame ago */
  def gearOf(car: SlidingCar, gearbox: Gearbox, before: Char): Char = {
    if (car.isGoingBack) 'R'
    else if (car.isStanding && (car.throttle == 0 || car.clutch == 0)) 'N'
    else if (before == 'R' && car.driven <= 0) 'R'
    else ('0' + gearbox.gear).toChar
  }

  /** metres, of a figure */
  private val height = 0.019
  /** the middle of the window, 0.3 mm before it, and leaned as the dials are */
  private val place = Placement.at(0.3155, 0.7877, 0.2451, pitch = -0.2793)
  /** as the figures of the dials have it */
  private val white = Material("gear", baseColor = LinearColor.ofSrgb(0.94, 0.94, 0.92), roughness = 0.9, specular = 0.35, emission = LinearColor(0.7, 0.7, 0.67))

  private def figures(using Arena): Node = Node("gears", children = gears.map { gear =>
    Node(s"gear_$gear", parts = ArraySeq(MeshPart(SolidMesh.faces(s"gear $gear", GearFigures.of(gear).map(_.map(inWindow))), white)))
  }.to(ArraySeq))

  /** x of the car is to the left of the driver */
  private def inWindow(corner: Pga3dVector): Pga3dPoint = Pga3dPoint((GearFigures.width / 2 - corner.x) * height, (corner.y - 0.5) * height, 0)
}
