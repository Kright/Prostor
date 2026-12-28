package me.kright.prostor.scene

import me.kright.prostor.view.*
import me.kright.prostor.model.*
import me.kright.prostor.scene.gpu.MaterialTable
import me.kright.prostor.scene.pipeline.{DrawKind, MaterialPipelines, ScenePipelines, SideBySide}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.{GpuStruct, Pad}

import java.util.concurrent.{Callable, CountDownLatch, Executors, TimeUnit}
import scala.collection.immutable.ArraySeq
import scala.util.Using

final case class Plain(value: Float, pad: Pad[12] = Pad()) derives GpuStruct

class MaterialPipelinesSuite extends MaterialSuite {
  private val sphere = TestShapes.sphere(rings = 16)
  private val states = ArraySeq(MaterialState.Opaque, MaterialState.CutOut(0.5), MaterialState.Marking(), MaterialState.Blended)

  private def pipelines(types: MaterialType[?]*)(using VulkanDevice): MaterialPipelines = new MaterialPipelines(glsl, dark.glsl, PlainLighting, types.to(ArraySeq))

  private def plainType(name: String, surface: String, movement: VertexMovement | Null = null): MaterialType[Plain] = {
    MaterialType(name, surface, movement)((slot, _) => Plain(slot.numbers("value").toFloat))
  }

  private def refusal(materialType: MaterialType[?])(using VulkanDevice): String = withScope { scope =>
    val made = scope(pipelines(materialType))
    intercept[IllegalArgumentException](made.prepare(materialType.name, HdrPicture.formats())).getMessage.nn
  }

  for (samples <- ArraySeq(1, 4); layers <- ArraySeq(1, 2)) {
    deviceTest(s"every type draws as opaque, cut-out, marking and blended, of one side and of two, $samples samples, $layers layers") {
      withDraws(dark, TestTypes.tinted, TestTypes.swinging) { draws =>
        withScope { scope =>
          val white = TestShapes.plain("white", 255, 255, 255)
          val slots = Map("tinted" -> TestTypes.tintedSlot(1, 1, 1, white), "swinging" -> TestTypes.swingingSlot(0))

          val names = draws.pipelines.types.map(_.name)
          val things = for ((name, row) <- names.zipWithIndex; (state, i) <- states.zipWithIndex; doubleSided <- ArraySeq(false, true)) yield {
            val material = glowing(s"$name $state $doubleSided", state).copy(doubleSided = doubleSided, slot = slots.getOrElse(name, null))
            draws.thing(sphere, material, ahead(20, x = 2.2 * (2 * i + (if (doubleSided) 1 else 0) - 3.5), y = 2.2 * (row - 1)))
          }
          assert(things.map(_.bucket).distinct.size == 24)

          val picture = scope(new HdrPicture("test", width = 320, height = 256, layers = layers, samples = samples))
          draws.prepare(picture.colorOverDepth.targets)
          val camera = cameraOf(320, 256, fovY = 0.75)
          val eyes = Viewpoint(camera.eye, ArraySeq(ViewGroup(ArraySeq.fill(layers)(camera), x = 0, y = 0, width = 320, height = 256)))
          device.queue.run("test/variants")(draws.draw(_, eyes, picture, things))
          for (layer <- 0 until layers) {
            val seen = HdrTestPixels.of(picture, layer)
            for (thing <- things) {
              val at = TestCameras.pictured(camera, thing.at.pose.origin)
              val nits = seen.nits((at.x * 320).toInt, (at.y * 256).toInt)
              assert(Math.abs(nits.r / glow - 1) < 1e-3, s"${thing.material.value.name}, layer $layer: $nits")
            }
            assert(seen.nits(0, 0) == black)
          }
        }
      }
    }
  }

  deviceTest("what is prepared is found in a frame, by the same objects, and prepared again is not made again, by many threads too") {
    withScope { scope =>
      val made = scope(pipelines(TestTypes.tinted))
      val formats = HdrPicture.formats()
      val all = Using.resource(Executors.newFixedThreadPool(4)) { executor =>
        val asked = ArraySeq.fill(8)(executor.submit((() => made.prepare("tinted", formats)): Callable[ArraySeq[VulkanPipeline]]))
        asked.map(_.get.nn)
      }
      assert(all.forall(_.lazyZip(all(0)).forall(_ eq _)))
      val found = for (coverage <- MaterialCoverage.values; doubleSided <- ArraySeq(false, true); wideIndices <- ArraySeq(false, true); variant <- MaterialVariant.allOf(coverage)) yield {
        val bucket = DrawBucket("tinted", coverage, doubleSided, wideIndices, variant = variant)
        val color = made.color(bucket, HdrPicture.formats())
        if (!coverage.isSolid) ArraySeq(color)
        else ArraySeq(color, made.depth(bucket, formats), made.color(bucket, formats, isSwitching = true), made.depth(bucket, formats, isSwitching = true))
      }
      assert(found.flatten.distinct.forall(pipeline => all(0).exists(_ eq pipeline)))
      val opaque = DrawBucket("tinted", MaterialCoverage.Opaque, doubleSided = false, wideIndices = false)
      assert(!(made.color(opaque, formats) eq made.color(opaque.copy(variant = MaterialVariant.Thin), formats)))
      val glass = opaque.copy(coverage = MaterialCoverage.Blended)
      assert((made.color(glass, formats) eq made.color(glass.copy(variant = MaterialVariant.Tinted), formats)) == !device.has(VulkanFeature.DualSourceBlend))
      assert(all(0).forall(pipeline => found.flatten.exists(_ eq pipeline)))
    }
  }

