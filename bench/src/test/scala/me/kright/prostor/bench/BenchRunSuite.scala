package me.kright.prostor.bench

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.AppSettings
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.examples.street.StreetModels
import me.kright.prostor.glsl.GlslReplacement
import me.kright.prostor.model.{Material, Model, Placement, SolidMesh}
import me.kright.prostor.scene.TestShapes
import me.kright.prostor.vulkan.{VulkanDeviceSuite, VulkanFeature}

import scala.collection.immutable.ArraySeq
import scala.util.{Random, Using}

/** the scene of the README too */
class BenchRunSuite extends VulkanDeviceSuite {
  private val alley = new BenchScene("alley", "what only this scene shows")((app, _) => {
    app.build("tree", FlatArray.from(ArraySeq.tabulate(9)(i => Placement.at(3.0 * i - 12, 0, 12))))(StreetModels.tree(new Random(1)))
    val view = app.look(new FlyingCamera(Pga3dPoint(0, 2, 0)).pose)
    () => BenchView(view)
  })

  private def drawn(scene: BenchScene, card: String): (BenchPicture, FrameFacts) = Using.resource(new BenchModels) { models =>
    Using.resource(new BenchRun(scene, models, card)) { run =>
      run.draw(scene.frames)
      (BenchPicture.of(run.app), run.facts)
    }
  }

  cardTest("a scene is the same twice, and shows something") { card =>
    val ((first, facts), (second, again)) = (drawn(alley, card.name), drawn(alley, card.name))
    assert(first.hash == second.hash && facts == again)
    assert(facts.lines.toMap.apply("triangles").toInt > 100)
    assert((0 until first.shown.width * first.shown.height).map(first.shown(_, 0)).distinct.size > 10)
  }

  cardTest("a shader that adds a thousandth to one pixel is told, and where") { card =>
    def lit(more: String): ArraySeq[GlslReplacement] = ArraySeq(new GlslReplacement("lit",
      s"""struct Lit { vec3 nits; float behind; };
         |Lit lit(Surface s, SurfacePoint at) { return Lit(3000.0 * s.normal.yyy + 3000.0 $more, 0.0); }""".stripMargin))

    def wall(shaders: ArraySeq[GlslReplacement]): BenchScene = new BenchScene("wall", "", shaders = shaders)((app, _) => {
      app.build("wall")(Model(TestShapes.wall(3), Material("white", doubleSided = true)))
      val view = app.look(new FlyingCamera(Pga3dPoint(0, 0, -2)).pose)
      () => BenchView(view)
    })

    val (before, facts) = drawn(wall(lit("")), card.name)
    val (after, same) = drawn(wall(lit("+ (ivec2(gl_FragCoord.xy) == ivec2(480, 299) ? 100.0 : 0.0)")), card.name)
    val difference = new PictureDifference(before, after).light.nn
    assert(difference.count == 1 && difference.worst == 299 * 960 + 480)
    assert(same == facts)
  }

  cardTest("a scene with meshlets draws fewer triangles, and the picture of all of them") { card =>
    val ball = new BenchScene("ball", "", settings = AppSettings(lodPixels = 0.01))((app, _) => {
      app.build("ball")(Model(SolidMesh.sphere("ball", radius = 1, rings = 64), Material("stone")))
      val view = app.look(new FlyingCamera(Pga3dPoint(0, 0, -2)).pose)
      () => BenchView(view)
    })
    val ((plain, uncut), (whole, all), (pieces, left)) = (drawn(ball, card.name), drawn(ball.withMeshlets(areCulled = false), card.name), drawn(ball.withMeshlets(), card.name))
    assert(whole.hash == plain.hash && pieces.hash == plain.hash)
    assert(all.triangles == uncut.triangles && left.triangles.toInt > 0)
    assert(!card.features.contains(VulkanFeature.DrawIndirectCount) || left.triangles.toInt < 0.7 * all.triangles.toInt)
  }
}
