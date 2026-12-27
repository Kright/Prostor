package me.kright.prostor.examples.street

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.Placement

import scala.collection.immutable.ArraySeq

/** What stands along a straight street that repeats after `period` metres, so a car may go back by one and nobody sees it. */
def repeatingStreet(period: Double): Street = new Street(ArraySeq(StreetPiece(Placement.at(0, 0, -period), 6 * period)), lawn = 0.1)

/** a [[repeatingStreet]] with its ground
 *
 * @return its lanterns */
def buildStreet(app: ProstorApp, period: Double): LoadedModel = {
  app.build("ground")(StreetModels.ground(ArraySeq(StreetPiece(Placement.at(0, 0, -period), 5 * period))))
  val street = repeatingStreet(period)
  street.roadside.build((name, places, make) => app.build(name, places)(make))
  app.load(Street.lantern, FlatArray.from(street.lanterns)).onFailure(why => println(s"${why.getMessage}; run tools/models Lantern"))
}

/** a [[Square]] that no street leaves */
def buildSquare(app: ProstorApp): Unit = {
  app.build("square")(StreetModels.square(Square.side))
  Square.roadside().build((name, places, make) => app.build(name, places)(make))
}
