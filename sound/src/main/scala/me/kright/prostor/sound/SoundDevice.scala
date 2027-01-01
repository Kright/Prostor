package me.kright.prostor.sound

import me.kright.prostor.natives.LwjglNatives
import me.kright.prostor.sound.device.{SdlSpeaker, SoundReserve}
import me.kright.prostor.sound.mixing.SoundPath
import org.lwjgl.sdl.SDLAudio

import java.util.concurrent.locks.LockSupport

/** The sound card, by SDL, and the only threads of this module: `sound` mixes a world and feeds the card, `sound files` decodes its streams. Both begin here and end with [[close]].
 * Without a card it goes on as if there were one, and looks for one again: [[refusal]] tells.
 *
 * @param keepSeconds of what has been played are there for [[last]]
 * @param driver      of SDL, `dummy` for a test that must stay silent; empty for the usual one of the system */
final class SoundDevice(sound: SoundWorld, keepSeconds: Double = 0, driver: String = "") extends AutoCloseable {
  require(keepSeconds >= 0 && keepSeconds <= 3600, s"0 to 3600 s that are kept, not $keepSeconds")
  LwjglNatives.load("lwjgl-sdl", classOf[SDLAudio])

  private val block = new Array[Float](2 * SoundBlock.frames)
  /** a ring with a second more than is asked for, so that what is copied is not written over meanwhile */
  private val kept = new Array[Float](if (keepSeconds == 0) 0 else ((keepSeconds + 1) / SoundBlock.seconds).toInt * block.length)
  @volatile private var keptBlocks = 0L
  @volatile private var isClosing = false
  private val (tables, mixer) = sound.attach(isRecorded = false)
  private val threads = try Array(start("sound", () => play()), start("sound files", () => decode())) catch { case e: Throwable =>
    isClosing = true
    sound.detach()
    throw e
  }

  /** What is wrong with the card, in words: there is none, or the usual one plays in place of that of the settings. Null if nothing is, and in the first moments. */
  def refusal: String | Null = mixer.refusal

  /** how often the card had nothing to play in the middle of a sound */
  def gaps: Long = mixer.gaps

  /** Seconds of sound that wait for the card: 0.016 with the usual one, and more, up to 0.07, while the machine is busy. */
  def queue: Double = mixer.queue

  /** of the thread that mixes: a share of the time that a block sounds */
  def load: Double = mixer.load

  /** what has been played last, for a file or a picture; from any thread */
  def last: SoundRecording = {
    require(keepSeconds > 0, "nothing is kept: new SoundDevice(sound, keepSeconds = 10)")
    val end = keptBlocks
    val blocks = Math.min(end, (keepSeconds / SoundBlock.seconds).toLong)
    val samples = Array.tabulate(2)(ear => Array.tabulate((blocks * SoundBlock.frames).toInt) { i =>
      kept(((2 * ((end - blocks) * SoundBlock.frames + i) + ear) % kept.length).toInt)
    })
    new SoundRecording(samples(0), samples(1))
  }

  /** All fades in 20 ms, and the threads end. The world may get another device then. */
  def close(): Unit = if (!isClosing) {
    isClosing = true
    threads.foreach(LockSupport.unpark)
    threads.foreach(_.join())
    sound.detach()
  }

  private def start(name: String, body: Runnable): Thread = Thread.ofPlatform.name(name).daemon(true).start(body)

  private def decode(): Unit = while (!isClosing) {
    sound.decode()
    LockSupport.parkNanos(SoundDevice.decodeNs)
  }

  private def play(): Unit = try {
    var pauseNs = SoundDevice.firstPauseNs
    while (!isClosing) {
      val name = sound.settings.device
      val speaker = open(name)
      if (speaker != null) {
        val hasPlayed = try feed(speaker, name) finally speaker.close()
        mixer.queue = 0
        mixer.late = 0
        if (hasPlayed) pauseNs = SoundDevice.firstPauseNs
      }
      mixInSilence(name, pauseNs)
      pauseNs = Math.min(2 * pauseNs, SoundDevice.longestPauseNs)
    }
  } catch { case e: Throwable => mixer.refusal = s"the thread of sound has ended: $e" }

  private def open(name: String): SdlSpeaker | Null = {
    try {
      val isThere = name.isEmpty || SdlSpeaker.names(driver).contains(name)
      val speaker = SdlSpeaker.open(driver, if (isThere) name else "")
      mixer.refusal = if (isThere) null else s"there is no sound card \"$name\" now, the usual one plays"
      speaker
    } catch { case e: IllegalStateException =>
      mixer.refusal = String.valueOf(e.getMessage)
      null
    }
  }

