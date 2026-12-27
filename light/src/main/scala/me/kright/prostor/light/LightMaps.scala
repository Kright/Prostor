package me.kright.prostor.light

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.scene.SceneSelection
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanDevice, VulkanException}

import scala.collection.immutable.ArraySeq

/** The shadows around one viewpoint, of the sun and of the lamps of a [[Lighting]], which draws them; a viewpoint more has its own. What is not asked for is
 * not made: maps of the sun without a light in the environment, those of lamps without a lamp. Closed before the `Lighting`. */
final class LightMaps(lights: Lighting, startWith: LightSettings = LightSettings())(using VulkanDevice) extends AutoCloseable {
  private var itsSettings = startWith
  private var ofSun: SunMaps | Null = null
  private var ofLamps: LampMaps | Null = null
  private var ofBoxes: PreciseBoxes | Null = null
  /** there was no memory for them: lists until they are tried again, and how many that was the last time */
  private var sunWaits, sunPause = 0
  /** for how many lists there has been less memory for lamps than they may take */
  private var lampsShort = 0
  private var isToldOfSun, isToldOfLamps, isToldOfBoxes, isToldOfMemory = false

  /** Others may come between two lists. The images that they change are made anew; a filter, a bias, a band and the least light change none. */
  def settings: LightSettings = itsSettings

  def settings_=(settings: LightSettings): Unit = if (settings != itsSettings) {
    val (forSun, forLamps, forBoxes) = (settings.sun, settings.lamps, settings.precise)
    val boxes = ofBoxes
    if (boxes != null && forBoxes != null && forBoxes.hasMapsOf(boxes.settings)) boxes.settings = forBoxes
    else if (forBoxes != itsSettings.precise) close()
    // the boxes may have taken them along
    val (sun, lamps) = (ofSun, ofLamps)
    if (sun != null && forSun != null && forSun.hasMapsOf(sun.settings)) sun.settings = forSun
    else if (forSun != itsSettings.sun) closeSun()
    if (lamps != null && forLamps != null && forLamps.hasMapsOf(lamps.settings)) lamps.settings = forLamps
    else if (forLamps != itsSettings.lamps) closeLamps()
    itsSettings = settings
  }

  /** null until there is something to draw; so are [[lamps]] and [[precise]] */
  def sun: SunMaps | Null = ofSun

  def lamps: LampMaps | Null = ofLamps

  def precise: PreciseBoxes | Null = ofBoxes

  /** Of the levels of the sun, the finest first: what is read of each around `eye`, that of the viewpoint; `at` the height of the ground it is a square. As all three, by the last
   * list that was drawn, and empty while there is nothing to draw. */
  def sunFrusta(eye: Pga3dPoint): ArraySeq[ShadowFrustum] = if (ofSun == null) ArraySeq.empty else ofSun.nn.frusta(eye)

  /** Of all lamps that shine, or did a second ago, and cast shadows, by [[Lighting.nameOf]]: whose map this is, from where it was drawn, and who has none. */
  def lampFrusta: ArraySeq[ShadowFrustum] = if (ofLamps == null) ArraySeq.empty else ofLamps.nn.frusta(lights.nameOf)

  /** Of precise boxes, that have the largest of their maps or none. */
  def boxFrusta: ArraySeq[ShadowFrustum] = if (ofBoxes == null) ArraySeq.empty else ofBoxes.nn.frusta

  /** of all images */
  def bytes: Long = {
    val (sun, lamps, boxes) = (ofSun, ofLamps, ofBoxes)
    (if (sun == null) 0 else sun.bytes) + (if (lamps == null) 0 else lamps.bytes) + (if (boxes == null) 0 else boxes.bytes)
  }

  override def close(): Unit = {
    closeSun()
    closeLamps()
    val boxes = ofBoxes
    ofBoxes = null
    if (boxes != null) boxes.close()
    isToldOfBoxes = false
  }

