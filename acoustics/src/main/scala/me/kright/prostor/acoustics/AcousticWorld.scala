package me.kright.prostor.acoustics

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dEdge}
import me.kright.gametools.util.withLock
import me.kright.prostor.model.Placement
import me.kright.prostor.sound.mixing.Samples
import me.kright.prostor.sound.{SoundSpace, SpaceBlock, SpaceListener, TwoSpeakers}

import java.util.concurrent.locks.{LockSupport, ReentrantLock}

/** A measured head for who wears headphones, and walls that stop sounds and throw them back for whoever listens: `sound.space = new AcousticWorld(…)`, one for each
 * [[me.kright.prostor.sound.SoundWorld]]. Some milliseconds to make; the natives are there from then on, whatever the ears are.
 *
 * @param ears may be changed at any time and from any thread: it is crossfaded in 27 ms */
final class AcousticWorld(val quality: AcousticQuality, @volatile var ears: Ears) extends SoundSpace, AutoCloseable {
  private val context = new PhononContext
  private val head = new PhononHead(context, AcousticWorld.ways(quality))
  private val walls = new Walls(context)
  private val simulator = new PhononSimulator(context, walls, quality)
  private val shadows = new Shadows(context, walls)
  private val echoes = new Echoes(context, simulator, quality)
  private val mirrors = new MirrorImages(echoes.places, SpaceBlock.ways + PhononEcho.directions, quality.mirrors)
  private val rays = new SoundRays(context, walls, shadows, echoes, mirrors, simulator)

  /** Of the head on each way, the rest is that of two speakers: 0 to 1, or [[AcousticWorld.asleep]]. It gets a block to fill itself with before it is heard, or it would begin with a step. */
  private val shares = new Array[Double](AcousticWorld.ways(quality))
  private val here = new Array[Double](4)
  private var block = 1L

  @volatile private var isClosing = false
  /** the natives are gone, or about to go as soon as no block uses them */
  @volatile private var isGone = false
  @volatile private var isHearing = false
  /** when a block has needed the natives last */
  @volatile private var usedNs = System.nanoTime() - AcousticWorld.quietNs

  /** of who does the work of the rays: the thread, or in a recording the mixer, so that each run is the same */
  private[acoustics] val working = new ReentrantLock
  @volatile private var isRecorded = false
  @volatile private var thread: Thread | Null = null

  /** What stands and stops sound, and throws it back: a town, a part of a large world. From any thread: a tree is made here, about a millisecond for a thousand triangles, and a few milliseconds
   * later it is there. Few large ones are cheaper than many small. */
  def add(mesh: AcousticMesh, place: Placement = Placement.id): StandingMesh = {
    val made = walls.add(mesh, place)
    begin()
    made
  }

  /** What moves and only stops sound: a car, a gate.
   *
   * @param box  in the axes of the thing: [[MovingBox.move]] tells where it is
   * @param name of `SoundWorld.explain` */
  def addMoving(box: Pga3dAABB, material: AcousticMaterial, name: String = "a moving box"): MovingBox = {
    val made = walls.add(box, material, name)
    begin()
    made
  }

  /** Whether upright walls within some 12 m of the listener throw a sound back as mirrors, each post and each gap for itself; else they are part of the echoes, those beside a car not at all.
   * At any time, from any thread: it is faded. */
  def hasMirrors: Boolean = rays.areMirrored

  def hasMirrors_=(told: Boolean): Unit = rays.areMirrored = told

  /** the edges of all that stands and of the boxes where they are now, to be drawn; a new array */
  def lines: FlatArray[Pga3dEdge] = {
    val meshes = walls.standing.iterator.flatMap(standing => standing.mesh.parts.iterator.flatMap(_.edges.iterator).map(edge => Pga3dEdge(standing.place(edge.a), standing.place(edge.b))))
    FlatArray.from(meshes ++ walls.moving.iterator.flatMap(_.place.edges.iterator))
  }

  def hear(heard: SpaceBlock): Unit = {
    // written before `isGone` is read, and `close` does it the other way round: one of the two sees the other
    isHearing = true
    try {
      if (heard.listener.isRecorded) prepareRecorded()
      val isBlind = isClosing || isGone
      val source = heard.source
      if (!isBlind && walls.standing.length > 0 && (source == null || source.hasEcho)) echoes.send(heard, block)
      shadows.cast(heard, block, isBlind)
      if (isGone) TwoSpeakers.hear(heard) else mix(heard)
    } finally isHearing = false
  }

  override def answer(listener: SpaceListener): Boolean = {
    isHearing = true
    try !isGone && echo(listener) finally isHearing = false
  }

