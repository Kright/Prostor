package me.kright.prostor.sky

import me.kright.gametools.mathutil.MathUtil
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.DirectionalLight

/** What shines on clouds. They are lit by a sun that has set for the ground, and the air under them by its dusk. When no cloud sees it any more the light of the moon comes evenly. */
private[sky] object CloudLight {
  /** how much of the light of the moon has come: 0, and clouds have that of the sun, until it is 6 degrees under the horizon, 1 from 11 on */
  def moonShare(sky: SkyEnvironment): Double = {
    if (sky.heavens.towardsMoon == null) 0 else MathUtil.smoothStep((-0.1045 - sky.heavens.sun.y) / 0.0863)
  }

  def bodyOf(sky: SkyEnvironment): SkyBody = sky.data.eye.bodies.elements(if (moonShare(sky) == 0) 0 else 1)

  /** null for one that gives next to nothing there */
  def onGround(sky: SkyEnvironment): DirectionalLight | Null = {
    val towards = bodyOf(sky).towards
    var i = 0
    while (i < sky.lights.length) {
      if ((sky.lights(i).towards antiDotI towards) > 0.99999) return sky.lights(i)
      i += 1
    }
    null
  }

  /** where it is seen now */
  def towards(sky: SkyEnvironment): Pga3dVector = {
    val light = onGround(sky)
    if (light == null) bodyOf(sky).towards else light.towards
  }
}
