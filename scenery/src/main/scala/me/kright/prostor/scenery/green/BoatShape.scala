package me.kright.prostor.scenery.green

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.importer.ModelSource
import me.kright.prostor.model.{LinearColor, Mesh}
import me.kright.prostor.region.traffic.BoatKind

import java.lang.foreign.Arena

/** What a boat looks like, its zero on the water in the middle, its bow along +z. */
final class BoatShape(kind: BoatKind) {
  import kind.{half, length}

  val source: ModelSource = ModelSource(s"prostor-city/boat/$kind", version = 9)(_ => ThingMaterial.model(kind.toString, mesh))

  private def mesh(using Arena): Mesh = if (kind == BoatKind.Gondola) gondola else {
    import ThingFinish.*
    val shape = new ThingShape
    val white = LinearColor(0.6, 0.6, 0.58)
    val dark = LinearColor(0.02, 0.03, 0.07)
    val pane = LinearColor(0.006, 0.008, 0.01)
    val wood = LinearColor(0.2, 0.11, 0.05)
    val foam = LinearColor(0.22, 0.26, 0.26)
    val isShip = kind == BoatKind.Ship
    val high = if (isShip) 1.3 else if (kind == BoatKind.WaterBus) 1.0 else 0.7
    // shares of the length and of the width, and how much higher the board is there
    val ribs = Array((-0.5, 0.8, 0.0), (-0.42, 0.95, 0.0), (0.1, 1.0, 0.0), (0.28, 0.86, 0.06), (0.4, 0.55, 0.16), (0.47, 0.24, 0.26), (0.5, 0.02, 0.32))
    def rib(i: Int, side: Double, up: Double): Pga3dPoint = {
      val (along, wide, rise) = ribs(i)
      // it leans outwards from the water up
      Pga3dPoint(side * half * wide * (0.82 + 0.18 * Math.max(up, 0)), (if (up < 0) -0.5 else high * up * (1 + rise)), length * (along - (if (along > 0.3) 0.05 * (1 - Math.max(up, 0)) else 0)))
    }
    for (i <- 0 until ribs.length - 1) {
      val inside = Pga3dPoint(0, 0.2, length * (ribs(i)._1 + ribs(i + 1)._1) / 2)
      for (side <- Array(-1.0, 1.0)) {
        for ((from, to, color) <- Array((-1.0, 0.3, dark), (0.3, 1.0, white)))
          shape.face(Gloss, color, Pga3dPoint(-20 * side, 0.4, inside.z), rib(i, side, from), rib(i + 1, side, from), rib(i + 1, side, to), rib(i, side, to))
        // the water that it pushes aside
        def edge(i: Int, by: Double): Pga3dPoint = {
          val at = rib(i, side, 0)
          Pga3dPoint(at.x + side * 0.35 * by, 0.05, at.z)
        }
        if (i > 1) shape.face(Matte, foam, Pga3dPoint(0, -1, inside.z), edge(i, 0), edge(i + 1, 0), edge(i + 1, 1), edge(i, 1))
      }
      shape.face(Matte, wood, inside, rib(i, -1, 0.94), rib(i, 1, 0.94), rib(i + 1, 1, 0.94), rib(i + 1, -1, 0.94))
    }
    shape.face(Gloss, white, Pga3dPoint(0, 0.2, 0), rib(0, -1, -1), rib(0, 1, -1), rib(0, 1, 1), rib(0, -1, 1))
    val stern = -length / 2
    shape.face(Matte, foam, Pga3dPoint(0, -1, stern), Pga3dPoint(-half * 0.6, 0.04, stern), Pga3dPoint(half * 0.6, 0.04, stern), Pga3dPoint(half * 0.35, 0.04, stern - length * 0.07), Pga3dPoint(-half * 0.35, 0.04, stern - length * 0.07))

    if (isShip) {
      val deck = high * 0.94
      house(shape, white, pane, half * 0.8, deck, deck + 2.3, -13, 8.5, windows = 9)
      shape.box(Gloss, white, -half * 0.88, deck + 2.3, -13.6, half * 0.88, deck + 2.45, 9.4)
      house(shape, white, pane, half * 0.5, deck + 2.45, deck + 4.5, 3.6, 7.4, windows = 2)
      shape.box(Gloss, dark, -half * 0.55, deck + 4.5, 3.3, half * 0.55, deck + 4.62, 7.9)
      // a roof of cloth over the seats
      shape.box(Cloth, LinearColor(0.5, 0.46, 0.36), -half * 0.8, deck + 4.55, -11.5, half * 0.8, deck + 4.62, 1.8)
      for (z <- Array(-11.2, -5, 1.4); side <- Array(-1.0, 1.0)) shape.bar(Metal, white, Pga3dPoint(side * half * 0.76, deck + 2.4, z), Pga3dPoint(side * half * 0.76, deck + 4.56, z), 0.07)
      for (z <- -11 to 0 by 2; side <- Array(-1.0, 1.0)) shape.box(Matte, wood, Math.min(side * 0.5, side * 2.2), deck + 2.45, z, Math.max(side * 0.5, side * 2.2), deck + 2.9, z + 0.5)
      for (z <- Array(-12.9, -6, 1, 8); side <- Array(-1.0, 1.0)) shape.box(LampGlass, LinearColor(0.8, 0.7, 0.5), side * half * 0.84 - 0.08, deck + 2.12, z, side * half * 0.84 + 0.08, deck + 2.26, z + 0.3)
      shape.bar(Metal, white, Pga3dPoint(0, deck, 14), Pga3dPoint(0, deck + 2.4, 14.4), 0.06)
      shape.sheet(Cloth, LinearColor(0.35, 0.02, 0.02), Pga3dPoint(0, deck + 3.6, -13.4), Pga3dPoint(0, deck + 4.4, -13.4), Pga3dPoint(0, deck + 4.2, -14.8), Pga3dPoint(0, deck + 3.4, -14.8))
      shape.bar(Metal, white, Pga3dPoint(0, deck + 2.4, -13.4), Pga3dPoint(0, deck + 4.4, -13.4), 0.05)
    }
    else if (kind == BoatKind.WaterBus) {
      val deck = high * 0.94
      house(shape, white, pane, half * 0.82, deck, deck + 1.75, -7.6, 2.2, windows = 7)
      house(shape, white, pane, half * 0.5, deck, deck + 2.3, 5.2, 6.8, windows = 1)
      // where they step in it is open under the roof
      shape.box(Gloss, white, -half * 0.94, deck + 1.75, -8.4, half * 0.94, deck + 1.87, 5.6)
      for (side <- Array(-1.0, 1.0)) {
        shape.box(Gloss, LinearColor(0.55, 0.33, 0.02), side * half * 0.95 - 0.02, deck + 1.72, -8.4, side * half * 0.95 + 0.02, deck + 1.9, 5.6)
        for (z <- Array(-8.2, 2.6, 5.0)) shape.bar(Metal, white, Pga3dPoint(side * half * 0.85, deck, z), Pga3dPoint(side * half * 0.85, deck + 1.76, z), 0.06)
        for (z <- Array(-6.5, -2.5, 1.5, 4)) shape.box(LampGlass, LinearColor(0.8, 0.7, 0.5), side * half * 0.86 - 0.06, deck + 1.62, z, side * half * 0.86 + 0.06, deck + 1.73, z + 0.3)
      }
    }
    else {
      // the glass before the seats leans back
      shape.sheet(Glass, pane, Pga3dPoint(-0.95, 0.72, 1.2), Pga3dPoint(0.95, 0.72, 1.2), Pga3dPoint(0.8, 1.35, 0.7), Pga3dPoint(-0.8, 1.35, 0.7))
      for (z <- Array(-2.2, -0.6)) {
        shape.box(Matte, white, -0.9, 0.6, z - 0.25, 0.9, 0.95, z + 0.3)
        shape.box(Matte, dark, -0.9, 0.95, z - 0.32, 0.9, 1.3, z - 0.2)
      }
      shape.box(Matte, dark, -0.22, 0.3, -4.1, 0.22, 1.15, -3.65)
      shape.box(LampGlass, LinearColor(0.8, 0.75, 0.6), -0.05, 1.7, -2.9, 0.05, 1.82, -2.8)
      shape.bar(Metal, white, Pga3dPoint(0, 0.65, -2.85), Pga3dPoint(0, 1.7, -2.85), 0.04)
    }
    shape.mesh(kind.toString)
  }

