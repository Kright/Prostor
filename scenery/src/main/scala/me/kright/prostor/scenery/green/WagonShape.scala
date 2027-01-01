package me.kright.prostor.scenery.green

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.importer.ModelSource
import me.kright.prostor.model.{LinearColor, Mesh}

import java.lang.foreign.Arena

/** What goes on rails outside of streets, its zero on them in the middle, its front along +z.
 *
 * @param length from one coupling to the other */
enum WagonShape(val length: Double) derives CanEqual {
  case Engine extends WagonShape(18.8)
  case Coach extends WagonShape(24.6)
  /** a set for the towns around: the first, those behind it, the last */
  case SuburbHead extends WagonShape(21.6)
  case SuburbMiddle extends WagonShape(21.6)
  case SuburbTail extends WagonShape(21.6)
  case Tanker extends WagonShape(12.4)
  case Box extends WagonShape(14.8)
  case Open extends WagonShape(13.9)
  case Containers extends WagonShape(19.8)

  val source: ModelSource = ModelSource(s"prostor-city/wagon/$this", version = 4)(_ => ThingMaterial.model(toString, mesh))
  /** another model of the same: its lamps are lit at night */
  val driven: ModelSource = ModelSource(s"prostor-city/driven wagon/$this", version = 5)(_ => ThingMaterial.model(toString, mesh, shade.part))

  /** metres from the middle to that of a bogie */
  def bogie: Double = length * 0.36

  def shade: ContactShade =
    ContactShade(halfX = 1.4, length / 2, isJoined = (front = this != SuburbHead && this != Engine, back = this != SuburbTail))

