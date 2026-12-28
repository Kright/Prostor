package me.kright.prostor.sound

/** What a player may change in a menu while the program runs.
 *
 * @param volumes by the name of a bus, 0 to 1: `master`, `outside`, `flat` and those of the game; one that is not here has 1. Half is 6 dB less
 * @param heard   sources that are mixed at once, 16 to 48: what the mixer costs hangs on it
 * @param device  the name of one of [[SoundDevice.names]]; empty for the one the system says */
final case class SoundSettings(volumes: Map[String, Double] = Map.empty, heard: Int = 32, device: String = "") derives CanEqual {
  require(heard >= 16 && heard <= 48, s"16 to 48 sources heard at once, not $heard")
  require(volumes.values.forall(volume => volume >= 0 && volume <= 1), s"volumes of 0 to 1, not $volumes")

  def volume(bus: String): Double = volumes.getOrElse(bus, 1.0)

  def withVolume(bus: String, volume: Double): SoundSettings = copy(volumes = volumes.updated(bus, volume))

  /** for a file: a line for each, `heard = 32`, `volume.music = 0.5` */
  def text: String =
    s"heard = $heard\ndevice = $device\n" + volumes.toVector.sortBy(_._1).map((bus, volume) => s"volume.$bus = $volume\n").mkString

  /** these with other values, by lines as those of [[text]]; names that are unknown are passed over */
  def changedBy(lines: String): SoundSettings =
    lines.linesIterator.map(_.split("=", 2).map(_.trim)).collect { case Array(name, value) => (name, value) }.foldLeft(this) {
      case (now, ("heard", value)) => now.copy(heard = SoundSettings.number("heard", value.toIntOption))
      case (now, ("device", value)) => now.copy(device = value)
      case (now, (s"volume.$bus", value)) => now.withVolume(bus, SoundSettings.number(s"volume.$bus", value.toDoubleOption))
      case (now, _) => now
    }
}


object SoundSettings {
  private def number[T](name: String, value: Option[T]): T = value.getOrElse(throw new IllegalArgumentException(s"settings of sound: $name is no number"))
}
