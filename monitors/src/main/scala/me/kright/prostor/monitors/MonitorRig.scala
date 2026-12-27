package me.kright.prostor.monitors

import me.kright.gametools.pga3d.geom.Pga3dRectangle
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.{DisplayArea, Displays, SavedFields}

import scala.collection.immutable.ArraySeq

/**
 * One monitor before the eyes of a player, or three alike in a row, by what a ruler and a protractor say. Plain numbers for a menu and a file. A width is that
 * of the picture, without the frame around it; its height follows from the pixels, which are square.
 *
 * The field of view follows from the place of the eyes. Who wants a wider one tells a scale: the picture is that for eyes which are so much nearer, and all things look so much smaller
 * than in life.
 *
 * @param count        of a window over all of them; where each has a window of its own there are as many as windows
 * @param width        of one picture
 * @param distance     from the eyes straight to the plane of the middle picture
 * @param leftTurn     of the left monitor towards the player, 0 if it is in line with the middle one
 * @param frame        of one monitor beside its picture. Two monitors meet frame to frame, and there they are turned
 * @param eyesRight    how far the eyes are to the right of the middle of the middle picture, and `eyesUp` above it
 * @param hiddenPixels of a window over all monitors, between two pictures: a driver that corrects frames makes it so much wider and does not show them.
 *                     The frame is told as well
 * @param scaleOfOne   how large the world looks through one monitor: 1 as in life, 0.5 half so; null: the player leaves it to the program
 * @param scaleOfThree the same through three, whose sides have what a wide angle is for */
final case class MonitorRig(count: MonitorCount = MonitorCount.Auto,
                            width: Double = 0.6,
                            distance: Double = 0.7,
                            leftTurn: Double = Math.PI / 4,
                            rightTurn: Double = Math.PI / 4,
                            frame: Double = 0.01,
                            eyesRight: Double = 0,
                            eyesUp: Double = 0,
                            hiddenPixels: Int = 0,
                            scaleOfOne: Double | Null = null,
                            scaleOfThree: Double | Null = null) derives CanEqual {
  MonitorRig.requireIn("width", width, MonitorRig.leastWidth, MonitorRig.greatestWidth)
  MonitorRig.requireIn("distance", distance, MonitorRig.leastDistance, MonitorRig.greatestDistance)
  for ((name, turn) <- ArraySeq("leftTurn" -> leftTurn, "rightTurn" -> rightTurn)) MonitorRig.requireIn(name, turn, 0, Math.PI / 2)
  MonitorRig.requireIn("frame", frame, 0, MonitorRig.greatestFrame)
  MonitorRig.requireIn("eyesRight", eyesRight, -mostAside, mostAside)
  MonitorRig.requireIn("eyesUp", eyesUp, -MonitorRig.mostUp, MonitorRig.mostUp)
  MonitorRig.requireIn("hiddenPixels", hiddenPixels, 0, MonitorRig.mostHidden)
  if (scaleOfOne != null) MonitorRig.requireScale("scaleOfOne", scaleOfOne)
  if (scaleOfThree != null) MonitorRig.requireScale("scaleOfThree", scaleOfThree)

  /** the greatest `eyesRight` and, below zero, the least */
  def mostAside: Double = MonitorRig.mostAside(width)

  /** @param isOverThree whether the window lies over three monitors, as `DeskWindow` knows it */
  def isThree(isOverThree: Boolean): Boolean = count == MonitorCount.Three || (count == MonitorCount.Auto && isOverThree)

  /** [[scaleOfThree]] or [[scaleOfOne]] */
  def scale(isThree: Boolean): Double | Null = if (isThree) scaleOfThree else scaleOfOne

  def withScale(isThree: Boolean, scale: Double | Null): MonitorRig = if (isThree) copy(scaleOfThree = scale) else copy(scaleOfOne = scale)

  /** The desk as it is: the world has its true size, unless the player has told another scale.
   *
   * @param windows in pixels, from left to right: one, or three with a monitor each */
  def displays(windows: ArraySeq[DisplayArea], isOverThree: Boolean = false): Displays = displaysFrom(windows, isOverThree, zoom = 1)(_ => 1)

  /** The same desk for a program with a field of view of its own: eyes have moved straight to the middle picture, or away from it, until that is seen at this angle. It holds until the player has
   * told a scale. The picture goes on over the seams as before.
   *
   * @param fovY of the middle picture, from its top to its bottom, for eyes right before it
   * @param zoom so many times larger than that, or than the player has told */
  def displaysAt(fovY: Double, windows: ArraySeq[DisplayArea], isOverThree: Boolean = false, zoom: Double = 1): Displays =
    displaysFrom(windows, isOverThree, zoom)(halfHeight => scaleAt(fovY, halfHeight))

  /** @param halfHeight of the middle picture, in metres
   * @return the scale at which it is seen at the angle `fovY` */
  def scaleAt(fovY: Double, halfHeight: Double): Double = halfHeight / Math.tan(fovY / 2) / distance

  /** @param usual until the player has told: the distance to be looked from as a share of the true one, by half the height of a picture */
  private def displaysFrom(windows: ArraySeq[DisplayArea], isOverThree: Boolean, zoom: Double)(usual: Double => Double): Displays = {
    val number = if (windows.size == 3 || isThree(isOverThree)) 3 else 1
    val aspect = if (windows.size == 3) windows(1).aspect else windows(0).columns(number, hiddenPixels)(number / 2).aspect
    val halfUp = Pga3dVector(0, width / aspect / 2, 0)
    val told = scale(isThree = number == 3)
    val share = (if (told == null) usual(halfUp.y) else told) * zoom
    val middle = Pga3dRectangle(Pga3dPoint(eyesRight * share, -eyesUp * share, distance * share), halfRight = Pga3dVector(-width / 2, 0, 0), halfUp)

    // a frame lies in the plane of its own picture
    def beside(side: Int, turn: Double): Pga3dRectangle = {
      val away = Pga3dVector(-side * Math.cos(turn), 0, -Math.sin(turn))
      val corner = middle.pointAt(side, 0) + Pga3dVector(-side * frame, 0, 0)
      Pga3dRectangle(corner + away * (frame + width / 2), halfRight = away * (side * width / 2), halfUp)
    }

    val screens = if (number == 1) ArraySeq(middle) else ArraySeq(beside(-1, leftTurn), middle, beside(1, rightTurn))
    Displays(screens, hiddenPixels = if (windows.size == 1) hiddenPixels else 0)
  }

  /** for a file: a line for each number, `width = 0.597` */
  def text: String = SavedFields.textOf(this)
}


