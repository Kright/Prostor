package me.kright.prostor.engine

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.view.*
import me.kright.prostor.glsl.GlslReplacement
import me.kright.prostor.light.{Beam, Lamp, LampColor, LightGlsl}
import me.kright.prostor.model.*
import me.kright.prostor.tone.{MonitorChart, PictureMips, ScreenChart}
import me.kright.prostor.raytracing.RayMaterial
import me.kright.prostor.scene.{SceneView, ShaderCompiling}
import me.kright.prostor.sky.{Almanac, Clouds, EarthSky}
import me.kright.prostor.smoke.Smoke
import me.kright.prostor.vulkan.*

import java.time.Instant
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** texts of a program in place of the engine's, given to the app */
class AppShadersSuite extends ProstorAppTests {
  private val sky = "\nvec3 skyRadiance(uvec2 data, vec3 from, vec3 direction, float roughness) { return vec3(0.0, 0.0, 900.0); }\n" +
    "vec3 skyBehind(uvec2 data, vec3 from, vec3 direction) { return vec3(0.0, 0.0, 900.0); }\n"
  private val lit = "struct Lit { vec3 nits; float behind; };\nLit lit(Surface s, SurfacePoint at) { return Lit(vec3(500.0, 0.0, 0.0), 0.0); }"

  private def app(card: VulkanPhysicalDevice, environment: Environment, shaders: GlslReplacement*): ProstorApp =
    new ProstorApp("test", 160, 90, new HeadlessRun(frames = 100), environment = environment, shaders = shaders.to(ArraySeq),
      validation = VulkanValidation.Core, card = sameAs(card), cache = null)

  private def evening(clouds: Clouds | Null): EarthSky =
    new EarthSky(Almanac(latitude = 0.97, longitude = 0.66).at(Instant.parse("2026-06-21T15:00:00Z")), clouds = clouds)

  private def withBox(app: ProstorApp): Unit = app.build("box") {
    Model(SolidMesh.box("box", Pga3dAABB(Pga3dPoint(-1, -1, 4), Pga3dPoint(1, 1, 6))), Material("paint"))
  }

  cardTest("one argument reaches the scene, the sky and the tone, and the passes of the program") { card =>
    val instead = ArraySeq(new GlslReplacement("lit", lit), new GlslReplacement("sky", s"#define skyRadiance engineRadiance\n#define skyBehind engineBehind\n${EngineGlsl("sky").text}\n#undef skyRadiance\n#undef skyBehind$sky"),
      new GlslReplacement("srgb", "vec3 srgb(vec3 light) { return light.bgr; }"), new GlslReplacement("dots.frag", "layout(location = 0) out vec4 color;\nvoid main() { color = vec4(toFrame(vec3(0.0, 700.0, 0.0), push.views.at[0].scale), 1.0); }"))
    Using.resource(app(card, evening(clouds = null), instead*)) { app =>
      withBox(app)
      app.exposure = 1 / 1000.0
      Using.resource(new TestDots(app.glsl)(using app.device)) { dots =>
        for (_ <- 0 until 2) {
          assert(app.nextFrame())
          val viewpoint = app.look(Pga3dMotor.id)
          app.draw(viewpoint)(dots.draw(_, app.picture, app.picture.kept, viewpoint, ArraySeq(Dot(Pga3dPoint(2, 1.5, 5), radius = 6, Radiance(1, 1, 1)))))
        }
        val box = app.pixel(80, 45).radiance
        assert(Math.abs(box.r / 500 - 1) < 5e-3 && box.g < 5, "the air before it is thin")
        val corner = app.pixel(2, 2)
        assert(corner.isBackground && Math.abs(corner.radiance.b / 900 - 1) < 2e-3 && corner.radiance.r == 0)
        val shown = shownBy(app)
        assert(shown.rgba(80, 45)(2) > 100 && shown.rgba(80, 45)(0) < 20, "red is shown as blue")
        assert(shown.all.exists((x, y) => shown.rgba(x, y)(1) > 100 && shown.rgba(x, y)(2) < 20), "the dot is green")
      }
      assert(app.glsl.unused.isEmpty && !app.report.contains("not in any shader"))
    }
  }

  cardTest("every piece of the shaders that an app compiles is among those of EngineGlsl") { card =>
    Using.resource(new ProstorApp("test", 160, 90, new HeadlessRun(frames = 100), environment = new Smoke(evening(Clouds()), LightGlsl.airLight), inspector = true, card = sameAs(card), cache = null, hasRays = true,
      hasMeshlets = true, compiling = ShaderCompiling.Beforehand)) { app =>
      import app.given
      withBox(app)
      app.build("chrome")(Model(SolidMesh.box("chrome", Pga3dAABB(Pga3dPoint(-1, -1, 8), Pga3dPoint(1, 1, 9))), RayMaterial(Material("chrome"))))
      new AppEye(app)
      app.lines
      app.floorGrid.isShown = true
      app.text
      app.view = SceneView.Overdraw
      app.scene.preparePicks()
      app.lights.add(Lamp(Beam.point(100), LampColor.white, reach = 10), Placement.at(0, 3, 5))
      app.scope(new PictureMips(app.glsl))
      app.scope(new ScreenChart(app.glsl))
      app.scope(new MonitorChart(app.glsl))
      emptyTurn(app)
      val ofRays = if (app.limits.hasRays) Set.empty else Set("gather_rays.comp", "ray_frame", "ray_reflections", "ray_thing", "rays_viewed", "versions_ready")
      val ofTriangles = if (app.device.has(VulkanFeature.Barycentrics)) "triangle_unknown" else "triangle_pixels"
      val ofType = Set("ray", "ray, own", "after ray")
      assert(app.glsl.names.toSet -- ofType == EngineGlsl.shaders.flatMap(_.pieces).map(_.name).toSet - "plain_environment" - "smoke_far" - "no_lamps" - "view_unlit" - ofTriangles -- ofRays)
    }
  }

  cardTest("a name that no shader has is refused before the first frame, with the file and those there are; one that is not used is in the report") { card =>
    Using.resource(app(card, ClearNoon(), new GlslReplacement("litt", lit, "mods/lit.glsl"))) { app =>
      val message = intercept[IllegalArgumentException](app.nextFrame()).getMessage.nn
      assert(message.startsWith("test: mods/lit.glsl for `litt`, and no shader has such a piece; there are aerial.comp, ") && message.contains(", lit, "))
    }
    Using.resource(app(card, ClearNoon(), new GlslReplacement("eye_tone.frag", "none", "mods/tone.glsl"))) { app =>
      emptyTurn(app)
      assert(app.report.endsWith("\nnot in any shader by now: mods/tone.glsl for `eye_tone.frag`"))
      assert(intercept[IllegalArgumentException](new AppEye(app)).getMessage.nn.contains("mods/tone.glsl:1: error: "))
    }
  }
}
