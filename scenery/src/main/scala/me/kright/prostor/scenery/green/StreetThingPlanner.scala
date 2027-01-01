package me.kright.prostor.scenery.green

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.model.Placement
import me.kright.prostor.region.site.{AlongLine, CellSite, Chance}
import me.kright.prostor.region.traffic.{StreetLanes, TrafficPiece}
import me.kright.prostor.region.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Lamps, benches, signs, graves: where the map has them, and where a town would have them if the map is silent. */
final class StreetThingPlanner(site: CellSite, trees: ArraySeq[StandingTree], isLeftHand: Boolean) {
  import StreetThing.*
  import site.{plan, use}

  /** those that are seen from afar: [[StreetThing.isLarge]] */
  val large: Standings = new Standings
  val small: Standings = new Standings
  private val lamps = new CrownGrid(plan.square)
  /** metres along the street that a lamp gives way to trees */
  private val shifts = Array(0.0, 2.5, -2.5, 5, -5)
  /** what shines of them, as points */
  private val heads = new CrownGrid(plan.square)
  private val things = new CrownGrid(plan.square)
  private val crowns: CrownGrid = {
    val grid = new CrownGrid(plan.square)
    for (tree <- trees if !tree.tree.isBush) grid.add(tree.place, tree.crownRadius)
    grid
  }

  private val ofNodes: mutable.LongMap[(street: Street, point: Int)] = {
    val found = mutable.LongMap.empty[(street: Street, point: Int)]
    for (street <- plan.streets if street.kind.isForCars; i <- street.nodes.indices) if (!found.contains(street.nodes(i))) found(street.nodes(i)) = (street = street, point = i)
    found
  }

  /** what of the streets is no ground */
  private val bridges: ArraySeq[TrafficPiece] =
    for (street <- plan.streets if plan.decks.carries(street); i <- street.nodes.indices.init; (from, to) = (street.nodes(i), street.nodes(i + 1)) if plan.decks.spanOf(from, to) != null) yield {
      val line = new GroundLine(FlatArray(street.line.points(i), street.line.points(i + 1)))
      new TrafficPiece(street, from, to, line.points(0), line.points(1), StreetLanes.none, sunk = 0, speed = 0, deck = plan.decks.line(line, Array(from, to)))
    }
  /** streets that are */
  private val ground: ArraySeq[Street] = plan.streets.filter(street => !street.isTunnel && !plan.decks.carries(street))
  plan.spots.foreach(addSpot)
  bridges.foreach(addLampsOfBridge)
  for (street <- ground if !street.isPassage) {
    addLamps(street)
    if (street.kind == StreetKind.Footway || street.kind == StreetKind.Pedestrian) addBenches(street)
    if (street.kind == StreetKind.Pedestrian) addCafes(street.line, street.width)
  }
  plan.areas.foreach(addToArea)
  for (water <- plan.waters if water.isFountain) addJets(water)
  for (row <- plan.rows if row.kind == RowKind.Hedge) addHedge(row)

  /** metres to what shines of the nearest lamp, along the ground */
  def toLamp(place: GroundPoint): Double = heads.room(place)

  def lampCount: Int = StreetThing.values.filter(_.lampHeight > 0).map(thing => large.placesOf(thing.source).size).sum

  private def add(thing: StreetThing, place: GroundPoint, yaw: Double, room: Double, scale: Double = 1): Unit = {
    things.add(place, room)
    if (thing.lampHeight > 0) heads.add(place + CellSite.wayOf(yaw) * thing.lampAhead, 0)
    (if (thing.isLarge) large else small).add(thing.source, site.standing(place, yaw, scale))
  }

  private def isRoom(place: GroundPoint, room: Double, toHouse: Double): Boolean =
    site.contains(place) && !things.isNear(place, room) && use.houses.metres(place) > toHouse && use.roads.metres(place) > 0.2 && use.water.metres(place) > room + 0.3 && use.rails.metres(place) > room + 1.2

