package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

import scala.collection.immutable.ArraySeq

/** What the menu goes to: an hour of a day under its clouds, and a place in the air from which it is seen.
 *
 * @param words      what one looks at
 * @param solarHour  12 is noon
 * @param moonPhase  0.5 is full; null for the moon of the almanac on that day
 * @param cover      of the clouds, and of the high ones
 * @param areLampsOn those of the plane
 * @param compared   what makes this picture, to be switched there
 * @param view       where the eyes look, if not ahead: the plane is flown by the keys then
 * @param speed      m/s
 * @param throttle   where its lever stands at first */
enum Sight(val title: String, val words: String, val solarHour: Double, val dayOfYear: Int, val moonPhase: Double | Null, val cover: Double, val high: Double,
           val areLampsOn: Boolean, val place: Pga3dPoint, val look: Pga3dVector, val compared: Comparisons => ArraySeq[Comparison],
           val view: Pga3dVector | Null = null, val speed: Double = 70, val throttle: Double = Hands.usualThrottle) derives CanEqual {
  def looksAside: Boolean = view != null

  /** to take off or to land: one begins there anew, and not with the race */
  def isOnField: Boolean = this == TakeOff || this == Final

  /** on its wheels at the beginning of the strip: [[Race.stand]] */
  case TakeOff extends Sight("runway: take off", "The engine is idle: Shift for the throttle, then look a little higher at 150 km/h. The wheels are springs, and a ray down each leg tells how far the ground is.",
    9.5, 258, null, cover = 0.3, high = 0.45, areLampsOn = false, Archipelago.runway.point(25 - Archipelago.runway.length / 2, 0), Archipelago.runway.ahead + Pga3dVector(0, 0.1, 0),
    it => ArraySeq(it.shadows, it.edges), speed = 0, throttle = 0)

  /** 1.7 km before the place where it is to touch, on the right way down, the lamps of the strip are lit */
  case Final extends Sight("on final", "The strip is ahead. The four lamps on its left are two white and two red on the right way down, more white too high, more red too low. Close the throttle over its edge and raise the nose slowly.",
    18.35, 258, 0.36, cover = 0.38, high = 0.45, areLampsOn = true, Archipelago.runway.point(FieldPilot.touch - Archipelago.runway.length / 2 - 1700, 0, up = 1 + 1700 * FieldPilot.slope),
    Archipelago.runway.ahead + Pga3dVector(0, 0.115, 0), it => ArraySeq(it.glare, it.eye, it.shadows), speed = FieldPilot.speed, throttle = 0.27)

  case Noon extends Sight("noon", "The land, the woods and the houses are made by numbers at the start. The clouds have a volume, and their shadows go over it.",
    12.3, 258, null, cover = 0.38, high = 0.45, areLampsOn = false, Pga3dPoint(2300, 380, 2100), Pga3dVector(-1, -0.03, -1.1), it => ArraySeq(it.clouds, it.edges, it.size))

  case Morning extends Sight("long shadows", "The sun is low: each tree, each house and the plane itself cast a shadow, sharp nearby and softer afar.",
    7.4, 258, null, cover = 0.15, high = 0.45, areLampsOn = false, Pga3dPoint(700, 95, -950), Pga3dVector(450, 5, 620), it => ArraySeq(it.shadows, it.edges))

  case Sea extends Sight("the sea", "Long waves overtake short ones, as in deep water. They mirror the sky and end in foam, and the bottom shines through where it is shallow.",
    16.2, 258, null, cover = 0.3, high = 0.45, areLampsOn = false, Pga3dPoint(-2550, 60, 1700), Pga3dVector(-0.12, 0, -1), it => ArraySeq(it.clouds, it.edges, it.size))

  /** the wing from below, and the flank, over the shore */
  case Reflections extends Sight("reflections", "With rays the shore and the hills are in the wing and the flank: plain in polished metal, a gleam in lacquer.",
    15.5, 258, null, cover = 0.3, high = 0.45, areLampsOn = false, Pga3dPoint(900, 130, -700), Pga3dVector(-1, 0, 0), it => ArraySeq(it.skin), view = Pga3dVector(0.35, 0.28, 1))

  /** towards the sun */
  case Sunset extends Sight("sunset", "The colours are not painted: light goes through the air of the Earth, and the hour and the haze make them.",
    17.55, 258, 0.36, cover = 0.38, high = 0.45, areLampsOn = false, Pga3dPoint(2600, 130, 250), Pga3dVector(-1, 0.03, 0.03), it => ArraySeq(it.glare, it.clouds))

  /** a sea of them below, the low sun ahead */
  case AboveClouds extends Sight("above the clouds", "These are the same clouds that were seen from below. Dive: one can fly into them, through them, and out over the sea.",
    17.2, 258, 0.36, cover = 0.62, high = 0.3, areLampsOn = false, Pga3dPoint(2600, 2050, 250), Pga3dVector(-1, -0.02, 0.1), it => ArraySeq(it.clouds, it.size))

  /** towards the lamps of a village */
  case Dusk extends Sight("dusk, a village", "Each lantern is a lamp in candelas that lights the houses around it and casts shadows, and so do the lamps of the plane.",
    18.7, 258, 0.36, cover = 0.38, high = 0.45, areLampsOn = true, Pga3dPoint(700, 95, -950), Pga3dVector(450, 10, 620), it => ArraySeq(it.shadows, it.glare, it.eye))

  /** the moon is nearly full, over the open sea */
  case Moonlight extends Sight("moonlight", "The moon stands where it does on that evening of September. Its light is 400 000 times weaker than the sun's, and the eye gets used to it.",
    19.1, 268, null, cover = 0.14, high = 0.1, areLampsOn = false, Pga3dPoint(2900, 120, 1500), Pga3dVector(0.9, 0.08, 0.3), it => ArraySeq(it.eye, it.glare, it.clouds))

  /** the moon is new */
  case Stars extends Sight("stars", "Real stars and planets, each in its place and as bright as it is. They turn with the hour: hold [ or ].",
    0, 254, null, cover = 0.05, high = 0, areLampsOn = false, Pga3dPoint(-2300, 250, 2200), Pga3dVector(-0.6, 0.3, 0.8), it => ArraySeq(it.stars, it.twinkling, it.eye, it.glare))
}