  private def mesh(using Arena): Mesh = {
    import ThingFinish.*
    import WagonShape.*
    val shape = new ThingShape
    val half = length / 2 - 0.35
    for (side <- Array(-1.0, 1.0)) {
      shape.box(Matte, dark, -1.15, 0.12, side * bogie - 1.6, 1.15, 0.85, side * bogie + 1.6)
      shape.box(Matte, dark, -0.12, 0.85, Math.min(side * half, side * length / 2), 0.12, 1.1, Math.max(side * half, side * length / 2))
    }
    this match {
      case Tanker =>
        shape.box(Matte, dark, -1.4, 0.9, -half, 1.4, 1.15, half)
        val outline = Array.tabulate(10)(i => Pga3dPoint(1.45 * Math.sin(2 * Math.PI * (i + 0.5) / 10), 2.65 + 1.45 * Math.cos(2 * Math.PI * (i + 0.5) / 10), 0))
        body(shape, outline, LinearColor(0.09, 0.09, 0.095), Gloss, -half + 0.4, half - 0.4)
        shape.box(Gloss, LinearColor(0.09, 0.09, 0.095), -0.45, 4.0, -0.45, 0.45, 4.4, 0.45)
      case Box =>
        body(shape, profile(1.42, 1.0, 3.6, 4.35), LinearColor(0.17, 0.05, 0.028), Gloss, -half, half)
        for (side <- Array(-1.0, 1.0)) shape.box(Gloss, LinearColor(0.12, 0.035, 0.02), side * 1.45 - 0.05, 1.2, -1.9, side * 1.45 + 0.05, 3.5, 1.9)
      case Open =>
        shape.box(Matte, dark, -1.4, 0.9, -half, 1.4, 1.15, half)
        for (side <- Array(-1.0, 1.0)) {
          shape.box(Gloss, rust, side * 1.44 - 0.06, 1.15, -half, side * 1.44 + 0.06, 3.3, half)
          shape.box(Gloss, rust, -1.44, 1.15, side * half - 0.06, 1.44, 3.3, side * half + 0.06)
          for (k <- -4 to 4) shape.box(Gloss, rust, side * 1.52 - 0.05, 1.15, k * half / 4.5 - 0.08, side * 1.52 + 0.05, 3.3, k * half / 4.5 + 0.08)
        }
        shape.box(Matte, LinearColor(0.05, 0.045, 0.04), -1.38, 1.15, -half, 1.38, 2.75, half)
      case Containers =>
        shape.box(Matte, dark, -1.3, 0.9, -half, 1.3, 1.15, half)
        shape.box(Gloss, LinearColor(0.03, 0.09, 0.2), -1.22, 1.17, 0.15, 1.22, 3.76, 6.25)
        shape.box(Gloss, LinearColor(0.35, 0.09, 0.02), -1.22, 1.17, -6.0, 1.22, 3.76, 0.05)
        shape.box(Gloss, LinearColor(0.1, 0.13, 0.1), -1.22, 1.17, 6.35, 1.22, 3.76, 9.4)
        shape.box(Gloss, LinearColor(0.4, 0.38, 0.34), -1.22, 1.17, -9.4, 1.22, 3.76, -6.1)
      case Engine =>
        val paint = LinearColor(0.32, 0.025, 0.02)
        body(shape, profile(1.5, 0.95, 3.5, 4.1), paint, Gloss, -half, half)
        band(shape, LinearColor(0.4, 0.38, 0.35), 1.45, 1.75, -half, half)
        for (side <- Array(-1.0, 1.0)) {
          for (z <- Array(-half + 1.6, half - 1.6)) pane(shape, side, z, 0.5)
          for (k <- -2 to 2) shape.box(Matte, dark, side * 1.5 - 0.02, 2.3, k * 2.2 - 0.7, side * 1.5 + 0.02, 3.1, k * 2.2 + 0.7)
        }
        for (z <- Array(-half, half)) face(shape, z, isLit = z > 0)
        for (k <- Array(-4.8, 4.8)) {
          shape.box(Metal, steel, -0.9, 4.5, k - 0.1, 0.9, 4.58, k + 0.1)
          for (side <- Array(-0.6, 0.6)) shape.bar(Metal, steel, Pga3dPoint(side, 4.1, k - 0.8), Pga3dPoint(side, 4.52, k), 0.05)
        }
        shape.box(Matte, dark, -0.8, 4.1, -3, 0.8, 4.4, 3)
      case Coach =>
        body(shape, profile(1.5, 0.95, 3.45, 4.15), LinearColor(0.2, 0.21, 0.22), Gloss, -half, half)
        band(shape, LinearColor(0.32, 0.025, 0.02), 1.35, 1.62, -half, half)
        for (side <- Array(-1.0, 1.0); k <- -5 to 5) pane(shape, side, k * 1.85, 0.62)
      case SuburbHead | SuburbMiddle | SuburbTail =>
        val white = LinearColor(0.5, 0.51, 0.52)
        val blue = LinearColor(0.02, 0.07, 0.24)
        val (back, front) = (if (this == SuburbTail) -half + 0.9 else -half, if (this == SuburbHead) half - 0.9 else half)
        body(shape, profile(1.5, 0.9, 3.45, 4.05), white, Gloss, back, front)
        band(shape, blue, 1.1, 1.75, back, front)
        for (side <- Array(-1.0, 1.0)) {
          for (k <- -4 to 4 if k != -2 && k != 2) pane(shape, side, k * 1.95, 0.75)
          for (k <- Array(-2, 2)) shape.box(Gloss, blue, side * 1.51 - 0.03, 1.05, k * 1.95 - 0.7, side * 1.51 + 0.03, 3.2, k * 1.95 + 0.7)
        }
        if (this != SuburbMiddle) nose(shape, if (this == SuburbHead) 1.0 else -1.0, half, LinearColor(0.32, 0.025, 0.02))
    }
    shape.mesh(this.toString)
  }
}


private object WagonShape {
  import ThingFinish.*

  private val dark = LinearColor(0.02, 0.02, 0.021)
  private val steel = LinearColor(0.12, 0.12, 0.12)
  private val rust = LinearColor(0.11, 0.045, 0.025)
  private val glass = LinearColor(0.006, 0.008, 0.01)

  /** half of a section from below to above, then the other half: walls that go over into a roof */
  private def profile(half: Double, low: Double, eaves: Double, top: Double): Array[Pga3dPoint] = {
    val right = Array(Pga3dPoint(half, low, 0), Pga3dPoint(half, eaves, 0), Pga3dPoint(half * 0.8, eaves + (top - eaves) * 0.62, 0), Pga3dPoint(half * 0.4, top, 0))
    right ++ right.reverse.map(at => Pga3dPoint(-at.x, at.y, 0))
  }

  /** a section drawn along z, closed at both ends; from the eaves up it is dull */
  private def body(shape: ThingShape, section: Array[Pga3dPoint], color: LinearColor, finish: ThingFinish, back: Double, front: Double): Unit = {
    val inside = Pga3dPoint(0, 2.4, (back + front) / 2)
    def at(i: Int, z: Double): Pga3dPoint = Pga3dPoint(section(i % section.length).x, section(i % section.length).y, z)
    for (i <- section.indices) {
      val isRoof = section.length == 8 && i > 0 && i < 6
      shape.face(if (isRoof) Matte else finish, if (isRoof) LinearColor(color.r * 0.4 + 0.05, color.g * 0.4 + 0.05, color.b * 0.4 + 0.05) else color, inside, at(i, back), at(i + 1, back), at(i + 1, front), at(i, front))
    }
    for (z <- Array(back, front)) shape.face(finish, color, inside, section.indices.map(at(_, z))*)
  }