  private def addSpot(spot: RegionSpot): Unit = {
    def towards(within: Double, isWanted: Street => Boolean = _ => true): Double = {
      if (!spot.heading.isNaN) CellSite.yawOf(GroundPoint.ofCompass(spot.heading)) else {
        val near = site.streetNear(spot.place, within, isWanted)
        if (near == null) 2 * Math.PI * Chance.at(spot.place, "yaw") else if ((near.at - spot.place).length < 0.3) CellSite.yawOf(near.way.right) else CellSite.yawOf(near.at - spot.place)
      }
    }

    /** moved to where it hinders nobody */
    def put(thing: StreetThing, radius: Double, toHouse: Double, yaw: => Double, scale: Double = 1): Unit = {
      val deck = deckAt(spot.place)
      if (deck != null) {
        val place = atParapet(spot.place, deck)
        if (place != null) {
          if (thing.lampHeight > 0) heads.add(place, 0)
          (if (thing.isLarge) large else small).add(thing.source, Placement.at(place.x, deck.deckHeight(place), place.z, yaw, scale))
        }
        return
      }
      val place = if (use.houses.metres(spot.place) > toHouse && use.roads.metres(spot.place) > 0.1 && use.water.metres(spot.place) > radius) spot.place else site.freeNear(spot.place, 0.2, toHouse, within = 5)
      if (place != null && site.contains(place)) add(thing, place, yaw, radius, scale)
    }

    spot.kind match {
      case SpotKind.Lamp =>
        val near = site.streetNear(spot.place, 14, _.kind.isForCars)
        lamps.add(spot.place, 10)
        val isOld = near == null || near.street.surface == StreetSurface.Sett || near.street.kind == StreetKind.LivingStreet || near.street.kind == StreetKind.Service
        put(if (isOld) Lantern else StreetLamp, 0.3, 0.3, if (near == null) 0 else CellSite.yawOf(near.at - spot.place))
      case SpotKind.TrafficLight => addAtNode(TrafficLight, spot)
      case SpotKind.StopSign => addAtNode(StopSign, spot)
      case SpotKind.BusStop | SpotKind.TramStop =>
        put(BusSign, 0.4, 0.3, towards(20, _.kind.isForCars))
        val told = spot.hasShelter
        if (if (told == null) Chance.at(spot.place, "shelter") < 0.35 else told) {
          val near = site.streetNear(spot.place, 15, _.kind.isForCars)
          if (near != null && (near.at - spot.place).length > 0.5) {
            val away = (spot.place - near.at) * (1 / (spot.place - near.at).length)
            val place = near.at + away * (near.street.width / 2 + 2.4) + near.way * 3.5
            if (isRoom(place, 2.0, toHouse = 1.4)) add(BusShelter, place, CellSite.yawOf(away * -1), 2.2)
          }
        }
      case SpotKind.Bench => put(Bench, 0.7, 0.5, towards(25))
      case SpotKind.WasteBasket => put(Bin, 0.3, 0.3, 0)
      case SpotKind.Bollard => if (use.houses.metres(spot.place) > 0.1 && use.water.metres(spot.place) > 0.3 && use.roads.metres(spot.place) > 0.1) add(Bollard, spot.place, 0, 0.2)
      case SpotKind.Fountain =>
        // of a basin that the map has as water only the middle is missing
        if (use.water.metres(spot.place) > 2.6) put(Fountain, 2.0, 3, 0, scale = 0.6 + 0.4 * Chance.at(spot.place, "size"))
      case SpotKind.Monument => put(Statue, 1.0, 1.4, towards(40), scale = 0.7 + 0.4 * Chance.at(spot.place, "size"))
      case SpotKind.Flagpole => put(Flagpole, 0.3, 0.3, 0)
      case SpotKind.BicycleParking => put(BicycleRack, 1.4, 0.9, towards(20) + Math.PI / 2)
      case SpotKind.Kiosk => put(Kiosk, 1.7, 1.8, 0)
      case SpotKind.Shelter => put(BusShelter, 2.1, 1.4, towards(20))
      case SpotKind.SubwayEntrance => put(Entrance, 2.8, 0.5, towards(30, _.kind.isForCars) + Math.PI / 2)
      case _ =>
    }
  }

