package me.kright.prostor.sky

/** What clouds cost, and how fine they are.
 *
 * @param side      texels of the picture of half the directions, along a side: 2048 are 175 MB of memory for each viewpoint and as much again once it is near clouds or over them, 1024 a quarter of that and under a
 *                  half of the time; the high layer and the shadow have half of it
 * @param steps     along a ray, for a metre of distance over a metre of a step; with 48 bands are seen
 * @param seconds   in which the picture is computed anew, a part in each frame
 * @param nearTexel radians, how fine clouds are within 3 km of who is among them or over them; computed anew for each frame, at 0.0068 in under a half of the time */
final case class CloudsDetail(side: Int = 2048, steps: Int = 64, seconds: Double = 0.5, nearTexel: Double = 0.0034) derives CanEqual {
  require(side >= 256 && side <= 4096 && side % 256 == 0 && steps > 0 && seconds > 0 && nearTexel >= 0.001 && nearTexel <= 0.1,
    s"$this: a side of 256 to 4096 by steps of 256, a nearTexel of 0.001 to 0.1")
}


object CloudsDetail {
  /** for a weak card, a third of the time and a quarter of the memory; clouds are a little softer */
  val light: CloudsDetail = CloudsDetail(side = 1024, seconds = 1, nearTexel = 0.0068)
}
