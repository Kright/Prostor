package me.kright.prostor.nature

import me.kright.prostor.model.LinearColor

/** Colours of the ground, each the mean of its kind: the pictures make it lighter and darker. Where a kind begins is in the [[GroundLimits]] of the land.
 *
 * @param isSeenByRays whether polished things mirror the land: by a coarse mesh of it, some 250 m around the eye, that rays alone meet. Nothing without the rays of the app
 * @param isPlain fewer pictures and noises are read for a pixel: a square of turf is seen to repeat by who looks for it, and cliffs are smeared at their edges. For a weak card */
final case class GroundLook(grass: LinearColor = LinearColor(0.046, 0.090, 0.026), dryGrass: LinearColor = LinearColor(0.112, 0.110, 0.042), litter: LinearColor = LinearColor(0.082, 0.057, 0.030),
                            heath: LinearColor = LinearColor(0.112, 0.085, 0.058), rock: LinearColor = LinearColor(0.185, 0.170, 0.150), sand: LinearColor = LinearColor(0.340, 0.275, 0.180),
                            snow: LinearColor = LinearColor(0.80, 0.82, 0.86), dirt: LinearColor = LinearColor(0.162, 0.118, 0.075), asphalt: LinearColor = LinearColor(0.062, 0.062, 0.062),
                            isPlain: Boolean = false, isSeenByRays: Boolean = false) derives CanEqual


object GroundLook {
  /** for what lies on land that no [[Ground]] draws */
  private[nature] val usual: GroundLook = GroundLook()

  private[nature] def ownOr(own: LinearColor | Null, ofGround: LinearColor): LinearColor = if (own != null) own else ofGround
}
