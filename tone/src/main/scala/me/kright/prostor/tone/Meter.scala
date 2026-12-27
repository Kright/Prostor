package me.kright.prostor.tone

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.{EyeField, HdrPicture, Viewpoint}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.UInt

import java.lang.foreign.{MemorySegment, ValueLayout}
import scala.collection.immutable.ArraySeq

/**
 * How bright the world before a viewer is: the mean of the logarithm of cd/m², or another by [[brightBias]], more of what is ahead, without the
 * darkest and the brightest tenth. One for a viewer. By the owner of the queue.
 *
 * @param glare    what the eye scatters is before it too, and it gets used to that: a lamp at night would leave it blind for ever. Null for
 *                 the picture alone; not closed with it
 * @param width    radians: the deviation of what counts, around the middle of all displays
 * @param inFlight that of `VulkanFrames`. A reading is always of so many measures ago: it is there after the wait for the GPU, and two runs
 *                 are equal */
final class Meter(compiler: ShaderCompiler, glare: Glare | Null = null, val width: Double = 0.3, inFlight: Int = 2)(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val program = scope.addOrCloseScope(new VulkanProgram("meter", ArraySeq(ToneGlsl.meter.compile(compiler, VulkanShaderStage.Compute))))
  private val counts = scope.addOrCloseScope(new VulkanBuffer[UInt]("meter/counts", MeterReading.numbers))
  private val zeros = scope.addOrCloseScope(new VulkanBuffer[UInt]("meter/zeros", MeterReading.numbers))
  private val readbacks = ArraySeq.tabulate(inFlight)(i => scope.addOrCloseScope(new VulkanReadback(s"meter/$i", MeterReading.numbers * 4L)))
  private val reader = new GlareReader(glare)
  private val read = new Array[Int](MeterReading.numbers)
  device.uploads.write(zeros.all)(_ => UInt(0))

  /** Whether [[color]] is read too, for an eye that gets used to it. May be set between two frames; without it nothing is computed for it. */
  var readsColor: Boolean = false

  private val reading = new MeterReading
  private var currentBrightBias = 0.0
  private var measures = 0
  /** how many there were when [[reading]] was taken */
  private var measuresRead = 0
  /** those before are of another place */
  private var forgotten = 0
  private var field: EyeField | Null = null

  /** How far what is bright outweighs what is dark: at 0 a part of the view counts by its size alone, the mean of the logarithm; at 1 by its light too, the plain mean of cd/m², so a sunny road
   * is not burnt out from a dark cabin, and a few lamps darken a street at night. An even view reads the same by any. May be set between two frames, for the readings from then on. */
  def brightBias: Double = currentBrightBias

  def brightBias_=(power: Double): Unit = {
    require(power >= 0 && power <= 1, s"brightBias is from 0 to 1, not $power")
    currentBrightBias = power
  }

  /** The colour of the light that things before the viewer stand in, of the reading of [[poll]]; null before there is one. It is the mean, by the weights of the brightness,
   * of what may be white in some light: of all that is near the line of [[LightColor]]. A leaf and a red car are not, and the sky, where the depth is 0, is no thing.
   * Where next to nothing is left it stays what it was. */
  def color: LightColor | Null = reading.color

  /** Of the reading of [[poll]]: how many times brighter the brightest tenth begins than the darkest ends, in stops. Near 0 for a view that is even, as inside a cloud;
   * infinity before there is one. */
  def spread: Double = reading.spread

  /** after `picture.resolve`, and after its glare if there is one: `tone.prepare`; with [[readsColor]] it resolves the depth */
  def measure(list: VulkanCommandList, viewpoint: Viewpoint, picture: HdrPicture): Unit = {
    if (readsColor) picture.resolveDepth(list)
    val field = EyeField.of(viewpoint, before = this.field)
    this.field = field
    list.copy(zeros.all, counts.all)
    list.writes(counts).compute("meter")(compute => count(list, compute, picture, field))
    list.read(counts.all, readbacks(measures % inFlight))
    measures += 1
  }

  /** cd/m² of `inFlight` measures ago; 0 before there is one. At the beginning of a frame, after the wait for the GPU: it never waits. */
  def poll(): Double = {
    if (measures - inFlight >= forgotten && measuresRead < measures) {
      val segment = readbacks(measures % inFlight).ready
      if (segment != null) {
        take(segment)
        measuresRead = measures
      }
    }
    reading.nits
  }

  /** The viewer is somewhere else at once: what was measured till now, and is on its way, is told by nobody, [[poll]] is 0 and [[color]] null until there is a newer one. */
  def forget(): Unit = {
    forgotten = measures
    reading.forget()
  }

  /** cd/m² of the last measure, whose list is submitted; 0 if there is none since [[forget]]. It waits for the GPU: not for every frame. */
  def await(): Double = {
    if (measures > forgotten) take(readbacks((measures - 1) % inFlight).await())
    reading.nits
  }

  override def close(): Unit = scope.close()

  private def take(segment: MemorySegment): Unit = {
    MemorySegment.copy(segment, ValueLayout.JAVA_INT, 0L, read, 0, read.length)
    reading.take(read, brightBias)
  }

  private def count(list: VulkanCommandList, compute: VulkanComputeCommands, picture: HdrPicture, field: EyeField): Unit = {
    // those of a glare know what each of them shows
    val screens = if (reader.screens.isEmpty) field.screens else reader.screens
    val stride = Math.max(Math.ceil(Math.sqrt(field.pixels / Meter.samples)).toInt, 2)
    val written = list.write(screens.length)(i => screens(i))
    val glareData = reader.write(list, picture)
    val depth = if (readsColor) picture.resolvedDepth else picture.resolved
    compute.bind(program)
    var i = 0
    while (i < screens.length) {
      // a `var` that `push` takes would be an object
      val index = i
      compute.push(MeterPush(written, counts.output, glareData, picture.resolved.whole.textureArray, index, stride, picture.scale.toFloat, width.toFloat,
        whole = (Meter.wholeCount / field.largestPixel).toFloat, MeterReading.first, MeterReading.perStop, MeterReading.bins, depth.whole.textureArray))
      compute.dispatch(Math.ceilDiv(screens(i).width, 8 * stride), Math.ceilDiv(screens(i).height, 8 * stride), 1)
      i += 1
    }
  }
}


private object Meter {
  /** of a picture, about */
  private inline val samples = 65536.0
  /** of one sample straight ahead: the sum of all is under 2^31 */
  private inline val wholeCount = 4096.0
}
