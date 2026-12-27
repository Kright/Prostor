package me.kright.prostor.sky

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.DirectionalLight
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStorageImage}

import scala.collection.immutable.ArraySeq

/** The sky by direction for an eye at one height, one place of the sun and one of the moon. */
private[sky] final class EyeTables(programs: SkyPrograms, air: AirTables)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  /** the air alone, the air and what is behind it */
  private val seen = scope.addOrCloseScope(SkyPrograms.table("sky/seen", SkyNumbers.seen, layers = 2))
  private val aerial = scope.addOrCloseScope(SkyPrograms.table("sky/aerial", TableSize(
    width = (SkyNumbers.aerial.width + 1) * SkyNumbers.slicesAcross,
    height = SkyNumbers.aerial.height * (SkyNumbers.slices / SkyNumbers.slicesAcross))))
  private val mirrored = scope.addOrCloseScope(SkyPrograms.table("sky/mirrored", SkyNumbers.mirrored, layers = EyeTables.roughnesses.length))
  private val illuminance = scope.addOrCloseScope(SkyPrograms.table("sky/illuminance", SkyNumbers.illuminance))
  private val seenLayers = EyeTables.layersOf(seen)
  private val mirroredLayers = EyeTables.layersOf(mirrored)

  /** null while there is nothing in them */
  private var shown: SkyState | Null = null
  private var shownEye: SkyEye | Null = null
  private var shownFace: SkyFace | Null = null
  private var shownData: SkyData | Null = null
  private var shownMoonNits = MoonNits.none
  private var shownLights: ArraySeq[DirectionalLight] = ArraySeq.empty

  def data: SkyData = shownData.nn

  /** @param white cd/m², as `adaptation` for [[MoonSeen]] */
  def showMoon(white: Double, adaptation: Double): Unit = {
    val lit = MoonSeen.litShare(shownMoonNits.lit, white, adaptation)
    val dark = MoonSeen.darkShare(shownMoonNits.dark, white, adaptation)
    val before = data
    if (lit != before.moon.lit || dark != before.moon.dark) shownData = before.copy(moon = MoonSeen(lit, dark))
  }

  /** see [[SkyEnvironment.lights]] */
  def lights: ArraySeq[DirectionalLight] = shownLights

  def isLike(planet: Planet, sun: Pga3dVector, moon: Pga3dVector | Null, originHeight: Double): Boolean = {
    val state = shown
    state != null && state.isLike(planet, sun, moon, originHeight)
  }

  def show(list: VulkanCommandList, planet: Planet, sun: Pga3dVector, moon: Pga3dVector | Null, originHeight: Double, face: SkyFace): Unit = {
    val before = shown
    if (before != null && before.isOf(planet, sun, moon, originHeight) && (shownFace eq face)) return

    val state = SkyState(planet, sun, moon, originHeight)
    if (!isLike(planet, sun, moon, originHeight)) {
      val eye = SkyEye(state.forTables.bent, air)
      fill(list, eye)
      shownEye = eye
    }
    val bodies = SkyBody.of(state)
    shownData = SkyData(shownEye.nn, bodies, state.bend, seen.whole.textureArray, mirrored.whole.textureArray, illuminance.whole.texture, aerial.whole.texture, face, MoonSeen.byNumbers)
    shownFace = face
    shownLights = state.lights
    shownMoonNits = state.moonNits
    shown = state
  }

  def forget(): Unit = shown = null

  override def close(): Unit = scope.close()

  private def fill(list: VulkanCommandList, eye: SkyEye): Unit = {
    val written = list.write(eye)
    list.writes(seen.whole).compute("sky/seen") { compute =>
      compute.bind(programs.seen)
      compute.push(SeenPush(written, air.groundLight.whole.texture, air = seenLayers(0), whole = seenLayers(1), EyeTables.stepsFor(eye.bodies.elements(0).towards.y)))
      SkyPrograms.dispatch(compute, seen.info.width, seen.info.height)
    }
    list.writes(aerial.whole).compute("sky/aerial") { compute =>
      compute.bind(programs.aerial)
      compute.push(AerialPush(written, aerial.whole.storage))
      SkyPrograms.dispatch(compute, SkyNumbers.aerial.width + 1, SkyNumbers.aerial.height)
    }
    EyeTables.fillMirrored(list, programs, written, seen, mirrored, mirroredLayers, "sky/mirrored")
    EyeTables.fillIlluminance(list, programs, written, seen, illuminance, "sky/illuminance")
  }
}


private[sky] object EyeTables {
  val roughnesses: ArraySeq[Float] = ArraySeq(0.25f, 0.5f, 0.75f, 1f)

  /** By day the light of the air changes slowly along a ray. After sunset the shadow of the planet cuts it, the higher the deeper the sun stands, where steps are long: as many
   * more as keep that cut in place, until no air sees the sun.
   *
   * @param sunRise the sine of the angle of the sun over the horizontal */
  def stepsFor(sunRise: Double): Int = {
    val degreesUnder = -Math.toDegrees(Math.asin(Math.clamp(sunRise, -1.0, 1.0)))
    if (degreesUnder > 20) 28 else Math.rint(28 * Math.pow(2, Math.clamp(degreesUnder / 4, 0.0, 2.5))).toInt
  }

  /** @param seen   what the eye sees by direction, in the second layer
   *  @param layers [[layersOf]] `mirrored` */
  def fillMirrored(list: VulkanCommandList, programs: SkyPrograms, eye: GpuAddress[SkyEye], seen: VulkanImage,
                   mirrored: VulkanImage, layers: ArraySeq[GpuStorageImage], label: String): Unit = {
    list.writes(mirrored.whole).compute(label) { compute =>
      compute.bind(programs.mirrored)
      for (i <- FastRange(roughnesses.length)) {
        compute.push(MirroredPush(eye, seen.whole.textureArray, layers(i), roughnesses(i)))
        SkyPrograms.dispatch(compute, mirrored.info.width, mirrored.info.height)
      }
    }
  }

  def fillIlluminance(list: VulkanCommandList, programs: SkyPrograms, eye: GpuAddress[SkyEye], seen: VulkanImage, illuminance: VulkanImage, label: String): Unit = {
    list.writes(illuminance.whole).compute(label) { compute =>
      compute.bind(programs.illuminance)
      compute.push(IlluminancePush(eye, seen.whole.textureArray, illuminance.whole.storage))
      SkyPrograms.dispatch(compute, illuminance.info.width, illuminance.info.height)
    }
  }

  /** views of the layers, made once by who has the table */
  def layersOf(table: VulkanImage): ArraySeq[GpuStorageImage] = {
    ArraySeq.tabulate(table.arrayLayers)(i => table.view(layers = i to i).storage)
  }
}
