package me.kright.prostor.scenery.green

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{LinearColor, Mesh, MeshPart, Model}

import java.lang.foreign.Arena

/** Makes the models of a [[CarShape]]: a closed skin over its stations by [[CarSkin]], its wheels, and what is fixed to it. */
private object CarBuilder {
  import CarSkin.{black, dark, lamp, red}
  import ThingFinish.*

  private val alloy = LinearColor(0.42, 0.42, 0.44)
  private val plate = LinearColor(0.6, 0.6, 0.58)

  def model(car: CarShape, shade: MeshPart | Null = null)(using Arena): Model = {
    // of the errors those that let each form be seen from 40 m and from 130 m on
    val versions = Array(0 -> 0.0, 1 -> 0.036, 2 -> 0.12)
    ThingMaterial.model(car.toString, Mesh.ofVersions(car.toString, versions.map((version, error) => mesh(car, version) -> error)*), shade)
  }

  /** @param version 0 has all, 1 no small things and no arches, 2 the body alone */
  private def mesh(car: CarShape, version: Int)(using Arena): Mesh = {
    val shape = new ThingShape
    val skin = new CarSkin(car, version, shape)
    skin.add()
    for (isFront <- Array(false, true)) addFace(shape, car, skin, version, isFront)
    if (version == 0 && car.isSmall) addTrifles(shape, car, skin)
    for (z <- car.axles; side <- Array(-1.0, 1.0)) addWheel(shape, car, Pga3dPoint(side * (car.halfWidth - 0.1), car.wheelRadius, z), side, version)
    if (car == CarShape.Lorry) {
      shape.box(Gloss, LinearColor(0.55, 0.55, 0.53), -1.2, 1.0, -3.8, 1.2, 3.2, 1.75)
      shape.box(Matte, black, -0.5, 0.55, -3.7, 0.5, 1.0, 1.9)
      for (side <- Array(-1.0, 1.0)) shape.face(TailLight, red, Pga3dPoint(side * 0.9, 1.1, 0), Pga3dPoint(side * 0.75, 1.02, -3.81), Pga3dPoint(side * 1.1, 1.02, -3.81), Pga3dPoint(side * 1.1, 1.17, -3.81), Pga3dPoint(side * 0.75, 1.17, -3.81))
    }
    if (car == CarShape.TramMiddle) for (side <- Array(-1.0, 1.0)) {
      val ends = Array(side * 4.7, side * 5.25)
      shape.box(Cloth, dark, -1.02, 0.45, ends.min, 1.02, 3.2, ends.max)
    }
    if (car == CarShape.Taxi && version < 2) shape.box(TailLight, LinearColor(0.8, 0.75, 0.6), -0.3, 1.46, -0.22, 0.3, 1.6, 0.0)
    shape.mesh(car.toString)
  }

  /** what is on the flat end of a car: lamps, the plate with its number, the air of the motor */
  private def addFace(shape: ThingShape, car: CarShape, skin: CarSkin, version: Int, isFront: Boolean): Unit = {
    val at = if (isFront) car.stations.last else car.stations.head
    val end = if (isFront) skin.frontEnd else skin.rearEnd
    val inside = Pga3dPoint(0, 0.7, end + (if (isFront) -1 else 1))
    def quad(finish: ThingFinish, color: LinearColor, x: Double, y: Double, toX: Double, toY: Double, out: Double, lean: Double = 0): Unit = {
      val z = end + (if (isFront) out else -out)
      shape.face(finish, color, inside, Pga3dPoint(x, y, z), Pga3dPoint(toX, y, z), Pga3dPoint(toX - lean, toY, z), Pga3dPoint(x + lean, toY, z))
    }
    val (half, high) = (at.half * CarSkin.endShare - 0.05, 0.13)
    val top = at.shoulder - (at.shoulder - at.bottom) * 0.12
    val (finish, color) = if (isFront) (HeadLight, lamp) else (TailLight, red)
    for (side <- Array(-1.0, 1.0)) {
      if (car.isSmall) {
        // goes on round the corner
        val ends = skin.endOutline(isFront)
        val (low, high) = (ends(2), ends(3))
        val points = Array((low.x, low.y), (high.x, high.y), (high.x * 0.55, high.y), (low.x * 0.62, low.y + 0.02)).map((x, y) => Pga3dPoint(side * x, y, end + (if (isFront) 0.004 else -0.004)))
        shape.face(finish, color, inside, points*)
      } else quad(finish, color, side * half * 0.58, top - high, side * half, top, 0.006)
    }
    if (version < 2) {
      quad(Matte, dark, 0.07 - half, at.bottom + 0.05, half - 0.07, at.bottom + 0.15, 0.005, lean = 0.05)
      if (isFront && car.isSmall) quad(Matte, dark, -half * 0.42, top - 0.11, half * 0.42, top - 0.02, 0.005, lean = -0.03)
    }
    if (version == 0) quad(Matte, plate, -0.26, top - 0.23, 0.26, top - 0.12, 0.009)
  }