  /** at both sides of a street, each for who comes towards it */
  private def addAtNode(thing: StreetThing, spot: RegionSpot): Unit = for (found <- ofNodes.get(spot.id)) {
    val (street, i) = (found.street, found.point)
    val points = street.line.points
    val way = points(Math.min(i + 1, points.size - 1)) - points(Math.max(i - 1, 0))
    val ahead = way * (1 / Math.max(way.length, 1e-6))
    val nearSide = if (isLeftHand) -1 else 1
    for (isForward <- Array(true, false) if (isForward && spot.direction != LineDirection.Backward) || (!isForward && !street.isOneWay && spot.direction != LineDirection.Forward)) {
      val (of, sign) = (if (isForward) ahead else ahead * -1, nearSide)
      val place = spot.place + of.right * (sign * (street.width / 2 + 0.7)) - of * 1.5
      if (isRoom(place, 0.3, toHouse = 0.3)) add(thing, place, CellSite.yawOf(of * -1), 0.4)
    }
  }

  private def lampsOf(street: Street): (thing: StreetThing, step: Double, aside: Double) | Null = {
    val isOld = street.surface == StreetSurface.Sett || street.surface == StreetSurface.PavingStones && street.kind.isForCars
    street.kind match {
      case StreetKind.Motorway | StreetKind.Trunk | StreetKind.Primary | StreetKind.Secondary => (thing = if (isOld) Lantern else StreetLamp, step = 26.0, aside = 0.8)
      case StreetKind.Tertiary | StreetKind.Residential => (thing = if (isOld) Lantern else StreetLamp, step = 28.0, aside = 0.8)
      case StreetKind.LivingStreet => (thing = Lantern, step = 24.0, aside = 0.6)
      case StreetKind.Pedestrian => (thing = Lantern, step = 24.0, aside = 0.4)
      case StreetKind.Steps => (thing = Lantern, step = 22.0, aside = 0.4)
      case StreetKind.Footway if plan.decks.carries(street) => (thing = Lantern, step = 26.0, aside = 0.4)
      case StreetKind.Footway => use.areaAt(street.line.points(street.line.points.size / 2)) match {
        case AreaKind.Park => (thing = Lantern, step = 34.0, aside = 0.6)
        case AreaKind.Garden | AreaKind.Square | AreaKind.Pier => (thing = Lantern, step = 28.0, aside = 0.6)
        case AreaKind.Residential | AreaKind.Commercial => (thing = Lantern, step = 45.0, aside = 0.6)
        case _ => null
      }
      case _ => null
    }
  }

  /** the bridge that a thing at such a place stands on */
  private def deckAt(place: GroundPoint): TrafficPiece | Null = bridges.find(piece => piece.metresTo(place) < piece.street.width / 2 + 1.5).orNull

  /** metres from the middle of a bridge to what stands at its parapet, or between its pavement and its lanes */
  private def toParapet(street: Street): Double = street.width / 2 + (if (!street.kind.isForCars) -0.35 else if (street.sidewalk == StreetSides.None) 0.2 else 0.45)

