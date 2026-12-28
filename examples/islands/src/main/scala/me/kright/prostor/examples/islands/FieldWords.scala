package me.kright.prostor.examples.islands

/** What helps one to take off and to land, in a line. */
object FieldWords {
  /** null where there is nothing to help with
   *
   * @param isByMouse whether the nose goes after the look */
  def of(flight: Flight, runway: Runway, throttle: Double, isByMouse: Boolean): String | Null =
    if (flight.isOnWheels) ofGround(flight, throttle, isByMouse) else ofFinal(flight, runway)

  private def ofGround(flight: Flight, throttle: Double, isByMouse: Boolean): String = {
    val speed = flight.velocity.norm
    val landing = flight.landing
    if (landing != null && landing.secondsAgo < 6) return landing.words + (if (speed > 3) "   B: brakes" else "")
    if (throttle < 0.5) return if (speed > 3) "B: brakes   Q E: steer" else "Shift: the throttle, all of it   Q E: steer   B: brakes"
    if (speed < 42) return "along the line   Q E: steer"

    if (isByMouse) "look a little higher: it lifts off" else "S: it lifts off"
  }

  private def ofFinal(flight: Flight, runway: Runway): String | Null = {
    val place = runway.placeOf(flight.position)
    val left = -runway.length / 2 - place.along
    val height = flight.position.y - runway.middle.y
    val isLinedUp = Math.abs(place.aside) < 60 + 0.2 * Math.abs(left) && flight.velocity.antiDotI(runway.ahead) > 0.8 * flight.velocity.norm
    if (!isLinedUp || left > 3000 || left < -runway.length || height > 250) return null

    if (left > 100) f"${left / 1000}%.1f km   200 km/h is right   lamps on the left: two white, two red is right"
    else if (height < 25 && flight.velocity.y < 1) "Ctrl: no throttle   the nose up slowly, let it sink"
    else null
  }
}
