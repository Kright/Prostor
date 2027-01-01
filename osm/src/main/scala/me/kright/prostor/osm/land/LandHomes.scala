package me.kright.prostor.osm.land

import me.kright.prostor.model.{CellRange, HeightMap}
import me.kright.prostor.osm.source.MapPiece
import me.kright.prostor.osm.{*, given}
import me.kright.prostor.region.*

import scala.collection.immutable.ArraySeq

/** How the built-up land around a place is built, by houses that were counted in some small squares. */
private[osm] object LandHomes {
  /** metres along a side of the square whose houses are counted */
  private val side = 400.0
  /** along a side of the land */
  private val across = 12
  /** houses a hectare where the map tells of none, as whole countries have it */
  private val usual = 7.0

  /** middles of the squares, by rows from the north */
  def sites(land: GeoBox, frame: GeoFrame): ArraySeq[GroundPoint] =
    for (row <- ArraySeq.from(0 until across); column <- 0 until across)
      yield frame.toGround(GeoPoint(land.north - (land.north - land.south) * (row + 0.5) / across, land.west + (land.east - land.west) * (column + 0.5) / across))

  def boxAround(site: GroundPoint, frame: GeoFrame): GeoBox = frame.boxesAround(site.x - side / 2, site.z - side / 2, site.x + side / 2, site.z + side / 2)(0)

  /** as a server counts them */
  def countsOf(piece: MapPiece, sites: ArraySeq[GroundPoint]): ArraySeq[Int] = {
    val counts = new Array[Int](2 * sites.length)
    for (way <- piece.ways if way.tags.contains("building"); place <- way.nodes.iterator.map(piece.place).collectFirst { case place: GroundPoint => place }) {
      val i = sites.indexWhere(site => Math.abs(site.x - place.x) < side / 2 && Math.abs(site.z - place.z) < side / 2)
      if (i >= 0) {
        counts(2 * i) += 1
        if (TagNumbers.metres(way.tags, "building:levels") >= 4 || TagNumbers.metres(way.tags, "height") >= 13) counts(2 * i + 1) += 1
      }
    }
    ArraySeq.unsafeWrapArray(counts)
  }

  /** @param counts all houses and the tall ones, by turns, of each site */
  def counted(sites: ArraySeq[GroundPoint], counts: ArraySeq[Int], areas: ArraySeq[OverviewArea], waters: ArraySeq[OverviewWater]): ArraySeq[LandHome] =
    if (counts.length != 2 * sites.length) ArraySeq.empty else {
      val (builtUp, others) = areas.partition(_.isBuiltUp)
      val elsewhere = others.map(_.shape) ++ waters.map(_.shape)

      def share(site: GroundPoint, shapes: ArraySeq[GroundShape]): Double =
        (for (x <- ArraySeq(-0.4, 0.0, 0.4); z <- ArraySeq(-0.4, 0.0, 0.4) if shapes.exists(_.contains(site.x + x * side, site.z + z * side))) yield 1).length / 9.0

      val homes = for ((site, i) <- sites.zipWithIndex) yield {
        val (houses, inTown) = (counts(2 * i), share(site, builtUp.map(_.shape)))
        val isBare = inTown <= 0.3
        // of houses in a corner of the square that is built up; on bare ground of all of it
        LandHome(site, houses / (side * side / 10_000) / (if (isBare) 1 else inTown), heightOf(if (houses == 0) 0 else counts(2 * i + 1).toDouble / houses), isBare) -> (houses > 0 && !isBare || isBare && share(site, elsewhere) < 0.5)
      }
      homes.filter(_(1)).map(_(0))
    }

  /** whether the map leaves its towns without an area */
  def isBareTown(homes: ArraySeq[LandHome]): Boolean = {
    val towns = homes.filter(_.perHectare > 3)
    towns.count(_.isBare) * 2 > towns.length
  }

  /** even between the sites; bare ones count only where towns are bare */
  def between(cells: CellRange, homes: ArraySeq[LandHome]): OverviewHomes = {
    val isBare = isBareTown(homes)
    val known = homes.filter(isBare || !_.isBare)

    def even(of: LandHome => Double, otherwise: Double): HeightMap =
      HeightMap.around(half = Math.max(cells.east - cells.west, cells.south - cells.north) / 2 + OverviewMaker.reach, cell = 500) { (x, z) =>
        val (weights, sum) = known.foldLeft((1e-3, 1e-3 * otherwise)) { case ((weights, sum), home) =>
          val kilometres = (home.at - GroundPoint(x, z)).length / 1000
          val weight = 1 / (1 + kilometres * kilometres)
          (weights + weight * weight, sum + weight * weight * of(home))
        }
        sum / weights
      }

    new OverviewHomes(even(_.perHectare, usual), even(_.height, heightOf(0)), isBare)
  }

  /** @param tall share of the houses that the map says to have four levels or more; it seldom tells of all */
  private def heightOf(tall: Double): Double = 7 + 14 * Math.min(1, tall * 1.5)
}


/** Houses where they were counted.
 *
 * @param isBare no area tells there that it is built up */
private[osm] final case class LandHome(at: GroundPoint, perHectare: Double, height: Double, isBare: Boolean) derives CanEqual
