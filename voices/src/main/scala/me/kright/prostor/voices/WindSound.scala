package me.kright.prostor.voices

/** How the air sounds that rushes by a head.
 *
 * @param levelDb   a metre from its source, at the speed `at`, m/s
 * @param from      m/s, up to which other things drown it and it is silent
 * @param power     of the speed over `from`, by which it grows: 3 is 18 dB for twice of it, as of all that stands in a wind
 * @param hertz     of its rush when it is slow; 6 Hz more for each m/s
 * @param buffeting its low part, 90 Hz, beside the rush: more behind a windscreen
 * @param hiss      its high part, which grows with the speed
 * @param gusts     how much it swells and falls within a second, a share
 * @param silencer  hertz: eddies as small as a millimetre are weak; 600 behind closed windows */
final case class WindSound(levelDb: Double = 78, from: Double = 20.8, at: Double = 37.5, power: Double = 3, hertz: Double = 250, buffeting: Double = 0.55, hiss: Double = 1,
                           gusts: Double = 0.18, silencer: Double = 3000) derives CanEqual, SoundNumbers {
  require(levelDb <= 160 && from >= 0 && at > from && at <= 1000 && power >= 0 && power <= 8, s"up to 160 dB, a speed `at` over `from`, a power of 0 to 8, not $levelDb, $from, $at, $power")
  require(hertz >= 10 && hertz <= 8000 && buffeting >= 0 && buffeting <= 100 && hiss >= 0 && hiss <= 100 && gusts >= 0 && gusts <= 1 && silencer >= 50 && silencer <= 1e6, s"a rush of 10 to 8000 Hz, shares of 0 to 100, gusts of 0 to 1, a silencer from 50 Hz on, not $hertz, $buffeting, $hiss, $gusts, $silencer")
}
