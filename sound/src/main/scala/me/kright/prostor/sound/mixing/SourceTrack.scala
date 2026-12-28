package me.kright.prostor.sound.mixing

import me.kright.gametools.pga3d.{Pga3dRotor, Pga3dVector}
import me.kright.prostor.sound.{SoundBlock, SoundSource, SoundSpace, SpaceListener}

/** The mixer's side of a source in a slot: where it was when what is heard now was sent, and so how late, loud and dull it is and from where it comes. */
private[mixing] final class SourceTrack(slot: Int, listener: SpaceListener) {
  private var run = 0
  var isHeard = false
  var voice = 0
  var output = 0
  var ring: DelayRing | Null = null
  private var source: SoundSource | Null = null
  /** 0 to 1: a source that joins a voice in the middle of its sound begins softly, 1 for one that begins with it */
  var sent = 0.0

  private val motion = new Motion(3)
  private val ahead = new Motion(3)
  private var path = new SoundPath(way = 2 * slot, listener)
  /** fades after a jump */
  private var before = new SoundPath(way = 2 * slot + 1, listener)
  private var isNew = false
  private var cuts, jumps = 0
  /** waits until `before` is free, and goes on as it went */
  private var isJumping = false
  /** the block since which `ring.places` holds; earlier it came along a straight line */
  private var known = 0L
  private val line = new Array[Double](6)
  /** samples of the way */
  private var delay = 0.0
  /** what is read as this block ends */
  private var read = 0.0
  private var isLeaving = false

  private val offset = slot * SoundTable.places

  /** takes a new run, or lets the one go that has faded */
  def follow(table: SoundTable, tables: SoundTables): Unit = {
    val told = table.sourceRuns(slot)
    if (told != 0 && told != run) {
      run = told
      path.silence()
      before.silence()
      if (table.isLeaving(slot)) {
        isHeard = false
        tables.sourcesDone.set(slot, run)
      } else {
        isHeard = true
        isNew = true
        sent = 0
        isLeaving = false
        isJumping = false
        cuts = table.cuts
        jumps = table.sourceJumps(slot)
        voice = table.sourceVoices(slot)
        output = table.sourceOutputs(slot)
        ring = table.rings(slot)
        source = table.sources(slot)
      }
    } else if (isHeard) {
      if (table.isLeaving(slot) && !isLeaving) {
        isLeaving = true
        path.leave()
      }
      if (cuts != table.cuts || jumps != table.sourceJumps(slot)) isJumping = true
      cuts = table.cuts
      jumps = table.sourceJumps(slot)
    }
  }

  /** what its voice has made, into the ring */
  def send(samples: Array[Float], at: Long): Unit = {
    val from = sent
    sent = Math.min(1.0, sent + 1.0 / SoundPath.fadeBlocks)
    ring.nn.write(samples, at, from, sent)
  }

  /** samples that a sound is on its way, as told; none for what is too far to be heard */
  def delayTold(table: SoundTable, head: Motion): Double = {
    val x = table.places(offset) - head.now(0)
    val y = table.places(offset + 1) - head.now(1)
    val z = table.places(offset + 2) - head.now(2)
    val metres = Math.sqrt(x * x + y * y + z * z)
    if (table.isCarried(slot) || metres >= table.places(offset + 8)) 0 else metres / table.air.air.speed * SoundBlock.rate
  }

  /** @param seconds since the places of the table were true
   * @param isSnap  all was silent: nothing that was is gone on with */
  def move(table: SoundTable, track: VoiceTrack, head: Motion, seconds: Double, isTableNew: Boolean, isSnap: Boolean): Unit = {
    val block = track.written / SoundBlock.frames - 1
    val isFresh = isNew || (isSnap && !isLeaving)
    val jumps = isFresh || (isJumping && !isLeaving && before.isSilent)
    if (jumps) {
      motion.jump(table.places, offset, seconds)
      ahead.jump(table.aheads, slot * SoundTable.aheads, seconds)
      known = block
      System.arraycopy(motion.now, 0, line, 0, 3)
      line(3) = table.places(offset + 3) * SoundBlock.seconds
      line(4) = table.places(offset + 4) * SoundBlock.seconds
      line(5) = table.places(offset + 5) * SoundBlock.seconds
    } else if (!isJumping) {
      motion.advance(table.places, offset, seconds, isTableNew)
      ahead.advance(table.aheads, slot * SoundTable.aheads, seconds, isTableNew)
    }
    System.arraycopy(motion.now, 0, ring.nn.places, (block % (ring.nn.size / SoundBlock.frames)).toInt * 3, 3)
    if (isLeaving || (isJumping && !jumps)) return

    val speed = table.air.air.speed / SoundBlock.rate
    val isCarried = table.isCarried(slot)
    findDelay(table, track.written, head, speed, isCarried, turns = if (jumps) 6 else 3)
    read = track.written - SincReader.ahead - delay
    if (jumps) {
      if (isFresh) before.silence() else {
        val other = before
        before = path
        path = other
        before.leave()
      }
      val start = read - SoundBlock.frames
      path.begin(start, isFull = isSnap || (track.isFromStart && start <= 0))
      isNew = false
      isJumping = false
    } else if (!path.reaches(read)) {
      isJumping = true
      return
    }

    val metres = Math.sqrt(x * x + y * y + z * z)
    val radius = table.places(offset + 7)
    val reach = table.places(offset + 8)
    path.moveTo(read, table.places(offset + 6) * SourceTrack.edge(metres * metres, reach) / Math.max(metres, radius) * table.fullScale, table.air.lowPass(if (isCarried) 0 else metres))
    val directivity = table.directivities(slot)
    path.lookAway(directivity, if (directivity.isNone) 0 else PlacedSounds.behind(ahead.now(0), ahead.now(1), ahead.now(2), x, y, z, radius))
    path.standAt(source.nn, x + head.now(0), y + head.now(1), z + head.now(2), radius, isCarried, table.echoGains(slot))
    if (metres > 1e-6) {
      // reckoned on between frames, it is a little longer or shorter than one
      val turn = Pga3dRotor(s = head.now(3), xy = head.now(4), xz = head.now(5), yz = head.now(6))
      val one = 1 / (metres * turn.normSquare)
      val from = turn.reverseSandwich(Pga3dVector(x * one, y * one, z * one))
      path.comeFrom(from.x, from.y, from.z, metres, Math.max(0.0, 1 - metres / radius))
    } else path.comeFrom(0, 0, 0, 0, 1)
  }

  /** samples read so far */
  def heardTo: Double = read

  /** @param from what all that has a place was multiplied with as the last block ended
   * @param to   and what as this one ends */
  def mix(from: Double, to: Double, space: SoundSpace, bus: BusTrack, busGain: Double): Unit = {
    val ring = this.ring.nn
    if (!before.isSilent) before.mix(ring, from, to, space, bus, busGain)
    if (!path.isSilent) path.mix(ring, from, to, space, bus, busGain)
    bus.isTouched = true
  }

  /** tells the loop when it has faded
   *
   * @param isAsleep nothing that has a place sounds */
  def finish(tables: SoundTables, isAsleep: Boolean): Unit = if (isHeard && isLeaving && (isAsleep || isNew || (path.isSilent && before.isSilent))) {
    isHeard = false
    tables.sourcesDone.set(slot, run)
  }

  /** from the head to where the source was when it sent what is heard now */
  private var x, y, z = 0.0

  /** The time that a sound needs from the place where the source was that long ago: by Newton, from what it was a block before. */
  private def findDelay(table: SoundTable, end: Long, head: Motion, speed: Double, isCarried: Boolean, turns: Int): Unit = {
    x = motion.now(0) - head.now(0)
    y = motion.now(1) - head.now(1)
    z = motion.now(2) - head.now(2)
    if (isCarried) {
      delay = 0
      return
    }
    if (turns > 3) delay = Math.sqrt(x * x + y * y + z * z) / speed
    val places = ring.nn.places
    val blocks = ring.nn.size / SoundBlock.frames
    val most = ring.nn.size - 3.0 * SoundBlock.frames
    var i = 0
    while (i < turns) {
      delay = Math.min(Math.max(delay, 0.0), most)
      // the place number k is that of the end of block k
      val at = (end - delay) / SoundBlock.frames - 1
      var alongX, alongY, alongZ = 0.0
      if (at <= known) {
        val back = at - known
        alongX = line(3)
        alongY = line(4)
        alongZ = line(5)
        x = line(0) + alongX * back - head.now(0)
        y = line(1) + alongY * back - head.now(1)
        z = line(2) + alongZ * back - head.now(2)
      } else {
        val whole = Math.min(at.toLong, end / SoundBlock.frames - 2)
        val share = at - whole
        val from = (whole % blocks).toInt * 3
        val to = ((whole + 1) % blocks).toInt * 3
        alongX = places(to) - places(from)
        alongY = places(to + 1) - places(from + 1)
        alongZ = places(to + 2) - places(from + 2)
        x = places(from) + share * alongX - head.now(0)
        y = places(from + 1) + share * alongY - head.now(1)
        z = places(from + 2) + share * alongZ - head.now(2)
      }
      val metres = Math.sqrt(x * x + y * y + z * z)
      // how much shorter the way is if the sound was sent a sample later
      val slope = if (metres > 1e-6) (x * alongX + y * alongY + z * alongZ) / (metres * SoundBlock.frames * speed) else 0.0
      delay += (metres / speed - delay) / Math.max(1 + slope, 0.1)
      i += 1
    }
    delay = Math.min(Math.max(delay, 0.0), most)
  }
}


private[sound] object SourceTrack {
  /** 1, and evenly to 0 in the last fifth of the reach, so that nobody hears where it ends */
  def edge(metresSquare: Double, reach: Double): Double =
    if (metresSquare <= 0.64 * reach * reach) 1 else Math.max(0.0, 5 * (1 - Math.sqrt(metresSquare) / reach))
}