  private def band(shape: ThingShape, color: LinearColor, low: Double, top: Double, back: Double, front: Double): Unit =
    for (side <- Array(-1.51, 1.51)) shape.face(Gloss, color, Pga3dPoint(0, low, 0), Pga3dPoint(side, low, back), Pga3dPoint(side, low, front), Pga3dPoint(side, top, front), Pga3dPoint(side, top, back))

  private def pane(shape: ThingShape, side: Double, z: Double, half: Double): Unit =
    shape.face(Glass, glass, Pga3dPoint(0, 2.5, z), Pga3dPoint(side * 1.515, 2.1, z - half), Pga3dPoint(side * 1.515, 2.1, z + half), Pga3dPoint(side * 1.515, 2.95, z + half), Pga3dPoint(side * 1.515, 2.95, z - half))

  /** the windscreen and the lamps of a flat front */
  private def face(shape: ThingShape, z: Double, isLit: Boolean): Unit = {
    val (out, inside) = (z + Math.signum(z) * 0.015, Pga3dPoint(0, 2.5, 0))
    shape.face(Glass, glass, inside, Pga3dPoint(-1.25, 2.35, out), Pga3dPoint(1.25, 2.35, out), Pga3dPoint(1.15, 3.3, out), Pga3dPoint(-1.15, 3.3, out))
    for (side <- Array(-1.0, 1.0)) lamp(shape, side * 1.05, 1.35, out, isLit)
  }

  private def lamp(shape: ThingShape, x: Double, y: Double, z: Double, isLit: Boolean): Unit = {
    val (finish, color) = if (isLit) (HeadLight, LinearColor(0.85, 0.85, 0.8)) else (TailLight, LinearColor(0.4, 0.01, 0.01))
    shape.face(finish, color, Pga3dPoint(x, y, 0), Pga3dPoint(x - 0.13, y - 0.1, z), Pga3dPoint(x + 0.13, y - 0.1, z), Pga3dPoint(x + 0.13, y + 0.1, z), Pga3dPoint(x - 0.13, y + 0.1, z))
  }

  /** the end that looks out leans back over the last 0.9 m
   *
   * @param way 1 for a head, -1 for a tail */
  private def nose(shape: ThingShape, way: Double, half: Double, color: LinearColor): Unit = {
    val (foot, out) = (way * (half - 0.9), way * half)
    val inside = Pga3dPoint(0, 2.0, foot)
    def at(x: Double, y: Double, z: Double): Pga3dPoint = Pga3dPoint(x, y, z)
    for (side <- Array(-1.0, 1.0)) {
      shape.face(Gloss, color, inside, at(side * 1.5, 0.9, foot), at(side * 1.3, 0.9, out), at(side * 1.3, 2.1, out), at(side * 1.5, 2.1, foot))
      shape.face(Gloss, color, inside, at(side * 1.5, 2.1, foot), at(side * 1.3, 2.1, out), at(side * 1.2, 3.45, foot + way * 0.25), at(side * 1.5, 3.45, foot))
      shape.face(Matte, dark, inside, at(side * 1.5, 3.45, foot), at(side * 1.2, 3.45, foot + way * 0.25), at(side * 0.6, 4.05, foot))
      lamp(shape, side * 0.95, 1.4, out + way * 0.01, isLit = way > 0)
    }
    shape.face(Gloss, color, inside, at(-1.3, 0.9, out), at(1.3, 0.9, out), at(1.3, 2.1, out), at(-1.3, 2.1, out))
    shape.face(Glass, glass, inside, at(-1.3, 2.1, out), at(1.3, 2.1, out), at(1.2, 3.45, foot + way * 0.25), at(-1.2, 3.45, foot + way * 0.25))
    shape.face(Matte, dark, inside, at(-1.2, 3.45, foot + way * 0.25), at(1.2, 3.45, foot + way * 0.25), at(0.6, 4.05, foot), at(-0.6, 4.05, foot))
    shape.face(Matte, dark, Pga3dPoint(0, 5, foot), at(-1.5, 0.9, foot), at(1.5, 0.9, foot), at(1.3, 0.9, out), at(-1.3, 0.9, out))
  }
}
