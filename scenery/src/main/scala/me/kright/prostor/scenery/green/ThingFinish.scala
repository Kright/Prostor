package me.kright.prostor.scenery.green

/** What a face of a [[ThingShape]] is made of, for the shader of [[ThingMaterial]]: its number is the u of its vertices. Those from [[LampGlass]] on glow at night. Models in the cache keep these numbers: who puts one between them raises the versions of all that is made of them.
 *
 * @param nits of its glow from where it is the brightest */
enum ThingFinish(val nits: Double = 0) derives CanEqual {
  case Matte, Gloss, Metal, Glass, Cloth, Leaves
  /** in the colour of the car, which its scale tells: [[CarPaint]] */
  case CarPaint
  /** in that of the band of a [[Livery]] */
  case CarBand
  case LampGlass extends ThingFinish(nits = 350)
  case HeadLight extends ThingFinish(nits = 4000)
  case TailLight extends ThingFinish(nits = 90)
  case Signal extends ThingFinish(nits = 400)
}