  /** mirrors, the gaps around the doors, handles */
  private def addTrifles(shape: ThingShape, car: CarShape, skin: CarSkin): Unit = {
    val stations = car.stations
    val screen = stations.zip(stations.drop(1)).find((back, front) => back.hasCabin && !front.hasCabin).get._2
    val post = stations.slice(1, stations.length - 1).filter(station => station.hasCabin && station.z > car.windowsFrom).minBy(station => Math.abs(station.z + 0.1)).z
    for (side <- Array(-1.0, 1.0)) {
      val foot = side * (car.halfWidth - 0.03)
      shape.box(skin.finish, skin.color, Math.min(foot, foot + side * 0.17), screen.shoulder + 0.03, screen.z - 0.45, Math.max(foot, foot + side * 0.17), screen.shoulder + 0.15, screen.z - 0.36)
      for (z <- Array(screen.z - 0.3, post, post - 0.95) if z > car.windowsFrom - 1 && z > car.axles.head) skin.line(side, z, width = 0.012, color = black)
      for (z <- Array(post + 0.16, post - 0.8) if z > car.windowsFrom - 1) {
        val (x, y) = (side * (car.halfWidth + 0.012), screen.shoulder - 0.09)
        shape.box(skin.finish, skin.color, Math.min(x, x - side * 0.05), y, z - 0.09, Math.max(x, x - side * 0.05), y + 0.03, z + 0.09)
      }
    }
  }

  private def addWheel(shape: ThingShape, car: CarShape, hub: Pga3dPoint, side: Double, version: Int): Unit = {
    val (radius, half) = (car.wheelRadius, 0.105)
    if (version == 2) shape.wheel(Matte, black, hub, radius, half, sides = 6)
    else if (version == 1) {
      shape.wheel(Matte, dark, hub, radius, half, sides = 8)
      shape.wheel(Metal, alloy, hub, radius * 0.62, half + 0.005, sides = 8)
    }
    else {
      val sides = 18
      def at(out: Double, far: Double, turn: Double): Pga3dPoint = hub + Pga3dVector(side * out, far * Math.cos(turn), far * Math.sin(turn))
      def ring(finish: ThingFinish, color: LinearColor, out: Double, far: Double, toOut: Double, toFar: Double): Unit =
        for (i <- 0 until sides) {
          val (turn, next) = (2 * Math.PI * i / sides, 2 * Math.PI * (i + 1) / sides)
          val corners = Array(at(out, far, turn), at(out, far, next), at(toOut, toFar, next), at(toOut, toFar, turn))
          shape.patch(finish, color, (if (side > 0) corners.reverse else corners)*)
        }
      ring(Matte, dark, half - 0.02, radius, -half, radius)
      ring(Matte, dark, half, radius - 0.025, half - 0.02, radius)
      ring(Matte, dark, half, radius * 0.68, half, radius - 0.025)
      ring(Metal, alloy, half - 0.012, radius * 0.6, half, radius * 0.68)
      ring(Matte, black, half - 0.05, 0.0, half - 0.045, radius * 0.6)
      for (i <- 0 until 5) {
        val turn = 2 * Math.PI * i / 5
        val spoke = Array(at(half - 0.006, 0.03, turn - 1.3), at(half - 0.014, radius * 0.63, turn - 0.17), at(half - 0.014, radius * 0.63, turn + 0.17), at(half - 0.006, 0.03, turn + 1.3))
        shape.patch(Metal, alloy, (if (side > 0) spoke else spoke.reverse)*)
      }
    }
  }
}
