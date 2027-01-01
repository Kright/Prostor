package me.kright.prostor.examples.city

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.{AppEye, AppPace, ProstorApp}
import me.kright.prostor.loading.LoopWork
import me.kright.prostor.osm.{OsmException, OsmRegion, Place}
import me.kright.prostor.region.Region
import me.kright.prostor.scenery.{SceneryLayer, ScenerySky}
import me.kright.prostor.text.TextAlign
import me.kright.prostor.view.LineColor

import java.nio.file.Path
import scala.collection.immutable.ArraySeq

/** The loop: one city after another in one window.
 *
 * @param isForgiving what is wrong with a city is told in the menu, and what cannot be made is left out of it; without a window it is thrown */
final class CityProgram(app: ProstorApp, val sky: ScenerySky, layers: Region => ArraySeq[SceneryLayer], cache: Path, options: CityOptions, isForgiving: Boolean) {
  private val eye = new AppEye(app)
  private val frames = new AppPace(app)
  private val menu = new CityMenu(app, this)
  private var shown: ShownCity | Null = null
  private var opening: LoopWork[(region: OsmRegion, views: CityViews)] | Null = null
  private var secondsOfHint = 0.0
  /** what goes on while a place is opened, or why it could not be */
  @volatile var word = ""
  var showsPace = false
  /** houses and bridges in the water */
  var hasMirror = true
  /** cars, trams and people */
  var hasTraffic = true
  menu.showsKeys = options.showsMenu
  menu.isOpen = options.showsMenu

  /** what is flown over now; null while the first one is fetched */
  def city: ShownCity | Null = shown

  def isOpening: Boolean = opening != null

  def run(): Unit = {
    app.text
    app.lights
    open(options.place, options.isRefresh)
    fly()
  }

  /** The city is closed after an error too: its threads use the card, which is closed next. */
  private[city] def fly(): Unit =
    try while (app.nextFrame()) {
      take()
      menu.draw()
      val now = shown
      sky.follow(eye, if (now == null) null else now.scenery)
      val view = if (now == null) app.look(CityProgram.nowhere.pose) else {
        val traffic = now.scenery.traffic
        if (traffic != null) traffic.isBusy = hasTraffic
        now.follow()
      }
      if (!hasMirror) app.scene.mirrors.level.height = Double.NaN
      if (app.headless == null) tell(now)
      app.draw(view)
    } finally if (shown != null) shown.nn.close()

  /** What a person has written; what is wrong in it is told in [[word]]. */
  def open(text: String, size: Double): Unit = {
    val asked = text.trim.nn
    // a file with a map is read here too
    open(if (asked.length < 30) asked else "the place", isAnew = false)(Place.read(asked, size))
  }

  /** Fetches and cuts it beside the loop; the city before is shown until the new one is there.
   *
   * @param isAnew the map is fetched though it is on the disk */
  def open(place: Place, isAnew: Boolean = false): Unit = open(place.name.capitalize, isAnew)(place)

  /** @param place beside the loop */
  private def open(name: String, isAnew: Boolean)(place: => Place): Unit = {
    giveUp()
    word = s"$name: looking for the map"
    val work = app.work(s"the map of $name") { _ =>
      val told = (line: String) => word = s"$name: $line"
      val region = if (isAnew) OsmRegion.refresh(place, cache, told) else OsmRegion.open(place, cache, told)
      val views = new CityViews(region)
      views.middle
      (region = region, views = views)
    }
    if (isForgiving) work.onFailure(refuse(name, _))
    opening = work
  }

  /** The city that is shown stays, whatever is wrong with another. */
  private def refuse(name: String, why: Throwable): Unit = {
    opening = null
    menu.isOpen = true
    word = why match {
      case e: OsmException if e.getMessage.nn.contains(name) => e.getMessage.nn
      case e: OsmException => s"$name: ${e.getMessage}"
      case _: OutOfMemoryError => s"$name: there is not enough memory for it, a smaller place may do"
      case e =>
        e.printStackTrace()
        s"$name cannot be shown: $e"
    }
  }

  /** At once, and not as the time goes: the eye is used to its light. */
  def jumpTo(hour: Double): Unit = {
    sky.hour = hour
    eye.jump()
  }

  def giveUp(): Unit = {
    if (opening != null) opening.nn.close()
    opening = null
    word = ""
  }

  private def take(): Unit = {
    val work = opening
    val opened = if (work == null) null else work.result
    if (opened != null) {
      opening = null
      word = ""
      show(opened.region, opened.region.place, opened.views)
    }
  }

  private[city] def show(region: Region, place: Place): Unit = show(region, place, new CityViews(region))

  private def show(region: Region, place: Place, views: CityViews): Unit = {
    val before = shown
    try {
      // the view of the command line is of its own city
      val next = new ShownCity(app, place.name.capitalize, region, views, layers(region), if (before == null) options.view else null)
      if (isForgiving) next.scenery.onFailure(why => app.tell(s"${next.name}: ${why.getMessage}"))
      shown = next
      if (before != null) before.close()
      sky.place = place.middle
      eye.jump()
    } catch {
      case e: Exception if isForgiving && (shown eq before) => refuse(place.name.capitalize, e)
    }
  }

  private def tell(city: ShownCity | Null): Unit = {
    val text = app.text
    if (city == null) {
      // beside the menu, which opens by itself when a place is refused
      val x = if (menu.isOpen) 0.28 else 0.5
      text.line("Prostor: a city", x, y = 0.45, size = 0.05, align = TextAlign.Middle)
      text.line(if (isOpening) word else "Choose another place in the menu", x, y = 0.52, size = 0.026, align = TextAlign.Middle)
    } else {
      val scenery = city.scenery
      if (scenery.share == 0) text.line(city.name, x = 0.5, y = 0.45, size = 0.05, align = TextAlign.Middle)
      if (!scenery.isReady) text.line(CityProgram.wordsOf(city), x = 0.5, y = 0.93, size = 0.026, align = TextAlign.Middle)
      else if (isOpening) text.line(word, x = 0.5, y = 0.93, size = 0.026, align = TextAlign.Middle)
      secondsOfHint += app.dt
      if (!menu.showsKeys && !menu.isOpen) {
        if (secondsOfHint < CityProgram.secondsOfHints) text.line("Tab: menu      F1: keys", x = 0.015, y = 0.97, size = 0.032, align = TextAlign.Left)
        else if (!city.camera.isOnTour) text.line("Tab: menu   F1: keys", x = 0.015, y = 0.983, size = 0.0165, color = LineColor(1, 1, 1).withOpacity(0.7), align = TextAlign.Left)
      }
      if (showsPace) frames.draw()
    }
  }
}


private object CityProgram {
  private val nowhere = CityEye(Pga3dPoint(0, 500, 0), 0, 0)
  /** what comes just now */
  private def wordsOf(city: ShownCity): String = {
    val (all, near) = (city.scenery.cells.shareOfAll, city.scenery.cells.shareOfFiner)
    if (all < 1) f"${city.name}: the land to the horizon, ${100 * all}%.0f %%" else f"${city.name}: streets and houses around, ${100 * near}%.0f %%"
  }

  /** in which they are large */
  private inline val secondsOfHints = 30.0
}
