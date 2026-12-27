package me.kright.prostor.examples

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.engine.*
import me.kright.prostor.engine.panel.LoadingPanel
import me.kright.prostor.model.*
import org.lwjgl.glfw.GLFW.GLFW_KEY_N

import scala.util.Using

/** Paintings of 2048×2048 on a plain, and a camera that goes from one to another by the shortest way. Both are made beside the loop, for seconds, and a panel
 * tells how far they are. N makes another gallery while this one is seen. */
@main def gallery(options: String*): Unit = {
  Using.resource(new ProstorApp("Gallery", 1280, 720, HeadlessRun.of(options), panels = true))(playGallery(_))
}

/** @param side pixels of a painting */
def playGallery(app: ProstorApp, side: Int = 2048): Unit = {
  val panel = new LoadingPanel(app)
  app.build("floor")(Model(SolidMesh.box("floor", Pga3dAABB(Pga3dPoint(-60, -1, -60), Pga3dPoint(60, 0, 60))), Material("floor", baseColor = LinearColor(0.3, 0.3, 0.28), roughness = 0.9, diffuseRoughness = 0.6)))
  var coming: Hall | Null = new Hall(app, seed = 1, side)
  var shown: Hall | Null = null
  var seed = 1

  while (app.nextFrame()) {
    if (coming != null && coming.isReady) {
      if (shown != null) shown.close()
      coming.show()
      shown = coming
      coming = null
    }
    if (coming == null && app.input.wasPressed(GLFW_KEY_N)) {
      seed += 1
      coming = new Hall(app, seed, side)
    }
    panel.draw(isAlone = shown == null || !app.isWorldReady)
    app.draw(app.look(if (shown == null) Pga3dMotor.id else shown.pose(app.time)))
  }
}