  /** Out of the lanes of a bridge, to the nearer side of them or to the other one; null where neither is free of lanes and tracks. */
  private def atParapet(place: GroundPoint, deck: TrafficPiece): GroundPoint | Null = {
    if (!isInLanes(place, deck.deckHeight(place))) return place

    val sides = for (piece <- bridges if piece.street.kind.isForCars && piece.street.layer == deck.street.layer && piece.metresTo(place) < piece.street.width / 2; side <- Array(1, -1)) yield {
      val on = place.nearestOn(piece.a, piece.b)
      on + (piece.b - piece.a).right * (side * toParapet(piece.street) / piece.length)
    }
    sides.filter(at => isBesideLanes(at, deck.deckHeight(at))).minByOption(at => (at - place).length).orNull
  }

  /** neither in lanes nor between them and a track that is paved like them */
  private def isBesideLanes(at: GroundPoint, height: Double): Boolean = !isInLanes(at, height) && use.rails.metres(at) > 1.8

  /** whether cars go there, on the ground or on a deck, as high as that */
  private def isInLanes(at: GroundPoint, height: Double): Boolean = {
    def isIn(street: Street, metres: Double, surface: => Double): Boolean = street.kind.isForCars && metres < street.width / 2 && Math.abs(surface - height) < 0.5
    bridges.exists(piece => isIn(piece.street, piece.metresTo(at), piece.deckHeight(at))) ||
      ground.exists(street => isIn(street, AlongLine.nearest(street.line, at).metres, plan.heights.land(at.x, at.z)))
  }

  /** at the parapets, on both sides */
  private def addLampsOfBridge(piece: TrafficPiece): Unit = {
    val (street, from, to) = (piece.street, piece.a, piece.b)
    val told = lampsOf(street)
    val hasPavement = street.sidewalk.hasRight || street.sidewalk.hasLeft
    if (told != null && piece.length > 8) {
      val count = Math.max(1, Math.round(piece.length / told.step).toInt)
      val way = (to - from) * (1 / Math.max(piece.length, 0.01))
      val sides = if (!street.kind.isForCars || !hasPavement || street.sidewalk == StreetSides.Both) Array(-1.0, 1.0) else if (street.sidewalk.hasRight) Array(1.0) else Array(-1.0)
      // for feet on both sides
      val room = if (street.kind.isForCars) 9.0 else 4.0
      for (k <- 0 until count; side <- sides) {
        val on = from + (to - from) * ((k + 0.5) / count)
        val at = on + way.right * (side * toParapet(street))
        if (site.contains(at) && !lamps.isNear(at, room) && isBesideLanes(at, piece.deckHeight(on))) {
          lamps.add(at, room)
          large.add(told.thing.source, Placement.at(at.x, piece.deckHeight(on), at.z, CellSite.yawOf(on - at)))
        }
      }
    }
  }

  private def addLamps(street: Street): Unit = {
    val told = lampsOf(street)
    if (told == null) return

    val (thing, step, aside) = told
    AlongLine.every(street.line, from = 6 + 6 * Chance.of(street.id, "first lamp"), step) { (along, on, way) =>
      // one side, then the other
      val side = if (Math.round(along / step) % 2 == 0) 1.0 else -1.0
      def place(side: Double, along: Double = 0): GroundPoint = on + way * along + way.right * (side * (street.width / 2 + aside))
      def isGood(at: GroundPoint): Boolean = isRoom(at, 0.3, toHouse = 0.3) && !lamps.isNear(at, 9)
      // where the trees leave the most room, or it shines into their leaves
      def room(along: Double): Double = Math.min(crowns.room(place(side, along) - way.right * (side * thing.lampAhead)), 3.0) - 0.02 * Math.abs(along)
      val between = shifts.filter(shift => isGood(place(side, shift))).maxByOption(room)
      val at = if (between.nonEmpty) place(side, between.get) else place(-side)
      if (isGood(at)) {
        lamps.add(at, 9)
        add(thing, at, CellSite.yawOf(on - at), 0.4)
      }
      else if (step < 30) addAtWall(on, way.right * side, street.width / 2)
    }
  }

