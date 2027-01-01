package me.kright.prostor.scenery.green

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.importer.ModelSource
import me.kright.prostor.loading.{PartFile, PartThing}
import me.kright.prostor.model.*
import me.kright.prostor.region.RegionSolid
import me.kright.prostor.region.surface.Sheet
import me.kright.prostor.scene.MaterialType

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** The dark on the ground around what stands on it: a soft patch.
 * It is a marking as light as a street, on which no light of the sky falls: over a street it takes the light of the sky away and leaves that of the sun and of lamps, whose shadows are there already.
 *
 * @param halfX    metres, of what touches the ground or is close to it
 * @param darkest  share of the light of the sky that it takes at the most
 * @param isJoined whether another piece goes on at the front, and at the back: there it ends as cut off */
final case class ContactShade(halfX: Double, halfZ: Double, darkest: Double = 0.9, isJoined: (front: Boolean, back: Boolean) = (front = false, back = false)) {
  import ContactShade.*

  /** of its own, for what stands: [[ContactShade.under]] */
  val source: ModelSource = ModelSource(s"prostor-city/shade/$halfX $halfZ $darkest $isJoined", version = 1)(_ => Model(Node(name, parts = ArraySeq(part))))

  /** of the model of what moves */
  def part(using Arena): MeshPart = {
    // a thin thing takes less of the sky than a wide one, and nearer to it
    val unit = Math.max(1.1 * Math.min(halfX, halfZ), 0.25)
    val out = reach * unit
    val sheet = new Sheet(0, 0)
    val rows = for ((side, joined) <- Array(-1 -> isJoined.back, 0 -> false, 1 -> isJoined.front)) yield {
      val z = side * (halfZ + (if (joined) 0 else out))
      Array(-1, 0, 1).map(aside => sheet.vertex(aside * (halfX + out), lift, z, Pga3dVector(0, 1, 0), u = (Math.abs(aside) * (halfX + out) - halfX) / unit, v = ((if (joined) 0 else Math.abs(z)) - halfZ) / unit, LinearColor.white))
    }
    for (row <- 0 until 2; column <- 0 until 2) {
      val (a, b, c, d) = (rows(row)(column), rows(row + 1)(column), rows(row + 1)(column + 1), rows(row)(column + 1))
      sheet.triangle(a, b, c)
      sheet.triangle(a, c, d)
    }
    val material = Material(name, MaterialState.Marking(4), baseColor = color, roughness = 0.9, diffuseRoughness = 0.8, slot = MaterialSlot(name, Map("darkest" -> darkest), Map.empty))
    MeshPart(sheet.mesh(name), material, limits = LodLimits(most = 1))
  }
}


object ContactShade {
  /** of its models too */
  val name = "city contact shade"

  /** metres from the eye to where it is less than a few pixels */
  inline val seenTo = 220.0

  /** `uv`: how far beyond the sides of the thing, as shares of its width, below 0 under it */
  val materialType: MaterialType[ContactShadeOwn] = MaterialType(name, s"""
    Surface surface(SurfacePoint at, MaterialRow row, ContactShadeOwn own) {
      Surface s = standardSurface(at, row);
      float far = length(max(at.uv, 0.0)) + min(max(at.uv.x, at.uv.y), 0.0);
      // of the sky over a place before a wall as high as wide; under the thing it goes on to nearly nothing
      float taken = far < 0.0 ? 1.0 - 0.5 * exp(far / 0.3) : (0.5 - 0.5 * far / sqrt(far * far + 1.0)) * (1.0 - smoothstep(0.3 * $reach, $reach, far));
      float pixel = min(length(dFdx(at.uv)), length(dFdy(at.uv)));
      s.alpha = taken * own.darkest * (1.0 - smoothstep(0.25, 0.6, pixel));
      s.occlusion = 0.0;
      return s;
    }""") { (slot, _) => ContactShadeOwn(slot.numbers("darkest").toFloat) }

  /** how far it goes, in shares of the width */
  private inline def reach = 2.2
  /** as asphalt, and little less than stones: only the light of the sun and of lamps on it is seen */
  private val color = LinearColor(0.075, 0.075, 0.074)
  /** metres over the ground, which is not quite flat */
  private inline val lift = 0.02

  private lazy val ofStanding: ArraySeq[(thing: ModelSource, shade: ContactShade, height: Double)] =
    CarShape.standing.map(shape => (thing = shape.source, shade = shape.shade, height = shape.stations.map(_.roof).max)) ++
      WagonShape.values.map(shape => (thing = shape.source, shade = shape.shade, height = 4.0)) ++
      StreetThing.values.flatMap(thing => Option(thing.shade).map(shade => (thing = thing.source, shade = shade, height = thing.height)))

  /** for a cell near the eye */
  def under(standings: Standings): ArraySeq[PartThing] =
    for (known <- ofStanding; places = standings.placesOf(known.thing) if places.nonEmpty) yield PartFile(known.shade.source, FlatArray.from(places))

  /** the same things as round ones: of one that is long some in a row */
  def solids(standings: Standings): ArraySeq[RegionSolid] =
    for (known <- ofStanding; place <- standings.placesOf(known.thing); middle <- circles(known.shade)) yield
      RegionSolid(place(middle), radius = Math.min(known.shade.halfX, known.shade.halfZ) * place.scale, height = known.height * place.scale)

  private def circles(shade: ContactShade): ArraySeq[Pga3dPoint] = {
    val (radius, half) = (Math.min(shade.halfX, shade.halfZ), Math.max(shade.halfX, shade.halfZ))
    // no farther from each other than a radius: between two the side falls back by an eighth of it
    val steps = Math.ceil(2 * (half - radius) / radius - 1e-9).toInt
    ArraySeq.tabulate(steps + 1) { i =>
      val along = if (steps == 0) 0.0 else (half - radius) * (2.0 * i / steps - 1)
      if (shade.halfX > shade.halfZ) Pga3dPoint(along, 0, 0) else Pga3dPoint(0, 0, along)
    }
  }
}