  private def gondola(using Arena): Mesh = {
    import ThingFinish.*
    val shape = new ThingShape
    val black = LinearColor(0.008, 0.008, 0.01)
    val red = LinearColor(0.3, 0.015, 0.02)
    val brass = LinearColor(0.5, 0.33, 0.1)
    val skin = LinearColor(0.42, 0.24, 0.16)
    // shares of the length and of the width, the board and the keel over the water
    val ribs = Array((-0.5, 0.05, 1.15, 0.75), (-0.43, 0.35, 0.8, 0.2), (-0.3, 0.8, 0.56, -0.2), (0.0, 1.0, 0.46, -0.3), (0.28, 0.8, 0.54, -0.2), (0.42, 0.35, 0.8, 0.15), (0.5, 0.05, 1.2, 0.7))
    for (i <- 0 until ribs.length - 1) {
      def rib(k: Int, side: Double, isBoard: Boolean): Pga3dPoint = {
        val (along, wide, board, keel) = ribs(k)
        Pga3dPoint(side * half * wide * (if (isBoard) 1 else 0.6), if (isBoard) board else keel, length * along)
      }
      // the ends have decks, the middle is open down to its floor
      val (down, color) = if (i == 2 || i == 3) (0.36, red) else (0.02, black)
      def floor(k: Int, side: Double): Pga3dPoint = Pga3dPoint(side * half * ribs(k)._2 * (if (down > 0.1) 0.72 else 1), ribs(k)._3 - down, length * ribs(k)._1)
      val middle = length * (ribs(i)._1 + ribs(i + 1)._1) / 2
      for (side <- Array(-1.0, 1.0)) shape.face(Gloss, black, Pga3dPoint(-20 * side, 0.4, middle), rib(i, side, false), rib(i + 1, side, false), rib(i + 1, side, true), rib(i, side, true))
      shape.face(Gloss, black, Pga3dPoint(0, 5, middle), rib(i, -1, false), rib(i, 1, false), rib(i + 1, 1, false), rib(i + 1, -1, false))
      shape.face(Gloss, color, Pga3dPoint(0, -5, middle), floor(i, -1), floor(i, 1), floor(i + 1, 1), floor(i + 1, -1))
    }
    shape.box(Gloss, black, -0.04, 0.76, -5.42, 0.04, 1.16, -5.36)
    // the iron of the bow
    shape.box(Metal, LinearColor(0.5, 0.5, 0.52), -0.03, 0.75, 5.3, 0.03, 1.55, 5.45)
    for (i <- 0 until 5) shape.box(Metal, LinearColor(0.5, 0.5, 0.52), -0.02, 0.85 + 0.12 * i, 5.42, 0.02, 0.91 + 0.12 * i, 5.62)
    shape.box(Matte, red, -0.5, 0.15, -1.1, 0.5, 0.5, -0.55)
    shape.box(Gloss, black, -0.52, 0.15, -1.25, 0.52, 1.0, -1.1)
    for (side <- Array(-1.0, 1.0)) shape.box(Gloss, brass, side * 0.6 - 0.03, 0.46, -0.1, side * 0.6 + 0.03, 0.7, 0.05)
    // two who sit
    for ((x, coat) <- Array((-0.24, LinearColor(0.35, 0.33, 0.3)), (0.24, LinearColor(0.05, 0.16, 0.25)))) {
      shape.turned(Matte, coat, Pga3dPoint(x, 0.5, -0.8), 8, (0.17, 0), (0.15, 0.3), (0.18, 0.48), (0.06, 0.58))
      shape.box(Matte, LinearColor(0.02, 0.03, 0.06), x - 0.15, 0.42, -0.75, x + 0.15, 0.58, -0.25)
      shape.turned(Matte, skin, Pga3dPoint(x, 1.08, -0.79), 8, (0.05, 0), (0.09, 0.1), (0.08, 0.2), (0, 0.25))
      shape.turned(Matte, LinearColor(0.05, 0.03, 0.015), Pga3dPoint(x, 1.2, -0.82), 8, (0.09, 0), (0.09, 0.1), (0, 0.16))
    }
    // the oarsman, with a straw hat, and the oar
    val z = -3.9
    for (side <- Array(-0.09, 0.09)) shape.turned(Matte, LinearColor(0.01, 0.01, 0.013), Pga3dPoint(side, 0.62, z + side), 6, (0.05, 0), (0.08, 0.8), (0.07, 0.86))
    for (i <- 0 until 5) shape.turned(Matte, if (i % 2 == 0) LinearColor(0.6, 0.6, 0.58) else red, Pga3dPoint(0, 1.44 + 0.11 * i, z), 8, (0.15 + 0.008 * i, 0), (if (i == 4) 0.08 else 0.158 + 0.008 * i, 0.11))
    shape.turned(Matte, skin, Pga3dPoint(0, 1.99, z), 8, (0.05, 0), (0.09, 0.1), (0.085, 0.2), (0, 0.24))
    shape.turned(Matte, LinearColor(0.45, 0.33, 0.14), Pga3dPoint(0, 2.17, z), 10, (0.21, 0), (0.21, 0.015), (0.1, 0.02), (0.1, 0.11), (0, 0.12))
    val hands = Pga3dPoint(0.3, 1.5, z + 0.42)
    for (side <- Array(-0.17, 0.17)) shape.bar(Matte, LinearColor(0.6, 0.6, 0.58), Pga3dPoint(side, 1.9, z), hands, 0.07)
    shape.bar(Matte, LinearColor(0.2, 0.11, 0.05), Pga3dPoint(0.12, 1.75, z + 1.05), Pga3dPoint(1.25, 0.0, z - 1.4), 0.045)
    shape.mesh(kind.toString)
  }

