package me.kright.prostor.scenery.green

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.importer.ModelSource
import me.kright.prostor.model.LinearColor
import me.kright.prostor.region.site.Chance

/** What stands in streets, squares and parks, its zero on the ground; what has a front looks along +z.
 *
 * @param lampHeight of the middle of what shines, 0 for none */
enum StreetThing(val lampHeight: Double = 0) derives CanEqual {
  /** on an arm over the carriageway, which is ahead */
  case StreetLamp extends StreetThing(lampHeight = 7.9)
  /** of an old town and of parks */
  case Lantern extends StreetThing(lampHeight = 3.75)
  /** on a bracket at a wall, which is 0.3 m behind it */
  case WallLantern extends StreetThing(lampHeight = 4.1)
  case TrafficLight, StopSign, BusSign, BusShelter, Bench, Bin, Bollard, Cafe, CafeRed, Fountain, Statue, Swing, Slide, Gravestone, GraveCross, GraveSlab, Flagpole, Kiosk, BicycleRack, Tub, Entrance, Hedge, FlowerBed, GraveStele
  /** of water, from the middle of a basin: 4 m around it */
  case Jets

  val source: ModelSource = ModelSource(s"prostor-city/thing/$this", version = 8)(_ => ThingMaterial.model(toString, shape.mesh(toString)))

  /** metres from its foot to the middle of what shines, along +z */
  def lampAhead: Double = if (this == StreetLamp) 1.6 else 0

  /** metres to which it is seen; the rest are seen to the end of their cell */
  def isLarge: Boolean = this match {
    case StreetLamp | Lantern | WallLantern | TrafficLight | BusShelter | Fountain | Jets | Statue | Kiosk | Hedge | Entrance | Flagpole | Cafe | CafeRed => true
    case _ => false
  }

  /** null for what hangs, is open, or grows out of the ground */
  def shade: ContactShade | Null = this match {
    case StreetLamp | TrafficLight | StopSign | BusSign | Flagpole => ContactShade(0.07, 0.07)
    case Lantern => ContactShade(0.15, 0.15)
    case Bollard => ContactShade(0.08, 0.08)
    case Bin => ContactShade(0.2, 0.2)
    case Tub => ContactShade(0.3, 0.3)
    case Bench => ContactShade(0.9, 0.25, darkest = 0.7)
    case Cafe | CafeRed => ContactShade(0.75, 0.75, darkest = 0.5)
    case BusShelter => ContactShade(1.9, 0.6, darkest = 0.4)
    case Kiosk => ContactShade(1.1, 1.1)
    case Statue => ContactShade(1.1, 1.1)
    case Fountain => ContactShade(2.1, 2.1)
    case _ => null
  }

  /** of what has a [[shade]], metres */
  def height: Double = this match {
    case Bollard | Bin | Bench | Tub | Cafe | CafeRed => 1
    case Statue | Fountain | Kiosk => 3.4
    case _ => 2.5
  }

