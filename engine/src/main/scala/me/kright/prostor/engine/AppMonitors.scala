package me.kright.prostor.engine

import me.kright.prostor.monitors.{DeskWindow, MonitorRig, WindowSpread}
import me.kright.prostor.view.DisplayArea

import scala.collection.immutable.ArraySeq

/** The monitors that the first window of an app is on: how far it goes over them, by F11 or by the settings, and how they stand before the player. */
final class AppMonitors private[engine](app: ProstorApp) {
  /** of the settings that were followed last: the window may be elsewhere by now, by the hand of the user or since a monitor is gone */
  private var followed = WindowSpread.Window
  private val ofNoMonitor = ArraySeq(app.title)
  /** whether what the program looks through can be three displays; by its last `look` */
  private[engine] var canShowThree = true
  /** the angle that the program has asked its last `look` for; 0 if it was for the true size, or for displays of its own */
  private[engine] var usualFovY = 0.0

  /** null without a window */
  def desk: DeskWindow | Null = app.windows(0).desk

  /** what the player has told, in the settings of this frame under the middle monitor of three or the one the window is on; before that what is known of a usual desk */
  def rig: MonitorRig = rigOf(app.drawnSettings)

  /** goes into the settings, so it is seen from the next frame on; [[guess]] is not kept, and is told again at another start */
  def rig_=(told: MonitorRig): Unit = {
    val settings = app.settings
    app.settings = if (told == guess) settings.copy(rigs = settings.rigs -- names) else settings.copy(rigs = settings.rigs.updated(names(0), told))
  }

  /** whether the player has told anything of these monitors */
  def isTold: Boolean = toldIn(app.drawnSettings) != null

  private[engine] def rigOf(settings: AppSettings): MonitorRig = {
    val told = toldIn(settings)
    if (told == null) guess else told
  }

  private def toldIn(settings: AppSettings): MonitorRig | Null = {
    val names = this.names
    var i = 0
    while (i < names.size && !settings.rigs.contains(names(i))) i += 1
    if (i == names.size) null else settings.rigs(names(i))
  }

  /** by its size; of a run without a window as [[HeadlessRun]] says */
  def isOverThree: Boolean = {
    val run = app.headless
    val desk = this.desk
    if (run != null) run.isOverThree else desk != null && desk.isOverThree
  }

  /** whether `app.look(pose, app.rig)` looks through three displays: the window lies over three monitors, or the player wants it so */
  def areThree: Boolean = app.windows.size == 3 || rig.isThree(isOverThree)

  /** Where panels open, in pixels of the window: on the middle one of three monitors, else anywhere in it, for a third of a small window is too narrow. */
  def panelArea: DisplayArea = if (isOverThree) app.middleDisplay else DisplayArea(0, 0, app.windows(0).width, app.windows(0).height)

  def spread: WindowSpread = {
    val desk = this.desk
    if (desk == null) WindowSpread.Window else desk.spread
  }

  /** at once, and in the settings for the next start; three monitors where they cannot be are one, and [[refusal]] tells why */
  def spread_=(asked: WindowSpread): Unit = {
    val desk = this.desk
    if (desk != null) {
      desk.spread = asked
      keep(asked)
    }
  }

  /** as F11: from a window to one monitor, to three where they can be, and back */
  def turn(): Unit = {
    val desk = this.desk
    if (desk != null) spread = desk.next(takesThree = canShowThree)
  }

  /** why F11 goes to one monitor and not to three, in words for a player; null if it goes to three */
  def refusal: String | Null = {
    val desk = this.desk
    if (desk == null) "there is no window"
    else if (desk.refusal == null && !canShowThree) "this program shows its picture on one monitor"
    else desk.refusal
  }

  /** what the panel has done to the window goes into the settings */
  private[engine] def keep(spread: WindowSpread): Unit = {
    followed = spread
    if (app.settings.spread != spread) app.settings = app.settings.copy(spread = spread)
  }

  /** once a turn: those that another start or a menu has brought */
  private[engine] def follow(settings: AppSettings): Unit = if (settings.spread != followed && settings.spread == app.settings.spread) {
    followed = settings.spread
    val desk = this.desk
    if (desk != null) desk.spread = followed
  }

  private def guess: MonitorRig = {
    val desk = this.desk
    if (desk == null) AppMonitors.unknown else desk.desk.guess
  }

  private def names: ArraySeq[String] = {
    val desk = this.desk
    if (desk == null || desk.desk.names.isEmpty) ofNoMonitor else desk.desk.names
  }
}


private object AppMonitors {
  private val unknown = MonitorRig()
}
