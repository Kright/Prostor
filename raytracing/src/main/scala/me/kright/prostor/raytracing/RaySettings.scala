package me.kright.prostor.raytracing

/** How [[SceneRays]] look for what is mirrored. Any of it may change between two frames; only `perPixel` from or to 0 may compile pipelines
 * that were not prepared.
 *
 * @param perPixel   rays; 0: everything mirrors the sky, nothing is recorded, and what is built stays
 * @param turns      things that a ray meets one after another: a mirror in a mirror
 * @param hasGlass   Whether rays meet what is blended, glass above all: a pane adds its light and the sky it mirrors, tints what is behind, and the ray goes
 *                   on. false: it goes through as if there were none, and panes have no structures.
 * @param metres     from the viewpoint to the sphere of a thing: what is farther no ray meets
 * @param mostRoughness what is rougher mirrors the sky: a ray is sharp
 * @param leastShare what mirrors less of the light than this mirrors the sky
 * @param trianglesAFrame Structures of meshes built in one frame, in triangles; each costs 5000 more than it has. Until that of its next
 *                   version is built a thing is drawn in the one it has. */
final case class RaySettings(perPixel: Int = 1,
                             turns: Int = 3,
                             hasGlass: Boolean = true,
                             metres: Double = 300,
                             mostRoughness: Double = 0.4,
                             leastShare: Double = 0.004,
                             trianglesAFrame: Int = 130_000) derives CanEqual {
  require(perPixel >= 0 && perPixel <= RaySettings.mostRays, s"rays: $perPixel a pixel, and they are from 0 to ${RaySettings.mostRays}")
  require(turns >= 1 && turns <= RaySettings.mostTurns, s"rays: $turns turns, and they are from 1 to ${RaySettings.mostTurns}")
  require(metres > 0 && metres < Double.PositiveInfinity, s"rays: they go $metres m")
  require(mostRoughness >= 0 && mostRoughness <= 1 && leastShare >= 0 && leastShare <= 1, s"rays: mostRoughness $mostRoughness and leastShare $leastShare are from 0 to 1")
  require(trianglesAFrame > 0, s"rays: $trianglesAFrame triangles are built a frame")
}


object RaySettings {
  /** more would take the time of many frames, and the system stops a device that does not answer */
  inline val mostRays = 64
  inline val mostTurns = 16
}