  /** as long as this card is wanted and takes what it gets
   *
   * @return whether it has taken anything */
  private def feed(speaker: SdlSpeaker, name: String): Boolean = {
    val reserve = new SoundReserve
    def wanted = speaker.period + reserve.blocks * SoundBlock.frames
    while (speaker.queued < wanted) if (!give(speaker)) return false
    speaker.start()

    var hasPlayed = false
    var before = speaker.queued
    var lookedAt = System.nanoTime()
    var takenAt = lookedAt
    var pauseNs = 0L
    while (!isClosing && sound.settings.device == name) {
      val queued = speaker.queued
      val now = System.nanoTime()
      val lateByClock = (now - lookedAt - pauseNs) * 1e-9
      if (queued < before) {
        if (hasPlayed && (now - takenAt) * 1e-9 - lateByClock > 2.0 * speaker.period / SoundBlock.rate) mixer.stops += 1
        takenAt = now
        hasPlayed = true
      } else if (now - takenAt > SoundDevice.lostNs) {
        mixer.refusal = "the sound card takes nothing"
        return hasPlayed
      }
      if (queued < 0 && mixer.buses(0).peak > SoundDevice.heard) mixer.gaps += 1
      val lateByCard = (before - queued - speaker.period).toDouble / SoundBlock.rate
      reserve.next((now - lookedAt) * 1e-9, Math.max(lateByClock, lateByCard))
      mixer.late = reserve.longest
      mixer.queue = Math.max(0, queued).toDouble / SoundBlock.rate
      lookedAt = now
      before = queued
      if (queued + SoundBlock.frames <= wanted) {
        if (!give(speaker)) return hasPlayed
        before = speaker.queued
        pauseNs = 0
      } else {
        pauseNs = SoundDevice.blockNs / 2
        LockSupport.parkNanos(pauseNs)
      }
    }
    fade(speaker)
    hasPlayed
  }

  /** Mixed for when it will be heard, less the usual queue: so one that grows, shrinks or is filled up late bends no tone. */
  private def give(speaker: SdlSpeaker): Boolean = {
    mix(ahead = (speaker.queued - speaker.period - (SoundReserve.least - 1) * SoundBlock.frames).toDouble / SoundBlock.rate)
    val isTaken = speaker.put(block)
    if (!isTaken) mixer.refusal = "the sound card has gone"
    isTaken
  }

  /** to silence, and until it has been heard */
  private def fade(speaker: SdlSpeaker): Unit = {
    mixer.isLeaving = true
    for (_ <- 0 to SoundPath.fadeBlocks) give(speaker)
    val end = System.nanoTime() + SoundDevice.fadeNs
    while (speaker.queued > 0 && System.nanoTime() - end < 0) LockSupport.parkNanos(SoundDevice.blockNs)
    mixer.isLeaving = false
  }

  /** by the clock, until it is time to look for a card again */
  private def mixInSilence(name: String, ns: Long): Unit = {
    val from = System.nanoTime()
    var blocks = 0L
    while (!isClosing && sound.settings.device == name && blocks * SoundDevice.blockNs < ns) {
      mix(ahead = 0)
      blocks += 1
      LockSupport.parkNanos(from + blocks * SoundDevice.blockNs - System.nanoTime())
    }
  }

  private def mix(ahead: Double): Unit = {
    val from = System.nanoTime()
    mixer.mix(tables.now + ahead, block)
    if (kept.length > 0) {
      System.arraycopy(block, 0, kept, (keptBlocks * block.length % kept.length).toInt, block.length)
      keptBlocks += 1
    }
    mixer.load += ((System.nanoTime() - from).toDouble / SoundDevice.blockNs - mixer.load) * 0.01
  }
}


object SoundDevice {
  private inline val blockNs = 5_333_333L
  private inline val decodeNs = 50_000_000L
  private inline val fadeNs = 150_000_000L
  /** a card that takes nothing for so long is opened again */
  private inline val lostNs = 1_000_000_000L
  private inline val firstPauseNs = 250_000_000L
  private inline val longestPauseNs = 16_000_000_000L
  /** -80 dB: a gap in silence is no gap */
  private inline val heard = 1e-4f

  /** The cards there are now, for a menu: [[SoundSettings.device]]. Some milliseconds.
   *
   * @throws IllegalStateException if there is no sound at all, in the words of SDL */
  def names(driver: String = ""): Vector[String] = {
    LwjglNatives.load("lwjgl-sdl", classOf[SDLAudio])
    SdlSpeaker.names(driver)
  }
}
