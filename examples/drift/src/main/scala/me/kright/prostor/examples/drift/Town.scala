package me.kright.prostor.examples.drift

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.examples.street.*
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.Placement

import scala.collection.immutable.ArraySeq

/** A square to slide on and a street round a block: it leaves the square towards +z, turns to the right three times and comes back from -x. All of it is as high as the road, but for the grass round it. */
object Town {
  private val bend = 21.0

  /** the street, from the square to the square */
  val pieces: ArraySeq[StreetPiece] = {
    val (outwards, beside) = (75.0, 75.0 + Square.side / 2 - bend)
    val first = StreetPiece(Placement.at(0, 0, Square.side / 2), outwards)
    val second = first.toRight(bend).straight(beside)
    val third = second.toRight(bend).straight(beside)
    ArraySeq(first, first.toRight(bend), second, second.toRight(bend), third, third.toRight(bend), third.toRight(bend).straight(outwards))
  }

  private val street = new Street(pieces, lawn = 0)
  val roadside: Roadside = Square.roadside(open = Set(2, 3)) ++ street.roadside

  val obstacles: ArraySeq[Obstacle] = {
    roadside.houses.flatten.map(Obstacle.house(_, StreetModels.plinth(HouseKind.windows))) ++
      roadside.trees.map(Obstacle.post(_, StreetModels.trunkRadius)) ++
      street.lanterns.map(Obstacle.post(_, Street.lanternFoot))
  }

  /** @return its lanterns */
  def build(app: ProstorApp): LoadedModel = {
    app.build("square")(StreetModels.square(Square.side))
    app.build("street")(StreetModels.ground(pieces, pavement = 0, lawn = 0, lawnTo = bend))
    roadside.build((name, places, make) => app.build(name, places)(make))
    app.load(Street.lantern, FlatArray.from(street.lanterns)).onFailure(why => println(s"${why.getMessage}; run tools/models Lantern"))
  }
}