  private def shape: ThingShape = {
    import ThingFinish.*
    val made = new ThingShape
    import made.*
    val zero = Pga3dPoint(0, 0, 0)
    val iron = LinearColor(0.022, 0.028, 0.027)
    val steel = LinearColor(0.22, 0.225, 0.23)
    val stone = LinearColor(0.34, 0.32, 0.28)
    val wood = LinearColor(0.17, 0.085, 0.04)
    val glow = LinearColor(1, 0.78, 0.5)
    val foam = LinearColor(0.62, 0.68, 0.7)

    def cafe(cloth: LinearColor): Unit = {
      turned(Gloss, iron, zero, 8, (0.28, 0), (0.28, 0.03), (0.03, 0.06), (0.03, 0.7), (0.42, 0.72), (0.42, 0.75), (0, 0.75))
      turned(Gloss, steel, zero, 6, (0.02, 0.75), (0.02, 2.5))
      turned(Cloth, cloth, zero, 8, (1.55, 2.05), (1.5, 2.22), (0, 2.68))
      turned(Cloth, cloth * 0.5, Pga3dPoint(0, 0, 0), 8, (0, 2.62), (1.5, 2.06))
      for (i <- 0 until 3) {
        val angle = 0.4 + 2 * Math.PI * i / 3
        val (x, z) = (0.8 * Math.sin(angle), 0.8 * Math.cos(angle))
        box(Matte, wood, x - 0.2, 0.42, z - 0.2, x + 0.2, 0.46, z + 0.2)
        for (dx <- Array(-0.18, 0.18); dz <- Array(-0.18, 0.18)) bar(Gloss, iron, Pga3dPoint(x + dx, 0, z + dz), Pga3dPoint(x + dx, 0.42, z + dz), 0.03)
        val (backX, backZ) = (x + 0.2 * Math.sin(angle), z + 0.2 * Math.cos(angle))
        val (alongX, alongZ) = (0.2 * Math.cos(angle), -0.2 * Math.sin(angle))
        sheet(Matte, wood, Pga3dPoint(backX - alongX, 0.6, backZ - alongZ), Pga3dPoint(backX + alongX, 0.6, backZ + alongZ), Pga3dPoint(backX + alongX, 0.88, backZ + alongZ), Pga3dPoint(backX - alongX, 0.88, backZ - alongZ))
      }
    }

    /** arcs of water around the middle, as far from it and as high where they begin, at the top and where they fall */
    def streams(count: Int, thickness: Double, from: (Double, Double), top: Double, to: (Double, Double)): Unit = for (i <- 0 until count) {
      val angle = 2 * Math.PI * i / count
      val (up, down) = (Math.sqrt(top - from(1)), Math.sqrt(top - to(1)))
      val places = Array.tabulate(11) { k =>
        val time = (up + down) * k / 10
        val far = from(0) + (to(0) - from(0)) * k / 10
        Pga3dPoint(far * Math.cos(angle), top - (time - up) * (time - up), far * Math.sin(angle))
      }
      for (k <- 0 until 10) bar(Cloth, foam, places(k), places(k + 1), thickness * (0.7 + 0.13 * k))
    }

    this match {
      case StreetLamp =>
        turned(Gloss, steel, zero, 14, (0.068, 0), (0.066, 1.1), (0.046, 1.16), (0.028, 8), (0, 8.02))
        bar(Gloss, steel, Pga3dPoint(0, 7.85, 0), Pga3dPoint(0, 8.05, 1.5), 0.035)
        box(Gloss, steel, -0.14, 7.98, 1.2, 0.14, 8.08, 1.95)
        box(LampGlass, glow, -0.11, 7.95, 1.3, 0.11, 7.98, 1.9)
      case Lantern =>
        turned(Gloss, iron, zero, 12, (0.17, 0), (0.17, 0.12), (0.11, 0.25), (0.10, 0.75), (0.055, 0.9), (0.036, 3.2), (0.09, 3.3), (0.04, 3.4), (0.12, 3.5))
        turned(LampGlass, glow, zero, 6, (0.12, 3.5), (0.21, 3.98))
        turned(Gloss, iron, zero, 6, (0.21, 3.98), (0.26, 3.98), (0.14, 4.14), (0.04, 4.25), (0, 4.4))
      case WallLantern =>
        bar(Gloss, iron, Pga3dPoint(0, 4.55, -0.6), Pga3dPoint(0, 4.62, 0.25), 0.02)
        bar(Gloss, iron, Pga3dPoint(0, 4.2, -0.6), Pga3dPoint(0, 4.58, -0.05), 0.015)
        turned(LampGlass, glow, Pga3dPoint(0, 0, 0.2), 6, (0.1, 4.05), (0.17, 4.42))
        turned(Gloss, iron, Pga3dPoint(0, 0, 0.2), 6, (0.17, 4.42), (0.21, 4.42), (0.1, 4.55), (0, 4.62))
      case TrafficLight =>
        turned(Gloss, iron, zero, 6, (0.06, 0), (0.05, 3.3), (0, 3.3))
        box(Gloss, iron, -0.15, 2.35, 0.05, 0.15, 3.3, 0.3)
        for ((color, y) <- Array(LinearColor(1, 0.04, 0.02) -> 3.13, LinearColor(0.12, 0.06, 0.005) -> 2.83, LinearColor(0.005, 0.06, 0.03) -> 2.53)) {
          val finish = if (color.r == 1) Signal else Glass
          face(finish, color, Pga3dPoint(0, y, 0), Array.tabulate(8)(i => Pga3dPoint(0.1 * Math.sin(i * Math.PI / 4), y + 0.1 * Math.cos(i * Math.PI / 4), 0.306))*)
        }
      case StopSign =>
        turned(Metal, steel, zero, 6, (0.035, 0), (0.035, 2.5), (0, 2.5))
        val plate = Array.tabulate(8)(i => Pga3dPoint(0.36 * Math.sin((i + 0.5) * Math.PI / 4), 2.4 + 0.36 * Math.cos((i + 0.5) * Math.PI / 4), 0.05))
        face(Gloss, LinearColor(0.45, 0.015, 0.015), Pga3dPoint(0, 2.4, 0), plate*)
        face(Matte, steel, Pga3dPoint(0, 2.4, 0.1), plate*)
        box(Gloss, LinearColor(0.7, 0.7, 0.7), -0.22, 2.34, 0.051, 0.22, 2.46, 0.055)
      case BusSign =>
        turned(Metal, steel, zero, 6, (0.04, 0), (0.04, 2.7), (0, 2.7))
        box(Gloss, LinearColor(0.02, 0.09, 0.35), -0.22, 2.2, 0.03, 0.22, 2.7, 0.07)
        box(Gloss, LinearColor(0.7, 0.7, 0.68), -0.18, 1.2, 0.04, 0.18, 1.75, 0.07)
      case BusShelter =>
        for (x <- Array(-1.9, 1.9); z <- Array(-0.65, 0.5)) box(Gloss, iron, x - 0.04, 0, z - 0.04, x + 0.04, 2.4, z + 0.04)
        box(Gloss, iron, -2.1, 2.4, -0.8, 2.1, 2.5, 0.8)
        sheet(Glass, LinearColor(0.10, 0.13, 0.13), Pga3dPoint(-1.86, 0.25, -0.65), Pga3dPoint(1.86, 0.25, -0.65), Pga3dPoint(1.86, 2.2, -0.65), Pga3dPoint(-1.86, 2.2, -0.65))
        box(Gloss, LinearColor(0.5, 0.45, 0.3), -1.95, 0.3, -0.55, -1.85, 2.1, 0.45)
        box(Matte, wood, -1.4, 0.45, -0.5, 1.0, 0.5, -0.15)
        for (x <- Array(-1.2, 0.8)) box(Gloss, iron, x, 0, -0.4, x + 0.06, 0.45, -0.25)
      case Bench =>
        for (i <- 0 until 4) box(Matte, wood, -0.9, 0.43, -0.2 + 0.11 * i, 0.9, 0.47, -0.11 + 0.11 * i)
        for (i <- 0 until 3) box(Matte, wood, -0.9, 0.56 + 0.13 * i, -0.27 - 0.03 * i, 0.9, 0.66 + 0.13 * i, -0.24 - 0.03 * i)
        for (x <- Array(-0.7, 0.65)) {
          box(Gloss, iron, x, 0, -0.24, x + 0.05, 0.43, 0.2)
          box(Gloss, iron, x, 0.43, -0.36, x + 0.05, 0.95, -0.3)
        }
      case Bin => turned(Gloss, LinearColor(0.02, 0.06, 0.035), zero, 10, (0.2, 0), (0.23, 0.05), (0.25, 0.85), (0.27, 0.87), (0.2, 0.98), (0.1, 0.98), (0.1, 0.9), (0, 0.9))
      case Bollard => turned(Gloss, iron, zero, 8, (0.09, 0), (0.07, 0.1), (0.055, 0.75), (0.08, 0.8), (0.08, 0.86), (0, 0.95))
      case Cafe => cafe(LinearColor(0.62, 0.57, 0.45))
      case CafeRed => cafe(LinearColor(0.36, 0.03, 0.025))
      case Fountain =>
        turned(Matte, stone, zero, 20, (2.7, 0), (2.7, 0.12), (2.45, 0.2), (2.4, 0.65), (2.55, 0.72), (2.5, 0.8), (2.2, 0.8), (2.15, 0.3))
        turned(Glass, LinearColor(0.02, 0.05, 0.055), zero, 20, (2.2, 0.6), (0, 0.61))
        turned(Matte, stone, zero, 10, (0.5, 0.3), (0.35, 0.9), (0.28, 1.7), (0.4, 1.8), (1.05, 2.05), (1.1, 2.2), (0.95, 2.2), (0.3, 2.1), (0.2, 2.7), (0.45, 2.95), (0.42, 3.05), (0.1, 3.1), (0.16, 3.4), (0, 3.6))
        streams(count = 10, thickness = 0.045, from = (0.42, 3.05), top = 3.12, to = (0.95, 2.2))
        streams(count = 14, thickness = 0.05, from = (1.08, 2.2), top = 2.26, to = (1.75, 0.6))
      case Jets =>
        streams(count = 9, thickness = 0.022, from = (0.05, -0.1), top = 5.4, to = (0.55, -0.1))
        streams(count = 18, thickness = 0.018, from = (0.15, -0.1), top = 4.0, to = (1.5, -0.1))
        streams(count = 36, thickness = 0.014, from = (3.7, -0.1), top = 2.0, to = (1.9, -0.1))
      case Statue =>
        box(Matte, stone, -1.1, 0, -1.1, 1.1, 0.25, 1.1)
        box(Matte, stone, -0.75, 0.25, -0.75, 0.75, 0.45, 0.75)
        box(Matte, stone, -0.6, 0.45, -0.6, 0.6, 2.1, 0.6)
        box(Matte, stone, -0.72, 2.1, -0.72, 0.72, 2.25, 0.72)
        val bronze = LinearColor(0.055, 0.075, 0.055)
        turned(Gloss, bronze, Pga3dPoint(0, 2.25, 0), 10, (0.42, 0), (0.36, 0.5), (0.26, 1.05), (0.33, 1.45), (0.27, 1.6), (0.09, 1.68), (0.09, 1.74), (0.14, 1.84), (0.12, 1.98), (0, 2.05))
        bar(Gloss, bronze, Pga3dPoint(-0.28, 3.75, 0), Pga3dPoint(-0.42, 3.25, 0.22), 0.13)
        bar(Gloss, bronze, Pga3dPoint(0.28, 3.75, 0), Pga3dPoint(0.55, 4.05, 0.35), 0.13)
      case Swing =>
        val red = LinearColor(0.45, 0.04, 0.02)
        for (x <- Array(-1.6, 1.6); z <- Array(-0.9, 0.9)) bar(Gloss, red, Pga3dPoint(x, 0, z), Pga3dPoint(x, 2.3, 0), 0.08)
        bar(Gloss, red, Pga3dPoint(-1.7, 2.3, 0), Pga3dPoint(1.7, 2.3, 0), 0.09)
        for (x <- Array(-0.75, 0.75)) {
          for (dx <- Array(-0.2, 0.2)) bar(Metal, steel, Pga3dPoint(x + dx, 0.5, 0), Pga3dPoint(x + dx, 2.3, 0), 0.02)
          box(Matte, iron, x - 0.22, 0.47, -0.1, x + 0.22, 0.51, 0.1)
        }
      case Slide =>
        val (blue, yellow) = (LinearColor(0.03, 0.12, 0.4), LinearColor(0.6, 0.35, 0.02))
        for (x <- Array(-0.4, 0.4); z <- Array(-1.2, -0.4)) bar(Gloss, blue, Pga3dPoint(x, 0, z), Pga3dPoint(x, 2.3, z), 0.08)
        box(Gloss, wood, -0.42, 1.3, -1.25, 0.42, 1.38, -0.35)
        sheet(Gloss, yellow, Pga3dPoint(-0.28, 1.38, -0.35), Pga3dPoint(0.28, 1.38, -0.35), Pga3dPoint(0.28, 0.3, 1.5), Pga3dPoint(-0.28, 0.3, 1.5))
        for (x <- Array(-0.28, 0.28)) bar(Gloss, yellow, Pga3dPoint(x, 1.5, -0.35), Pga3dPoint(x, 0.42, 1.5), 0.08)
        turned(Gloss, blue, Pga3dPoint(0, 0, -0.8), 4, (0.75, 2.3), (0, 2.9))
        for (i <- 0 until 5) bar(Gloss, blue, Pga3dPoint(-0.3, 0.25 * (i + 1), -1.45 + 0.04 * i), Pga3dPoint(0.3, 0.25 * (i + 1), -1.45 + 0.04 * i), 0.04)
      case Gravestone =>
        val outline = Array((-0.35, 0.0), (0.35, 0.0), (0.35, 0.75), (0.2, 0.95), (-0.2, 0.95), (-0.35, 0.75))
        slab(made, outline, 0.14, LinearColor(0.14, 0.14, 0.145))
        box(Matte, stone, -0.45, 0, 0.1, 0.45, 0.12, 2.0)
      case GraveCross =>
        box(Matte, stone, -0.3, 0, -0.15, 0.3, 0.3, 0.15)
        box(Matte, stone, -0.07, 0.3, -0.06, 0.07, 1.45, 0.06)
        box(Matte, stone, -0.32, 0.95, -0.055, 0.32, 1.09, 0.055)
        box(Matte, LinearColor(0.05, 0.08, 0.03), -0.4, 0, 0.2, 0.4, 0.14, 1.9)
      case GraveSlab =>
        box(Gloss, LinearColor(0.05, 0.05, 0.055), -0.5, 0, -0.1, 0.5, 0.2, 2.0)
        box(Gloss, LinearColor(0.05, 0.05, 0.055), -0.4, 0.2, -0.1, 0.4, 0.95, 0.05)
      case GraveStele => slab(made, Array((-0.28, 0.0), (0.28, 0.0), (0.24, 1.35), (0.0, 1.5), (-0.24, 1.35)), 0.2, LinearColor(0.3, 0.29, 0.26))
      case Flagpole =>
        turned(Metal, LinearColor(0.5, 0.5, 0.5), zero, 6, (0.07, 0), (0.035, 8), (0.07, 8.05), (0, 8.15))
        sheet(Cloth, LinearColor(0.5, 0.04, 0.04), Pga3dPoint(0.04, 6.7, 0), Pga3dPoint(1.0, 6.6, 0.15), Pga3dPoint(1.0, 7.8, 0.15), Pga3dPoint(0.04, 7.9, 0))
      case Kiosk =>
        turned(Gloss, LinearColor(0.03, 0.08, 0.05), zero, 8, (1.35, 0), (1.35, 0.9))
        turned(Glass, LinearColor(0.05, 0.05, 0.045), zero, 8, (1.32, 0.9), (1.32, 2.1))
        turned(Gloss, LinearColor(0.03, 0.08, 0.05), zero, 8, (1.35, 2.1), (1.7, 2.2), (1.65, 2.4), (0.5, 3.0), (0.2, 3.1), (0, 3.4))
      case BicycleRack =>
        for (i <- 0 until 4; x = i * 0.8 - 1.2) {
          bar(Metal, steel, Pga3dPoint(x, 0, -0.35), Pga3dPoint(x, 0.8, -0.3), 0.045)
          bar(Metal, steel, Pga3dPoint(x, 0.8, -0.3), Pga3dPoint(x, 0.8, 0.3), 0.045)
          bar(Metal, steel, Pga3dPoint(x, 0.8, 0.3), Pga3dPoint(x, 0, 0.35), 0.045)
        }
      case Tub =>
        turned(Matte, LinearColor(0.35, 0.16, 0.09), zero, 12, (0.32, 0), (0.42, 0.5), (0.46, 0.5), (0.46, 0.58), (0.38, 0.58), (0.36, 0.5), (0, 0.5))
        blob(made, Pga3dPoint(0, 1.0, 0), Pga3dVector(0.55, 0.6, 0.55), LinearColor(0.045, 0.085, 0.028), rings = 6, rough = 0.12)
      case Entrance =>
        for (x <- Array(-1.6, 1.6)) box(Matte, stone, x - 0.12, 0, -2.6, x + 0.12, 1.0, 2.6)
        box(Matte, stone, -1.6, 0, -2.72, 1.6, 1.0, -2.5)
        sheet(Matte, LinearColor(0.01, 0.01, 0.01), Pga3dPoint(-1.48, 0.03, -2.5), Pga3dPoint(1.48, 0.03, -2.5), Pga3dPoint(1.48, 0.03, 2.4), Pga3dPoint(-1.48, 0.03, 2.4))
        turned(Metal, steel, Pga3dPoint(1.6, 0, 2.6), 6, (0.05, 0), (0.05, 3.0), (0, 3.0))
        box(Gloss, LinearColor(0.02, 0.1, 0.45), 1.3, 3.0, 2.55, 1.9, 3.6, 2.65)
      case Hedge =>
        // its ends reach into the next one
        val green = LinearColor(0.040, 0.078, 0.026)
        val (length, sides) = (8, 9)
        def at(i: Int, k: Int): Pga3dPoint = {
          val angle = Math.PI * k / (sides - 1)
          val (across, up) = (Math.cos(angle), Math.sin(angle))
          val square = 1 / Math.max(Math.abs(across), Math.abs(up))
          val bump = 1 + 0.12 * (Chance.of(i * 31L + k, "hedge") - 0.5)
          Pga3dPoint(-1.1 + 2.2 * i / length + 0.1 * (Chance.of(i * 31L + k, "hedge along") - 0.5), 1.4 * Math.pow(square, 0.75) * up * bump, 0.45 * Math.pow(square, 0.75) * across * bump)
        }
        for (i <- 0 until length; k <- 0 until sides - 1) {
          val shade = 0.75 + 0.5 * Chance.of(i * 97L + k, "hedge shade")
          val color = green * shade
          val inside = Pga3dPoint(-1.0 + 2.2 * i / length, 0.6, 0)
          face(Leaves, color, inside, at(i, k), at(i + 1, k), at(i + 1, k + 1))
          face(Leaves, color, inside, at(i, k), at(i + 1, k + 1), at(i, k + 1))
        }
        for (i <- Array(0, length)) face(Leaves, green, Pga3dPoint(0, 0.6, 0), Array.tabulate(sides)(at(i, _))*)
      case FlowerBed =>
        for (i <- 0 until 26) {
          val (x, z) = (1.9 * (Chance.of(i, "bed x") - 0.5), 1.9 * (Chance.of(i, "bed z") - 0.5))
          val color = Array(LinearColor(0.5, 0.03, 0.03), LinearColor(0.55, 0.3, 0.02), LinearColor(0.45, 0.08, 0.3), LinearColor(0.6, 0.6, 0.55), LinearColor(0.05, 0.1, 0.03), LinearColor(0.045, 0.09, 0.025))(i % 6)
          blob(made, Pga3dPoint(x, 0.15, z), Pga3dVector(0.22, 0.2, 0.22), color, rings = 3, rough = 0.2)
        }
    }
    made
  }