  /** walls with a row of windows */
  private def house(shape: ThingShape, color: LinearColor, pane: LinearColor, wide: Double, low: Double, top: Double, back: Double, front: Double, windows: Int): Unit = {
    shape.box(ThingFinish.Gloss, color, -wide, low, back, wide, top, front)
    val inside = Pga3dPoint(0, (low + top) / 2, (back + front) / 2)
    val (sill, lintel) = (low + (top - low) * 0.38, top - 0.25)
    val step = (front - back) / windows
    for (i <- 0 until windows; side <- Array(-1.0, 1.0)) {
      val (from, to, x) = (back + step * i + 0.15, back + step * (i + 1) - 0.15, side * (wide + 0.015))
      shape.face(ThingFinish.Glass, pane, inside, Pga3dPoint(x, sill, from), Pga3dPoint(x, sill, to), Pga3dPoint(x, lintel, to), Pga3dPoint(x, lintel, from))
    }
    for ((z, out) <- Array((back, -0.015), (front, 0.015)))
      shape.face(ThingFinish.Glass, pane, inside, Pga3dPoint(-wide + 0.2, sill, z + out), Pga3dPoint(wide - 0.2, sill, z + out), Pga3dPoint(wide - 0.2, lintel, z + out), Pga3dPoint(-wide + 0.2, lintel, z + out))
  }
}