  /** where the pavement is narrow lanterns hang on houses */
  private def addAtWall(on: GroundPoint, aside: GroundPoint, from: Double): Unit = {
    var far = from
    while (far < from + 4 && use.houses.metres(on + aside * far) > 0) far += 0.25
    val at = on + aside * (far - 0.35)
    if (far < from + 4 && site.contains(at) && !lamps.isNear(at, 9)) {
      lamps.add(at, 9)
      heads.add(at, 0)
      large.add(WallLantern.source, site.standing(at, CellSite.yawOf(aside * -1)))
    }
  }

  private def addBenches(street: Street): Unit = {
    val isGreen = use.areaAt(street.line.points(street.line.points.size / 2)) match {
      case AreaKind.Park | AreaKind.Garden | AreaKind.Grass | AreaKind.Cemetery => true
      case _ => false
    }
    if (isGreen || street.kind == StreetKind.Pedestrian) AlongLine.every(street.line, from = 9, step = 41) { (along, on, way) =>
      val side = if (Chance.at(on, "side") < 0.5) 1.0 else -1.0
      val at = on + way.right * (side * (street.width / 2 + (if (isGreen) 0.7 else -0.6)))
      if (Chance.at(on, "bench") < 0.7 && isRoom(at, 1.0, toHouse = 0.8)) {
        add(Bench, at, CellSite.yawOf(on - at), 1.0)
        val bin = at + way * 1.4
        if (Chance.at(on, "bin") < 0.5 && isRoom(bin, 0.0, toHouse = 0.4)) add(Bin, bin, 0, 0.2)
      }
    }
  }

  /** tables in groups before a house, with way left between them and the wall */
  private def addCafes(line: GroundLine, width: Double): Unit = AlongLine.every(line, from = 5, step = 3.4) { (along, on, way) =>
    val group = Math.floor(along / 24).toLong
    for (side <- Array(-1.0, 1.0)) {
      if (Chance.of(group * 7919 + Math.round(line.length * 16) + side.toLong, "cafe") < 0.22) {
        val at = on + way.right * (side * Math.max(width / 2 - 1.2, 1.8))
        val toWall = use.houses.metres(at)
        if (toWall < 6) addCafe(at, group)
      }
    }
  }

  private def addCafe(at: GroundPoint, group: Long): Unit =
    if (isRoom(at, 1.5, toHouse = 1.9) && !bridges.exists(bridge => bridge.metresTo(at) < bridge.street.width / 2 + 2)) add(if (Chance.of(group, "cloth") < 0.6) Cafe else CafeRed, at, 2 * Math.PI * Chance.at(at, "yaw"), 1.55)

  private def addToArea(area: RegionArea): Unit = area.kind match {
    case AreaKind.Square if area.wholeArea > 700 =>
      val box = area.shape.toJts.getEnvelopeInternal.nn
      // in rows along the houses around it
      eachOf(area, step = 3.5, about = "cafe") { at =>
        val toWall = use.houses.metres(at)
        val group = Math.floor(at.x / 21).toLong * 4099 + Math.floor(at.z / 21).toLong
        if (toWall > 2.2 && toWall < 9 && Chance.of(group, "square cafe") < 0.3) addCafe(at, group)
      }
      val middle = area.shape.middle
      val hasMonument = plan.spots.exists(spot => (spot.kind == SpotKind.Monument || spot.kind == SpotKind.Fountain) && area.shape.contains(spot.place.x, spot.place.z))
      if (!hasMonument && area.wholeArea > 1800 && area.shape.area > area.wholeArea * 0.7 && box.getWidth < 160 && box.getHeight < 160 && Chance.of(area.id, "monument") < 0.6 && isRoom(middle, 3, toHouse = 9) && use.paths.metres(middle) >= 0)
        add(if (Chance.of(area.id, "fountain") < 0.5) Fountain else Statue, middle, 0, 3)
    case AreaKind.Playground =>
      for ((thing, offset) <- Array(Swing -> GroundPoint(-3.2, 0.5), Slide -> GroundPoint(2.6, -0.5), Bench -> GroundPoint(0, 5))) {
        val at = area.shape.middle + offset
        if (area.shape.contains(at.x, at.z) && isRoom(at, 1.5, toHouse = 2)) add(thing, at, if (thing == Bench) Math.PI else Chance.of(area.id, "yaw") * 0.6, 1.8)
      }
    case AreaKind.Cemetery => addGraves(area)
    case AreaKind.FlowerBed => eachOf(area, step = 1.9, about = "flowers")(at => if (site.contains(at) && use.houses.metres(at) > 0.8 && use.roads.metres(at) > 0.8) small.add(FlowerBed.source, site.standing(at, 2 * Math.PI * Chance.at(at, "yaw"))))
    case _ =>
  }

