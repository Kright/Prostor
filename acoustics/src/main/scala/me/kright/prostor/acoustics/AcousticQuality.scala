package me.kright.prostor.acoustics

/** How exact the way to the ears is.
 *
 * @param places  whose echoes are heard, each a sound or a few that are near each other
 * @param seconds of an echo by rays; after them the place rings on evenly, for as long as it does
 * @param rays    from the listener for all echoes together, seven times a second; a quarter of them goes on after the first wall, and fewer and fewer after more
 * @param mirrors near walls that are heard as mirrors at once, of all places together */
enum AcousticQuality(val places: Int, val seconds: Double, val rays: Int, val mirrors: Int) derives CanEqual {
  /** the nearest measured direction, for a weak computer */
  case Light extends AcousticQuality(places = 1, seconds = 0.7, rays = 512, mirrors = 2)
  /** the four nearest, mixed */
  case Usual extends AcousticQuality(places = 2, seconds = 1, rays = 1024, mirrors = 4)
  /** for the head as [[Usual]] */
  case Finest extends AcousticQuality(places = 3, seconds = 1.5, rays = 2048, mirrors = 6)
}