  deviceTest("the depth of opaque things is drawn by one pipeline for all types that do not move their vertices") {
    withScope { scope =>
      val made = scope(pipelines(TestTypes.tinted, TestTypes.swinging))
      val formats = HdrPicture.formats()
      made.types.foreach(materialType => made.prepare(materialType.name, formats))
      for (isSwitching <- ArraySeq(false, true)) {
        val depths = made.types.map { materialType =>
          made.depth(DrawBucket(materialType.name, MaterialCoverage.Opaque, doubleSided = false, wideIndices = false), formats, isSwitching)
        }
        assert((depths(0) eq depths(1)) && !(depths(0) eq depths(2)))
      }
    }
  }

  deviceTest("a pipeline that was not prepared is refused by name, and so is a type that is not there or there twice") {
    withScope { scope =>
      val made = scope(pipelines(TestTypes.tinted))
      made.prepare("tinted", HdrPicture.formats(samples = 4))
      val bucket = DrawBucket("tinted", MaterialCoverage.CutOut, doubleSided = false, wideIndices = false)
      made.color(bucket, HdrPicture.formats(samples = 4))
      val unready = intercept[IllegalStateException](made.color(bucket, HdrPicture.formats(samples = 1))).getMessage
      assert(unready == s"no pipelines draw the material type 'tinted' into ${HdrPicture.formats(samples = 1)}: " +
        "`prepare` makes them before the first frame that needs them")
      assert(intercept[IllegalArgumentException](made.prepare("wet", HdrPicture.formats())).getMessage ==
        "no type of materials is named 'wet', there are standard, tinted")
      assert(intercept[IllegalArgumentException](made.depth(bucket.copy(coverage = MaterialCoverage.Blended), HdrPicture.formats())).getMessage ==
        "material type 'tinted': markings and blended things are not in the pass of depth")
    }
    assert(intercept[IllegalArgumentException](pipelines(TestTypes.tinted, TestTypes.tinted)).getMessage == "2 types of materials are named 'tinted'")
  }

  deviceTest("a mistake in a text of a type is told with the type and the line of the text") {
    val misspelt = refusal(plainType("road",
      """Surface surface(SurfacePoint at, MaterialRow row, Plain own) {
        |  Surface s = standardSurface(at, row);
        |  s.rougness = 1.0;
        |  return s;
        |}""".stripMargin))
    assert(misspelt.startsWith("material type 'road': road:3: error: ") && misspelt.contains("rougness"), misspelt)

    val unknown = refusal(plainType("flag",
      "Surface surface(SurfacePoint at, MaterialRow row, Plain own) { return standardSurface(at, row); }",
      VertexMovement("vec3 moved(VertexPoint at, Plain own) {\n  return at.place + own.metres;\n}", reach = 1)))
    assert(unknown.startsWith("material type 'flag': flag, moved:2: error: ") && unknown.contains("metres"), unknown)

    val absent = refusal(plainType("grass", "float height() { return 1.0; }"))
    assert(absent.startsWith("material type 'grass': after grass:1: error: ") && absent.contains("surface"), absent)

    val open = refusal(plainType("sand", "Surface surface(SurfacePoint at, MaterialRow row, Plain own) {\n  return standardSurface(at, row);"))
    assert(open.startsWith("material type 'sand': "), open)
  }

  deviceTest("a mistake that a thread of the executor meets is told as clearly to the one that asks, and nothing is left open") {
    withScope { scope =>
      val asking = Thread.currentThread
      val isMet = new CountDownLatch(1)
      var isOpen = false
      val compiler: ShaderCompiler = (stage, source, name) => {
        val isHelper = isOpen && !(Thread.currentThread eq asking)
        if (isOpen && !isHelper) assert(isMet.await(20, TimeUnit.SECONDS))
        try glsl.compile(stage, if (isHelper) source + "\n#line 7 \"mods/road.glsl\"\nvoid none() { x = 1.0; }" else source, name)
        finally if (isHelper) isMet.countDown()
      }
      val threads = scope(Executors.newFixedThreadPool(1).nn)
      val types = ArraySeq("road", "flag").map(plainType(_, "Surface surface(SurfacePoint at, MaterialRow row, Plain own) { return standardSurface(at, row); }"))
      val made = scope(new ScenePipelines(compiler, dark.glsl, PlainLighting, SkyReflections, types, new SideBySide(threads, mostHelpers = 1)))
      made.prepare(HdrPicture.formats())
      isOpen = true
      val kinds = types.map(own => DrawKind(own.name, MaterialCoverage.Opaque))
      val why = intercept[IllegalArgumentException](made.prepare(kinds)).getMessage.nn
      assert(why.matches("(?s)material type '(road|flag)': mods/road.glsl:7: error: .*x.*"), why)
      isOpen = false
      made.prepare(kinds)
    }
  }

  deviceTest("a type that failed to compile may be asked again and leaves nothing open") {
    withScope { scope =>
      val made = scope(pipelines(plainType("road", "none")))
      for (_ <- 0 until 2) intercept[IllegalArgumentException](made.prepare("road", HdrPicture.formats()))
      made.prepare(MaterialTable.standard, HdrPicture.formats())
    }
  }

  deviceTest("a compiler that fails at any shader leaves nothing open") {
    val before = device.lifetimes.live.size
    for (failsAt <- 1 to 5) {
      var compiled = 0
      val failing: ShaderCompiler = (stage, source, name) => {
        compiled += 1
        if (compiled == failsAt) throw new IllegalStateException(s"$name is not compiled")
        glsl.compile(stage, source, name)
      }
      Using.resource(new MaterialPipelines(failing, dark.glsl, PlainLighting)) { made =>
        intercept[IllegalStateException](made.prepare(MaterialTable.standard, HdrPicture.formats()))
      }
      assert(device.lifetimes.live.size == before, s"after a failure at the shader $failsAt")
    }
  }
}
