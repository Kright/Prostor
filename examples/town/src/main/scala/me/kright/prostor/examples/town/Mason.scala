package me.kright.prostor.examples.town

import me.kright.prostor.model.{LinearColor, Uv}

import scala.util.Random

/** Makes walls with openings, and panes in them.
 *
 * @param random numbers the rooms */
final class Mason(to: TownSurfaces, random: Random) {
  /** the wall around an opening, its sides and the pane */
  def hole(wall: Wall, coat: Coat, trim: Coat, u: Double, y: Double, toU: Double, toY: Double, opening: Opening, use: WindowUse, depth: Double, room: Int = random.nextInt(256)): Unit = {
    around(wall, coat, u, y, toU, toY, opening)
    sides(wall, trim, opening, depth)
    pane(wall, opening, use, out = -depth, room)
  }

  def around(wall: Wall, coat: Coat, u: Double, y: Double, toU: Double, toY: Double, opening: Opening): Unit = {
    val facade = to.facade
    facade.face(coat, wall.at(u, y), wall.at(opening.u, y), wall.at(opening.u, toY), wall.at(u, toY))
    facade.face(coat, wall.at(opening.toU, y), wall.at(toU, y), wall.at(toU, toY), wall.at(opening.toU, toY))
    if (opening.y > y) {
      facade.rained(coat, wall.at(opening.u, y), wall.at(opening.toU, y), wall.at(opening.toU, opening.y), wall.at(opening.u, opening.y))(corner => if (corner.y > (y + opening.y) / 2) 1 else 0)
    }
    for (((a, ofA), (b, ofB)) <- opening.top.zip(opening.top.tail)) facade.face(coat, wall.at(a, ofA), wall.at(b, ofB), wall.at(b, toY), wall.at(a, toY))
  }

  def sides(wall: Wall, coat: Coat, opening: Opening, depth: Double): Unit = {
    val edge = opening.edge
    for (((a, ofA), (b, ofB)) <- edge.zip(edge.tail) :+ (edge.last, edge.head)) {
      to.facade.face(coat, wall.at(b, ofB), wall.at(a, ofA), wall.at(a, ofA, -depth), wall.at(b, ofB, -depth))
    }
  }

  def pane(wall: Wall, opening: Opening, use: WindowUse, out: Double, room: Int = random.nextInt(256)): Unit = {
    val corners = (opening.u, opening.y) +: (opening.toU, opening.y) +: opening.top.reverse
    val (width, height) = (opening.toU - opening.u, opening.toY - opening.y)
    val window = random.nextInt(64)
    val code = LinearColor(room / 255.0, (use.ordinal * 64 + window) / 255.0, Math.min(width / WindowMaterial.widest, 1))
    to.windows.picture(code, Math.min(height / WindowMaterial.widest, 1), corners.map((u, y) => Uv((u - opening.u) / width, (y - opening.y) / height)),
      corners.map((u, y) => wall.at(u, y, out))*)
  }

  /** a flat one around a window or a door, that stands a little before the wall */
  def frame(wall: Wall, opening: Opening, coat: Coat, width: Double): Unit = {
    val out = 0.045
    val wider = 1 + 2 * width / (opening.toU - opening.u)

    def outer(u: Double, y: Double): (Double, Double) = (opening.middle + (u - opening.middle) * wider, if (y == opening.y) y else y + width)

    val edge = opening.edge
    for (((a, ofA), (b, ofB)) <- edge.zip(edge.tail)) {
      val ((farA, ofFarA), (farB, ofFarB)) = (outer(a, ofA), outer(b, ofB))
      to.facade.face(coat, wall.at(a, ofA, out), wall.at(b, ofB, out), wall.at(farB, ofFarB, out), wall.at(farA, ofFarA, out))
      to.facade.face(coat, wall.at(farA, ofFarA, out), wall.at(farB, ofFarB, out), wall.at(farB, ofFarB), wall.at(farA, ofFarA))
    }
  }
}