  private def slab(to: ThingShape, outline: Array[(Double, Double)], thickness: Double, color: LinearColor): Unit = {
    val middle = Pga3dPoint(0, 0.4, 0)
    def at(i: Int, z: Double): Pga3dPoint = Pga3dPoint(outline(i % outline.length)(0), outline(i % outline.length)(1), z)
    for (z <- Array(-thickness / 2, thickness / 2)) to.face(ThingFinish.Matte, color, middle, outline.indices.map(at(_, z))*)
    for (i <- outline.indices) to.face(ThingFinish.Matte, color, middle, at(i, -thickness / 2), at(i + 1, -thickness / 2), at(i + 1, thickness / 2), at(i, thickness / 2))
  }

  /** a bush without a leaf of its own */
  private def blob(to: ThingShape, middle: Pga3dPoint, radii: Pga3dVector, color: LinearColor, rings: Int, rough: Double): Unit = {
    val sides = rings * 2
    def at(ring: Int, i: Int): Pga3dPoint = {
      val (down, around) = (Math.PI * ring / rings, 2 * Math.PI * (i % sides) / sides)
      val far = 1 + rough * (Chance.of(ring * 97L + (if (ring == 0 || ring == rings) 0 else i % sides), "blob") - 0.5) * 2
      middle + Pga3dVector(radii.x * Math.sin(down) * Math.sin(around), radii.y * Math.cos(down), radii.z * Math.sin(down) * Math.cos(around)) * far
    }
    for (ring <- 0 until rings; i <- 0 until sides) {
      to.face(ThingFinish.Leaves, color, middle, at(ring, i), at(ring + 1, i), at(ring + 1, i + 1))
      to.face(ThingFinish.Leaves, color, middle, at(ring, i), at(ring + 1, i + 1), at(ring, i + 1))
    }
  }
}