  private def addJets(water: RegionWater): Unit = {
    val middle = water.shape.middle
    val radius = Math.sqrt(water.shape.area / Math.PI)
    if (radius > 1.5 && water.shape.contains(middle.x, middle.z) && site.contains(middle)) large.add(Jets.source, site.standing(middle, 0, Math.clamp(radius / 8, 0.25, 2.2)))
  }

  private def addGraves(area: RegionArea): Unit = {
    val (along, _) = ShapeAxes.of(area.shape)
    val across = along.right
    val kinds = Array(Gravestone, GraveCross, GraveSlab, GraveStele, Gravestone, GraveSlab)
    eachInRows(area, along, stepAlong = 1.7, stepAcross = 3.4) { at =>
      if (Chance.at(at, "grave") < 0.72 && use.isFree(at, radius = 0.9, toHouse = 1.5) && site.contains(at))
        small.add(kinds((Chance.at(at, "which grave") * kinds.length).toInt).source, site.standing(at, CellSite.yawOf(across), 0.85 + 0.3 * Chance.at(at, "size"), sunk = 0.03))
    }
  }

  private def addHedge(row: RegionRow): Unit = {
    val scale = Math.clamp(row.height / 1.4, 0.5, 1.8)
    AlongLine.every(row.line, from = scale, step = 2 * scale) { (_, at, way) =>
      if (site.contains(at) && use.houses.metres(at) > 0.6 && use.roads.metres(at) > 0.4 && use.paths.metres(at) > 0) large.add(Hedge.source, site.standing(at, CellSite.yawOf(way.right), scale, sunk = 0.1))
    }
  }

  private def eachOf(area: RegionArea, step: Double, about: String)(take: GroundPoint => Unit): Unit = {
    val box = area.shape.toJts.getEnvelopeInternal.nn
    for (column <- Math.ceil(box.getMinX / step).toInt to Math.floor(box.getMaxX / step).toInt; row <- Math.ceil(box.getMinY / step).toInt to Math.floor(box.getMaxY / step).toInt) {
      val corner = GroundPoint(column * step, row * step)
      val at = corner + GroundPoint(Chance.at(corner, about) - 0.5, Chance.at(corner, "beside") - 0.5) * (step * 0.2)
      if (area.shape.contains(at.x, at.z)) take(at)
    }
  }

  private def eachInRows(area: RegionArea, along: GroundPoint, stepAlong: Double, stepAcross: Double)(take: GroundPoint => Unit): Unit = {
    val across = along.right
    val box = area.shape.toJts.getEnvelopeInternal.nn
    val middle = GroundPoint((box.getMinX + box.getMaxX) / 2, (box.getMinY + box.getMaxY) / 2)
    val half = Math.hypot(box.getWidth, box.getHeight) / 2
    for (i <- -(half / stepAcross).toInt to (half / stepAcross).toInt; k <- -(half / stepAlong).toInt to (half / stepAlong).toInt) {
      val at = middle + across * (i * stepAcross) + along * (k * stepAlong)
      if (area.shape.contains(at.x, at.z)) take(at)
    }
  }
}
