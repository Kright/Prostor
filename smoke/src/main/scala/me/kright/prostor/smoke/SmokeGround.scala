package me.kright.prostor.smoke

/** What smoke lies on. */
trait SmokeGround {
  /** m; asked for each puff 30 times a second, and once a frame for the light from below */
  def heightAt(x: Double, z: Double): Double
}


object SmokeGround {
  def level(height: Double): SmokeGround = (_, _) => height
}
