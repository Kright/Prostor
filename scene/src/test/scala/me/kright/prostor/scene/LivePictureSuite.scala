package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.model.{Material, MaterialSlot, Mesh, Model, Uv}
import me.kright.prostor.tone.PictureMips
import me.kright.prostor.vulkan.VulkanDevice
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.{GpuStruct, GpuTexture, Pad}

import scala.collection.immutable.ArraySeq

/** @param unscale 1 over the scale of the picture, to get cd/m² back */
final case class LiveScreen(picture: GpuTexture, unscale: Float, pad: Pad[8] = Pad()) derives GpuStruct

/** a screen in the world whose picture is drawn in the same frame */
class LivePictureSuite extends SceneSuite {
  private def screenOf(picture: HdrPicture): MaterialType[LiveScreen] = MaterialType("screen",
    """Surface surface(SurfacePoint at, MaterialRow row, LiveScreen own) {
      |  Surface s = standardSurface(at, row);
      |  s.emission = sampled(own.picture, at.uv).rgb * own.unscale;
      |  return s;
      |}""".stripMargin)((_, _) => LiveScreen(picture.resolved.whole.texture, (1 / picture.scale).toFloat))

  /** a head that moves by a millimetre a frame before a screen of 16 cm that is turned away, 0.7 m off; what of the light of its pixels changes from frame to frame */
  private def flicker(hasMips: Boolean)(using VulkanDevice): Double = withScope { scope =>
    val screen = scope(new HdrPicture("test/screen", 640, 360, mips = hasMips))
    val mips = scope(new PictureMips(glsl))
    val lines = scope(new Lines(glsl))
    val ofScreen = Viewpoint(Camera(Pga3dMotor.id, fovY = 1, aspect = 640.0 / 360), screen)
    for (i <- -60 to 60) lines.add(Pga3dPoint(0.15 * i, -5, 10), Pga3dPoint(0.15 * i + 0.4, 5, 10), LineColor.white, width = 1.5)
    val scene = scope(new Scene(glsl, new PlainEnvironment(Radiance(0, 0, 0), Radiance(0, 0, 0), DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(0, 0, 0))),
      HdrPicture.formats(), new OneVersion(0), ArraySeq(screenOf(screen))))
    val sheet = Mesh("sheet", FlatArray.from(ArraySeq(Pga3dPoint(0.08, -0.045, 0), Pga3dPoint(-0.08, -0.045, 0), Pga3dPoint(-0.08, 0.045, 0), Pga3dPoint(0.08, 0.045, 0))),
      Array(0, 1, 2, 0, 2, 3), uvs = FlatArray.from(ArraySeq(Uv(0, 1), Uv(1, 1), Uv(1, 0), Uv(0, 0))))
    val turned = Pga3dTranslator.addVector(Pga3dVector(0, 0, 0.7)).geometric(Pga3dRotor(Math.cos(0.5), xy = 0, xz = Math.sin(0.5), yz = 0))
    scene.add(scene.load(Model(sheet, Material("screen", doubleSided = true, slot = MaterialSlot("screen", Map.empty, Map.empty)))), turned)

    val seen = withPicture(TestStreet.oneDisplay(Pga3dMotor.id, 640, 400)) { picture =>
      picture.exposure = screen.exposure
      ArraySeq.tabulate(12) { frame =>
        val viewpoint = TestStreet.oneDisplay(Pga3dTranslator.addVector(Pga3dVector(0.001 * frame, 0, 0)).toMotor, 640, 400)
        device.queue.run("test/live") { list =>
          list.render(screen.cleared)(_ => ())
          lines.draw(list, ofScreen, screen)
          screen.resolve(list)
          if (hasMips) mips.fill(list, screen.resolved)
          draw(list, scene, viewpoint, picture)
        }
        HdrTestPixels.of(picture)
      }
    }
    seen(0).save(s"live-screen-${if (hasMips) "with" else "without"}-mips")
    val white = HdrPicture.white
    val changed = seen.zip(seen.drop(1)).map((a, b) => a.all.map((x, y) => Math.abs(a.texel(x, y, 0) - b.texel(x, y, 0)) / white).sum).sum / 11
    changed / (seen(0).all.map((x, y) => seen(0).texel(x, y, 0) / white).sum)
  }

  deviceTest("a screen seen small and aslant by a moving head flickers without its mips, and much less with them") {
    val (without, withMips) = (flicker(hasMips = false), flicker(hasMips = true))
    info(f"of the light changes from frame to frame: ${100 * without}%.1f %% without mips, ${100 * withMips}%.1f %% with them")
    assert(withMips < 0.5 * without)
  }
}
