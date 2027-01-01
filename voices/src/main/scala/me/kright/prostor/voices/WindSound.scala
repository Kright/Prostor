package me.kright.prostor.voices

/** How the air sounds that rushes by a head: as it is, that of who sits in an open car with its side windows down.
 *
 * @param levelDb   at one ear, a metre from its source, at the speed `at`, m/s, whatever the shares below; `silencer` takes some of it
 * @param from      m/s, up to which it is silent
 * @param power     of the speed over `from`, by which it grows: 2.25 is 13.5 dB for twice of it
 * @param hertz     of its rush when it is slow; 6 Hz more for each m/s
 * @param buffeting its low part, 60 Hz, beside the rush, which is 0.75: more behind a windscreen
 * @param hiss      its high part, which grows with the speed
 * @param gusts     how much it swells and falls within a second, a share
 * @param silencer  hertz: what is above is weak; 600 behind closed windows */
final case class WindSound(levelDb: Double = 91.5, from: Double = 0, at: Double = 27.8, power: Double = 2.25, hertz: Double = 250, buffeting: Double = 8, hiss: Double = 1,
                           gusts: Double = 0.18, silencer: Double = 2000) derives CanEqual, SoundNumbers {
  require(levelDb <= 160 && from >= 0 && at >= from + 1 && at <= 1000 && power >= 0 && power <= 8, s"up to 160 dB, a speed `at` 1 m/s over `from` at least, a power of 0 to 8, not $levelDb, $from, $at, $power")
  require(hertz >= 10 && hertz <= 8000 && buffeting >= 0 && buffeting <= 100 && hiss >= 0 && hiss <= 100 && gusts >= 0 && gusts <= 1 && silencer >= 50 && silencer <= 1e6, s"a rush of 10 to 8000 Hz, shares of 0 to 100, gusts of 0 to 1, a silencer from 50 Hz on, not $hertz, $buffeting, $hiss, $gusts, $silencer")
}
