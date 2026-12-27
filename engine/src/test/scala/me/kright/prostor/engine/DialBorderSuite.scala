package me.kright.prostor.engine

import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.importer.MeshShapes
import me.kright.prostor.model.*
import me.kright.prostor.view.HdrTestPixels

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** a dial in its rim before a bright wall, 180 pixels wide, as a driver sees one */
class DialBorderSuite extends ProstorAppTests {
  private val black = Material("black", baseColor = LinearColor(0, 0, 0), roughness = 1)
  private val bright = Material("bright", emission = LinearColor(1e6, 1e6, 1e6))
  private val wall = 1e6

  private def disc(using Arena): Mesh = MeshShapes.ring(inner = 0, outer = 0.4, corners = 128)

  private def rim(using Arena): Mesh = MeshShapes.ring(inner = 0.4, outer = 0.5, corners = 100)

  private def behind(using Arena): MeshPart = MeshPart(SolidMesh.box("wall", Pga3dAABB(Pga3dPoint(-5, -5, 1), Pga3dPoint(5, 5, 1.1))), bright)

  for ((name, dial) <- Vector[(String, Arena ?=> ArraySeq[MeshPart])](
    ("two parts of a node", ArraySeq(MeshPart(disc, black), MeshPart(rim, black))),
    ("two loose pieces of a mesh", ArraySeq(MeshPart(MeshShapes.joined(disc, rim), black))))) {
    cardTest(s"$name: no pixel between them is of what is behind, though each has fewer corners") { card =>
      Using.resource(headlessApp(card, frames = 10, width = 400, height = 400)) { app =>
        val model = app.build("dial")(Model(Node("dial", parts = dial :+ behind)))
        app.scene.move(model.root, Placement.at(0, 0, 1.65).pose)
        emptyTurn(app)
        app.nextFrame()
        app.draw(app.look(Pga3dMotor.id))
        val pixels = HdrTestPixels.of(app.picture)(using app.device)
        val shares = for ((x, y) <- pixels.all; if Math.hypot(x - 199.5, y - 199.5) < 0.47 / 0.0045) yield pixels.nits(x, y).g / wall
        val metresInPixel = 2 * 1.65 * Math.tan(0.5) / 400
        assert(model.model.nn.model.root.parts.init.forall(_.mesh.lods(1).error < metresInPixel), "a coarser version is drawn")
        // a slit narrower than a pixel may take half of its samples
        assert(shares.max < 0.6 && shares.count(_ > 0.1) < 0.01 * shares.size)
      }
    }
  }
}
