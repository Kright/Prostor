package me.kright.prostor.sky

import me.kright.gametools.pga3d.Pga3dVector

/** The way of a planet around the sun, by the rows of the table of E. M. Standish, Approximate Positions of the Planets, JPL, table 1: good
 * from 1800 to 2050.
 *
 * @param gained in a century */
private[sky] final case class Orbit(atJ2000: OrbitElements, gained: OrbitElements) {
  /** from the sun, au; x to the equinox of J2000, z to the pole of the ecliptic */
  def at(centuries: Double): Pga3dVector = {
    val eccentricity = atJ2000.eccentricity + gained.eccentricity * centuries
    val perihelion = atJ2000.perihelion + gained.perihelion * centuries
    val node = Math.toRadians(atJ2000.node + gained.node * centuries)
    val tilt = Math.toRadians(atJ2000.inclination + gained.inclination * centuries)
    val anomaly = Math.toRadians((atJ2000.longitude + gained.longitude * centuries - perihelion) % 360)

    var eccentric = anomaly + eccentricity * Math.sin(anomaly)
    // Newton for E - e sin E = M: 1e-12 after three steps at the 0.2 of Mercury
    var step = 0
    while (step < 4) {
      eccentric += (anomaly - eccentric + eccentricity * Math.sin(eccentric)) / (1 - eccentricity * Math.cos(eccentric))
      step += 1
    }
    val along = Math.cos(eccentric) - eccentricity
    val aside = Math.sqrt(1 - eccentricity * eccentricity) * Math.sin(eccentric)

    val fromNode = Math.toRadians(perihelion) - node
    val ofNode = along * Math.cos(fromNode) - aside * Math.sin(fromNode)
    val overNode = along * Math.sin(fromNode) + aside * Math.cos(fromNode)
    Pga3dVector(
      ofNode * Math.cos(node) - overNode * Math.cos(tilt) * Math.sin(node),
      ofNode * Math.sin(node) + overNode * Math.cos(tilt) * Math.cos(node),
      overNode * Math.sin(tilt)) * (atJ2000.axis + gained.axis * centuries)
  }
}
