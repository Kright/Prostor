package me.kright.prostor.sky

/** Degrees, on the ecliptic of J2000, but for the first two.
 *
 * @param axis       the greater half axis, au
 * @param longitude  of the planet in the mean
 * @param perihelion its longitude
 * @param node       the longitude of the ascending one */
private[sky] final case class OrbitElements(axis: Double, eccentricity: Double, inclination: Double, longitude: Double, perihelion: Double, node: Double)