object MonitorRig {
  inline val leastWidth = 0.1
  inline val greatestWidth = 3.0
  inline val leastDistance = 0.1
  inline val greatestDistance = 5.0
  inline val greatestFrame = 0.15
  inline val mostUp = 1.0
  inline val mostHidden = 1000
  inline val leastScale = 0.01
  inline val greatestScale = 100.0

  /** farther aside the eyes could be behind a monitor that is turned */
  private[monitors] def mostAside(width: Double): Double = 0.4 * width

  /** The size on the box of a monitor, from corner to corner, as its width.
   *
   * @param aspect of one monitor, the width over the height */
  def widthOf(diagonalInches: Double, aspect: Double): Double = diagonalInches * metresInInch * aspect / Math.hypot(aspect, 1)

  /** [[widthOf]] the other way */
  def inchesOf(width: Double, aspect: Double): Double = width / aspect * Math.hypot(aspect, 1) / metresInInch

  private inline val metresInInch = 0.0254

  /** the reverse of `text`: what is not named is as by default, unknown names are passed over; a number out of its limits is brought within them */
  def parse(text: String): MonitorRig = read(new SavedFields(text, "a rig"))

  /** of a file with more in it */
  private[prostor] def read(saved: SavedFields): MonitorRig = {
    val default = MonitorRig()

    def number(name: String, default: Double, least: Double, greatest: Double): Double =
      Math.clamp(saved.read(name, default)(_.toDoubleOption.filter(_.isFinite)), least, greatest)

    def scale(name: String): Double | Null = saved.read[Double | Null](name, default = null) { text =>
      if (text == SavedFields.none) Some(null) else text.toDoubleOption.filter(_.isFinite).map(Math.clamp(_, leastScale, greatestScale))
    }

    val width = number("width", default.width, leastWidth, greatestWidth)
    MonitorRig(
      count = saved.read("count", default.count)(MonitorCount.named),
      width = width,
      distance = number("distance", default.distance, leastDistance, greatestDistance),
      leftTurn = number("leftTurn", default.leftTurn, 0, Math.PI / 2),
      rightTurn = number("rightTurn", default.rightTurn, 0, Math.PI / 2),
      frame = number("frame", default.frame, 0, greatestFrame),
      eyesRight = number("eyesRight", default.eyesRight, -mostAside(width), mostAside(width)),
      eyesUp = number("eyesUp", default.eyesUp, -mostUp, mostUp),
      hiddenPixels = Math.clamp(saved.read("hiddenPixels", default.hiddenPixels)(_.toIntOption).toLong, 0, mostHidden),
      scaleOfOne = scale("scaleOfOne"),
      scaleOfThree = scale("scaleOfThree"))
  }

  private def requireScale(name: String, scale: Double): Unit = requireIn(name, scale, leastScale, greatestScale)

  // NaN is in no range
  private def requireIn(name: String, value: Double, least: Double, greatest: Double): Unit = {
    if (!(value >= least && value <= greatest)) throw new IllegalArgumentException(s"a rig: $name is from $least to $greatest, not $value")
  }
}
