package me.kright.prostor.sound

import me.kright.prostor.sound.mixing.{AirTable, FlatSounds, PlacedSounds, Samples, SoundTable, SourceTrack}

/** Words for who does not hear what they should. */
private[sound] object SoundReport {
  def explain(source: SoundSource, world: SoundWorld, placed: PlacedSounds, air: AirTable): String = {
    val playing = source.voice.playing
    if (source.hasEnded) return "not heard: it has ended"
    if (playing == null || (playing.owner ne placed) || !playing.sources.contains(source)) return "not heard: it is not in this world, SoundWorld.add"
    if (source.known == 0) return if (playing.age < 0) "not heard yet: SoundWorld.next comes first" else s"not heard: its place is no number, ${source.place}"

    val metres = Math.sqrt(source.distanceSquare)
    val fault = source.voice.fault
    val level = levels(source, air)
    if (world.mixer == null) return "not heard: there is no SoundDevice"
    if (source.isStopped) return "it fades: it has been stopped, or its clip is over"
    if (metres >= source.reach) return f"not heard: $metres%.0f m away, its reach is ${source.reach}%.0f m"
    val silent = silentBus(source.bus, world)
    if (silent != null) return s"not heard: the bus ${silent.name} is silent"
    if (Samples.gain(source.gain) == 0) return s"not heard: its gain is ${source.gain}"
    if (source.voice.isFailing) return s"not heard for a second each time its voice fails: $fault"
    if (world.isStanding) return s"not heard in a pause; else $level"
    if (source.slot >= 0) return s"heard: $level"

    val ears = 10 * Math.log10(playing.power)
    val quietest = world.fullScaleDb - SoundWorld.quietestDb
    if (ears <= quietest) return f"not heard: too quiet, below $quietest%.0f dB; $level"
    val louder = placed.voices.iterator.filter(_.power > playing.power).map(_.sources.size).sum
    val loudest = 10 * Math.log10(placed.voices.iterator.map(_.power).max)
    f"not heard: ${louder + 1}. of ${world.settings.heard} that are, ${loudest - ears}%.0f dB under the loudest; $level"
  }

  def of(world: SoundWorld, placed: PlacedSounds, flats: FlatSounds, air: AirTable): String = {
    val lines = Vector.newBuilder[String]
    val heard = (0 until SoundTable.sources).flatMap(slot => Option(placed.heardAt(slot)).map(_.asInstanceOf[SoundSource])).sortBy(source => -placed.powerOf(source, air))
    val all = placed.voices.iterator.map(_.sources.size).sum
    lines += s"heard ${heard.size} of $all with a place, ${flats.sounds.size} without, ${flats.sounds.count(_.isHeld)} of them held"
    for (source <- heard) lines += s"  ${source.voice.getClass.getSimpleName}: ${levels(source, air)}"

    val mixer = world.mixer
    if (mixer != null) lines += f"the mixer takes ${100 * mixer.load}%.0f %% of a core, ${1000 * mixer.queue}%.0f ms wait for the card, ${mixer.gaps} gaps" +
      (if (mixer.late == 0) "" else f"; more than at rest, for the thread of sound has come up to ${1000 * mixer.late}%.0f ms late: the machine is busy") +
      (if (mixer.stops == 0) "" else s"; ${mixer.stops} times the system itself took nothing for a while, and that breaks off too") +
      (if (mixer.refusal == null) "" else s", no card: ${mixer.refusal}")
    if (mixer == null) lines += "nobody mixes: there is no SoundDevice"
    else {
      for (bus <- world.master.all.living if !bus.isClosed) {
        val track = mixer.buses(bus.index)
        lines += f"bus ${bus.name}: peak ${SoundLevel.db(track.peak)}%.0f dB, mean ${10 * Math.log10(track.power)}%.0f dB of the full output" + faultOf(track.fault)
      }
      if (mixer.limiter.gain < 0.94) lines += f"the limiter takes ${-SoundLevel.db(mixer.limiter.gain)}%.0f dB: fullScaleDb is too low, or a volume too high"
      if (mixer.lateStreams > 0) lines += s"streams were decoded too late for ${mixer.lateStreams} blocks"
      if (mixer.spaceFault != null) lines += s"the space has failed: ${mixer.spaceFault}"
    }
    for (playing <- placed.voices if playing.voice.fault != null) lines += s"${playing.voice.getClass.getSimpleName} has failed: ${playing.voice.fault}"
    for (sound <- flats.sounds) {
      val stream = sound.stream
      if (stream != null && stream.fault != null) lines += s"a stream has failed: ${stream.fault}"
    }
    lines.result().mkString("", "\n", "\n")
  }

  private def faultOf(fault: String | Null): String = if (fault == null) "" else s", an effect has failed: $fault"

  private def levels(source: SoundSource, air: AirTable): String = {
    val metres = Math.sqrt(source.distanceSquare)
    val byDistance = SoundLevel.db(SourceTrack.edge(source.distanceSquare, source.reach) / Math.max(metres, source.radius))
    val byAir = if (source.isCarried) 0.0 else -air.air.lossDb(1000) * metres
    val byGain = SoundLevel.db(source.gain)
    val byWalls = 10 * Math.log10(source.passing)
    val bySide = 10 * Math.log10(source.towards)
    val behind = source.behind
    f"${source.levelDb + byDistance + byAir + byGain + bySide + byWalls}%.0f dB at the ears: ${source.levelDb}%.0f at a metre, $byDistance%.1f by $metres%.1f m, $byAir%.1f by the air, $byGain%.1f by its gain" +
      (if (source.directivity.isNone) "" else f", $bySide%.1f by the side it is heard from") +
      (if (behind == null) "" else f", $byWalls%.1f behind `$behind`")
  }

  private def silentBus(of: SoundBus | Null, world: SoundWorld): SoundBus | Null = {
    var bus: SoundBus | Null = if (of == null) world.outside else of.open
    while (bus != null) {
      if (Samples.gain(bus.gain) * world.settings.volume(bus.name) == 0) return bus
      bus = bus.parent
    }
    null
  }
}