  private def echo(listener: SpaceListener): Boolean = {
    echoes.ask(listener, block)
    here(0) = block.toDouble
    here(1) = listener.x
    here(2) = listener.y
    here(3) = listener.z
    rays.listener.write(here)
    isRecorded = listener.isRecorded
    if (isRecorded) working.withLock { rays.step(apart = AcousticWorld.shadowBlocks) }
    block += 1

    val isOver = isClosing || walls.standing.length == 0
    mirrors.send()
    mirrors.listen(listener, isOver || !rays.areMirrored)
    var isMirrored = false
    var k = 0
    while (k < mirrors.images.length) {
      if (mirrors.images(k).isHeard) {
        isMirrored = true
        mix(mirrors.images(k).block)
        mirrors.images(k).block.isFirst = false
      }
      k += 1
    }
    val isHeard = echoes.answer(listener, isOver)
    if (isHeard) {
      usedNs = System.nanoTime()
      var i = 0
      while (i < echoes.answers.length) {
        mix(echoes.answers(i))
        i += 1
      }
    }
    isHeard || isMirrored
  }

  /** the first block already has its walls */
  private def prepareRecorded(): Unit = {
    isRecorded = true
    if (walls.hasChanged) working.withLock { walls.applyChanges() }
  }

  private def mix(heard: SpaceBlock): Unit = {
    val way = heard.way
    val wanted = if (ears == Ears.Headphones && !isClosing) 1.0 else AcousticWorld.asleep
    val before = if (heard.isFirst) wanted else shares(way)
    val after = Math.clamp(wanted, before - AcousticWorld.fadeStep, before + AcousticWorld.fadeStep)
    shares(way) = after
    if (before < 0 && after < 0) {
      TwoSpeakers.hear(heard)
      return
    }

    usedNs = System.nanoTime()
    if (heard.isFirst || before < 0) head.reset(way)
    turn(heard)
    val from = Math.max(before, 0.0)
    val to = Math.max(after, 0.0)
    Samples.addTo(heard.left, head.left, AcousticWorld.halfPower * from, AcousticWorld.halfPower * to)
    Samples.addTo(heard.right, head.right, AcousticWorld.halfPower * from, AcousticWorld.halfPower * to)
    if (from < 1 || to < 1) {
      Samples.multiply(heard.samples, 1 - from, 1 - to)
      TwoSpeakers.hear(heard)
    }
  }

  private def turn(heard: SpaceBlock): Unit = {
    val long = heard.toX * heard.toX + heard.toY * heard.toY + heard.toZ * heard.toZ
    // the library would look for a direction that is none
    val isSomewhere = long > 0.5 && long < 2
    val middle = if (isSomewhere) Math.max(heard.toAround, 1 - heard.metres / AcousticWorld.nearest) else 1.0
    val share = 1 - Math.clamp(middle, 0.0, 1.0)
    val isNearest = quality == AcousticQuality.Light && share == 1
    if (isSomewhere) head.turn(heard.way, heard.samples, heard.toX, heard.toY, heard.toZ, isNearest, share)
    else head.turn(heard.way, heard.samples, 0, 0, 1, isNearest, share)
  }

  /** with the first wall: a head alone needs no rays */
  private def begin(): Unit = if (thread == null) working.withLock {
    if (thread == null && !isClosing) {
      thread = Thread.ofPlatform.name("sound rays").daemon.start { () =>
        while (!isClosing) {
          working.withLock { if (!isRecorded && !isClosing) rays.step(apart = 1) }
          LockSupport.parkNanos(AcousticWorld.stepNs)
        }
      }
    }
  }

  /** The head and the echoes fade within 27 ms, as long as there is who mixes, and two speakers stay in their place: before or after the device is closed, or without. 60 ms at most of waiting
   * for the last blocks, and for the rays to end what they are at. What stands here may be closed before it or after. */
  def close(): Unit = if (!isClosing) {
    working.withLock { isClosing = true }
    val rays = thread
    if (rays != null) {
      LockSupport.unpark(rays)
      rays.join()
    }
    while (System.nanoTime() - usedNs < AcousticWorld.quietNs) LockSupport.parkNanos(AcousticWorld.pauseNs)
    isGone = true
    while (isHearing) Thread.onSpinWait()
    echoes.close()
    simulator.close()
    walls.close()
    head.close()
    context.close()
  }
}


object AcousticWorld {
  /** what goes through the head at once: sounds, directions of echoes, images */
  private def ways(quality: AcousticQuality): Int = SpaceBlock.ways + PhononEcho.directions + MirrorImages.slots(quality.mirrors)

  /** Metres. The head was measured from one distance, and nearer than this it would be wrong: the sound goes over to both ears alike. */
  private inline val nearest = 0.25
  /** a quarter a block */
  private inline val fadeStep = 0.25
  private inline val asleep = -fadeStep
  /** as [[TwoSpeakers]] gives it to each ear */
  private val halfPower = Math.sqrt(0.5)
  /** longer than a card waits for its next blocks */
  private inline val quietNs = 40_000_000L
  private inline val pauseNs = 2_000_000L
  /** 20 ms from one look to the next, in time and in blocks */
  private inline val stepNs = 20_000_000L
  private inline val shadowBlocks = 4
}
