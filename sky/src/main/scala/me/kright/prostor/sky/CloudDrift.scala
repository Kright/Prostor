package me.kright.prostor.sky

/** How far the wind has carried both layers, metres. It is changed in place, for a frame allocates nothing. */
private[sky] final class CloudDrift {
  var x = 0.0
  var z = 0.0
  var highX = 0.0
  var highZ = 0.0

  def advance(seconds: Double, clouds: Clouds): Unit = {
    x += clouds.wind.x * seconds
    z += clouds.wind.z * seconds
    highX += clouds.high.wind.x * seconds
    highZ += clouds.high.wind.z * seconds
  }

  def set(other: CloudDrift): Unit = {
    x = other.x
    z = other.z
    highX = other.highX
    highZ = other.highZ
  }
}
