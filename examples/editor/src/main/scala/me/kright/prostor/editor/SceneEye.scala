package me.kright.prostor.editor

import me.kright.prostor.engine.{AppEye, ProstorApp}
import me.kright.prostor.scenefile.LayoutSky

import java.util.Objects

/** The eye of who builds a scene: it gets used to light as any does, and to another hour at once: a night after noon would be black for seconds. */
private[editor] final class SceneEye(app: ProstorApp, eye: AppEye, scene: EditedScene) {
  private var sky: LayoutSky | Null = scene.standing.layout.sky
  private var isBehind = false
  private var sinceJump = 0.0

  /** after `nextFrame`, before `draw` */
  def follow(): Unit = {
    val now = scene.standing.layout.sky
    isBehind ||= !Objects.equals(now, sky)
    sky = now
    sinceJump += app.dt
    // the picture stands still for a jump: one in each frame of a drag would show nothing
    if (isBehind && sinceJump > SceneEye.secondsBetweenJumps) {
      isBehind = false
      sinceJump = 0
      eye.jump()
    }
    eye.follow()
  }
}


private object SceneEye {
  private inline val secondsBetweenJumps = 0.15
}
