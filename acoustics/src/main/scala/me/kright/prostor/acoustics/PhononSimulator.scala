package me.kright.prostor.acoustics

import me.kright.prostor.acoustics.CStructs.*
import me.kright.prostor.sound.SoundBlock

import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.{JAVA_FLOAT, JAVA_INT}

/** Rays from a listener that find the responses of some places at once, in Steam Audio. By the thread of the rays. */
private[acoustics] final class PhononSimulator(context: PhononContext, walls: Walls, quality: AcousticQuality) extends AutoCloseable {
  val samples: Int = Math.ceil(quality.seconds * SoundBlock.rate).toInt
  /** of a response */
  val seconds: Double = quality.seconds
  /** Parts of a response, `PhononSimulator.apart` each. */
  val times: Int = Math.round(quality.seconds / PhononSimulator.apart).toInt

  private val handle = {
    val settings = context.arena.allocate(simulationSettings)
    def set(field: String, value: Int): Unit = settings.set(JAVA_INT, simulationSettings.offset(field), value)
    set("flags", PhononSimulator.reflections)
    set("maxNumOcclusionSamples", 1)
    set("maxNumRays", quality.rays)
    set("numDiffuseSamples", PhononSimulator.diffuseSamples)
    settings.set(JAVA_FLOAT, simulationSettings.offset("maxDuration"), quality.seconds.toFloat)
    set("maxOrder", 1)
    set("maxNumSources", quality.places)
    // one, and the same sum each time
    set("numThreads", 1)
    set("rayBatchSize", 1)
    set("numVisSamples", 1)
    set("samplingRate", SoundBlock.rate)
    set("frameSize", SoundBlock.frames)
    context.create("simulator", target => PhononLibrary.simulatorCreate.invokeExact(context.handle, settings, target): Int)
  }
  PhononLibrary.simulatorSetScene.invokeExact(handle, walls.scene): Unit

  private val sources = {
    val settings = context.arena.allocate(sourceSettings)
    settings.set(JAVA_INT, sourceSettings.offset("flags"), PhononSimulator.reflections)
    Array.fill(quality.places)(context.create("source", target => PhononLibrary.sourceCreate.invokeExact(handle, settings, target): Int))
  }
  for (source <- sources) PhononLibrary.sourceAdd.invokeExact(source, handle): Unit
  PhononLibrary.simulatorCommit.invokeExact(handle): Unit

  /** of each place, where its response lies: the pointers stay */
  val params: Array[MemorySegment] = sources.map { source =>
    val outputs = context.arena.allocate(sourceOutputs)
    PhononLibrary.sourceGetOutputs.invokeExact(source, PhononSimulator.reflections, outputs): Unit
    outputs.asSlice(sourceOutputs.offset("reflections"), echoParams.byteSize)
  }

  private val shared = context.arena.allocate(sharedInputs)
  shared.set(JAVA_INT, sharedInputs.offset("numRays"), quality.rays)
  shared.set(JAVA_INT, sharedInputs.offset("numBounces"), PhononSimulator.bounces)
  shared.set(JAVA_FLOAT, sharedInputs.offset("duration"), quality.seconds.toFloat)
  shared.set(JAVA_INT, sharedInputs.offset("order"), 1)
  shared.set(JAVA_FLOAT, sharedInputs.offset("irradianceMinDistance"), PhononSimulator.nearest)
  private val inputs = sources.map(_ => context.arena.allocate(sourceInputs))
  for (input <- inputs) stand(input.asSlice(sourceInputs.offset("source"), axes.byteSize), 0, 0, 0)

  def place(index: Int, isUsed: Boolean, x: Double, y: Double, z: Double): Unit = {
    val input = inputs(index)
    input.set(JAVA_INT, sourceInputs.offset("flags"), if (isUsed) PhononSimulator.reflections else 0)
    stand(input.asSlice(sourceInputs.offset("source"), axes.byteSize), x, y, z)
    PhononLibrary.sourceSetInputs.invokeExact(sources(index), PhononSimulator.reflections, input): Unit
  }

  /** In the middle of each part of the time, by the last run. */
  val flights: Array[Flight] = Array.fill(times)(new Flight)
  /** Of the place around the listener: 1 for a closed one or a long tube, 0 for a street. */
  var closure = 0.0
  private val flightNumbers = context.arena.allocate(flight.byteSize * times, flight.byteAlignment)
  private val energies = sources.map(_ => context.arena.allocate(JAVA_FLOAT, times.toLong * PhononSimulator.bands))

  /** What the last run has found of a source in a part of the time, over the energy of its sound a metre away; the air has taken its share. */
  def energy(place: Int, time: Int, band: Int): Double = energies(place).getAtIndex(JAVA_FLOAT, time.toLong * PhononSimulator.bands + band)

  /** some milliseconds; the responses lie ready after it
   *
   * @param areMirrored near walls are heard by [[MirrorImages]] */
  def run(x: Double, y: Double, z: Double, areMirrored: Boolean): Unit = {
    if (areMirrored) PhononLibrary.simulatorLeaveOutImages.invokeExact(handle, MirrorImages.nearest.toFloat, MirrorImages.farthest.toFloat): Unit
    else PhononLibrary.simulatorLeaveOutImages.invokeExact(handle, 0f, 0f): Unit
    stand(shared.asSlice(sharedInputs.offset("listener"), axes.byteSize), x, y, z)
    PhononLibrary.simulatorSetSharedInputs.invokeExact(handle, PhononSimulator.reflections, shared): Unit
    PhononLibrary.simulatorRunReflections.invokeExact(handle): Unit
    closure = PhononLibrary.simulatorGetFlights.invokeExact(handle, times, flightNumbers): Float
    for ((found, i) <- flights.zipWithIndex) MemorySegment.copy(flightNumbers, JAVA_FLOAT, i * CStructs.flight.byteSize, found.numbers, 0, Flight.size)
    for ((source, found) <- sources.zip(energies)) PhononLibrary.sourceGetEnergies.invokeExact(source, times, found): Unit
  }

  def close(): Unit = {
    for (source <- sources) {
      PhononLibrary.sourceRemove.invokeExact(source, handle): Unit
      context.release(PhononLibrary.sourceRelease, source)
    }
    context.release(PhononLibrary.simulatorRelease, handle)
  }

  /** turned as the world is: neither who hears nor what sounds has a side here */
  private def stand(place: MemorySegment, x: Double, y: Double, z: Double): Unit = {
    place.set(JAVA_FLOAT, axes.offset("right"), 1f)
    place.set(JAVA_FLOAT, axes.offset("up") + 4, 1f)
    place.set(JAVA_FLOAT, axes.offset("ahead") + 8, -1f)
    val origin = axes.offset("origin")
    place.set(JAVA_FLOAT, origin, x.toFloat)
    place.set(JAVA_FLOAT, origin + 4, y.toFloat)
    place.set(JAVA_FLOAT, origin + 8, z.toFloat)
  }
}


private[acoustics] object PhononSimulator {
  inline val reflections = 2
  inline val bands = 3
  /** seconds, `IPL_FLIGHT_APART` */
  inline val apart = 0.05
  /** m/s, of the library */
  inline val speed = 340.0
  /** a second, of the energy: what the library takes by its AirAbsorptionModel */
  val airRates: Array[Double] = Array(0.0002, 0.0017, 0.0182).map(_ * 2 * speed)
  /** more than a response has time for: it ends the rays, and few are left by then */
  private inline val bounces = 1000
  private inline val diffuseSamples = 32
  /** metres: a ray that ends nearer to the source than this would bring more than the source sends that way */
  private inline val nearest = 1f
}