  /** after the lamps of `frame` are in its grids, before its `write` */
  private[light] def draw(list: VulkanCommandList, seen: SceneSelection, frame: FrameLamps): Unit = {
    make()
    val (sun, lamps, boxes) = (ofSun, ofLamps, ofBoxes)
    if (sun == null && lamps == null) return

    if (boxes != null) for (i <- FastRange(lights.boxes.length)) {
      val one = lights.boxes(i)
      if (one.isOn && one.node.isSeen) for (stand <- FastRange(one.node.standCount)) boxes.ask(one.node, one.box, one.priority, stand)
    }
    if (lamps != null) for (i <- FastRange(lights.count)) {
      lamps.except(i, lights.excepts(i))
      lamps.mapScale(i, lights.mapScale(i))
    }

    val culler = lights.culler
    val draws = culler.begin(list, seen)
    if (sun != null) sun.plan(list, seen, draws)
    if (lamps != null) lamps.plan(list, seen, frame, draws)
    culler.cull(list, draws)
    if (sun != null) {
      sun.draw(list)
      sun.write(list, seen)
    }
    if (lamps != null) {
      lamps.draw(list)
      lamps.write(list, seen)
    }
    tellShortage()
  }

  private def make(): Unit = {
    val (forSun, forLamps, forBoxes) = (itsSettings.sun, itsSettings.lamps, itsSettings.precise)
    if (sunWaits > 0) sunWaits -= 1
    val wantsSun = ofSun == null && sunWaits == 0 && forSun != null && SunMaps.luxOf(lights.scene.environment.lights) > 0
    val wantsLamps = ofLamps == null && forLamps != null && lights.count > 0
    if (wantsSun || wantsLamps) {
      lights.culler
      if (ofBoxes == null && forBoxes != null) ofBoxes = new PreciseBoxes(forBoxes)
      if (wantsLamps) {
        val maps = new LampMaps(lights.scene, lights.placer, forLamps.nn, ofBoxes, lights)
        ofLamps = maps
        maps.makeRoom(lights.count)
      }
      if (wantsSun) {
        try ofSun = new SunMaps(lights.scene, forSun.nn, ofBoxes) catch {
          case e: VulkanException =>
            sunPause = Math.min(2 * sunPause + LightMaps.firstPause, LightMaps.longestPause)
            sunWaits = sunPause
            if (!isToldOfSun && sunPause > LightMaps.firstPause) {
              isToldOfSun = true
              lights.tell(s"light.sun.side = ${forSun.nn.side}: the sun casts no shadows, there is no memory for its maps: ${e.getMessage}")
            }
        }
      }
    }
  }

  private def closeSun(): Unit = {
    val sun = ofSun
    ofSun = null
    sunWaits = 0
    sunPause = 0
    isToldOfSun = false
    if (sun != null) sun.close()
  }

  private def closeLamps(): Unit = {
    val lamps = ofLamps
    ofLamps = null
    if (lamps != null) lamps.close()
    lampsShort = 0
    isToldOfLamps = false
    isToldOfMemory = false
  }

  /** each kind once, until other settings may have cured it */
  private def tellShortage(): Unit = {
    val (lamps, boxes) = (ofLamps, ofBoxes)
    val refused = if (lamps == null) null else lamps.refused
    lampsShort = if (refused == null) 0 else lampsShort + 1
    if (!isToldOfMemory && refused != null && lampsShort > 2 * LightMaps.firstPause) {
      isToldOfMemory = true
      lights.tell(s"light.lamps.megabytes = ${lamps.nn.settings.megabytes}: the maps have ${lamps.nn.bytes >> 20} MB, there is no memory for more: ${refused.getMessage}")
    }
    if (!isToldOfLamps && lamps != null && refused == null && lamps.report.withoutMap > 0) {
      isToldOfLamps = true
      val report = lamps.report
      lights.tell(s"light.lamps.megabytes = ${lamps.settings.megabytes}: ${report.withoutMap} of ${lights.count} lamps have no shadows, the farthest is " +
        s"${lights.nameOf(lamps.farthestWithout)}; ${Math.ceil(report.wanted).toInt} MB would do for all")
    }
    if (!isToldOfBoxes && boxes != null && boxes.withoutMap > 0) {
      isToldOfBoxes = true
      lights.tell(s"light.precise.megabytes = ${boxes.settings.megabytes}, light.precise.boxes = ${boxes.settings.boxes}: there is no room for ${boxes.withoutMap} of the maps of " +
        "precise boxes, the shadows there are the common ones")
    }
  }
}


private object LightMaps {
  /** lists, about a second: images that were closed for others have given their memory by then, and before that nothing is told */
  private inline val firstPause = 60
  /** each try takes memory for a moment that others may want */
  private inline val longestPause = 4000
}
