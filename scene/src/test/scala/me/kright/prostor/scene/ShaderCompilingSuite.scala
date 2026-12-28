package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.*
import me.kright.prostor.scene.ShaderCompiling.{Beforehand, WhenNeeded}
import me.kright.prostor.view.{HdrPicture, HdrTestPixels}
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.GpuUntypedAddress
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanDevice, VulkanProgram}

import scala.collection.immutable.ArraySeq

/** which shaders are made and when, by both ways */
class ShaderCompilingSuite extends SceneSuite {
  private val eye = looking(Pga3dPoint(0, 2, 0), 480, 270)
  private val paint = Material("paint", baseColor = LinearColor(0.6, 0.1, 0.05), roughness = 0.4)
  private val others = ArraySeq(
    paint.copy(state = MaterialState.Blended, opacity = 0.4),
    paint.copy(transmission = 0.8),
    paint.copy(transmission = 0.8, baseColor = LinearColor(0.5, 0.5, 0.5)),
    paint.copy(state = MaterialState.CutOut(0.5)),
    paint.copy(state = MaterialState.Marking(1)),
    paint.copy(diffuseTransmission = 0.8),
    paint.copy(doubleSided = true))
  private lazy val tinted = paint.copy(slot = TestTypes.tintedSlot(1, 1, 1, TestShapes.plain("white", 255, 255, 255)))
  private val even = MaterialSlot("even", Map.empty, Map.empty)

  private def sceneBy(compiling: ShaderCompiling, compiler: ShaderCompiler = glsl, band: Double = 0, reflections: SceneReflections = SkyReflections)(using VulkanDevice): Scene =
    new Scene(compiler, daylight, HdrPicture.formats(), new LodByError(pixels = 1, band), ArraySeq(TestTypes.tinted), small, reflections = reflections, compiling = compiling)

  /** a wall with a ball of `material` before it */
  private def ballIn(scene: Scene, material: Material): SceneModel = {
    val ball = scene.load(Model(TestShapes.sphere(rings = 24), material))
    scene.add(ball, ahead(6, y = 2))
    scene.add(scene.load(Model(TestShapes.wall(2), Material("wall", baseColor = LinearColor(0.2, 0.5, 0.2)))), ahead(12, y = 2))
    ball
  }

  private def programs(using VulkanDevice): Set[String] =
    device.lifetimes.live.collect { case program: VulkanProgram => program.label }.filter(_.startsWith("materials/")).map(_.stripPrefix("materials/")).toSet

  private def withSwitching(names: String*): Set[String] = names.flatMap(name => Seq(name, s"$name/switching")).toSet

  deviceTest("when needed: a scene has the shaders of opaque things, a load brings those of its materials, for a switch of versions too, and a frame none") {
    withScope { scope =>
      val scene = scope(sceneBy(WhenNeeded, band = 0.5))
      val first = withSwitching("depth", "standard/opaque")
      assert(programs == first)
      scene.load(Model(TestShapes.sphere(rings = 8), tinted))
      val withTinted = first ++ withSwitching("tinted/opaque")
      assert(programs == withTinted)

      scene.add(scene.load(SwitchShapes.tree()), FlatArray.from(ArraySeq.tabulate(40)(i => ahead(12 + 3 * i, x = i % 7 - 3.0))))
      val withLeaves = withTinted ++ withSwitching("standard/coverage")
      assert(programs == withLeaves)
      drawn(scene, eye)
      assert(programs == withLeaves && scene.shaderHalt == null && scene.shadersInWork == 0)
    }
  }

  deviceTest("beforehand: a load brings all that its types can be, and a change makes nothing") {
    withScope { scope =>
      val scene = scope(sceneBy(Beforehand))
      val ofStandard = withSwitching("depth", "standard/opaque", "standard/thin", "standard/coverage") + "standard/blended" + "standard/tinted"
      assert(programs == ofStandard)
      val ball = ballIn(scene, tinted)
      val all = ofStandard ++ withSwitching("tinted/opaque", "tinted/thin", "tinted/coverage") + "tinted/blended" + "tinted/tinted"
      assert(programs == all)
      for (other <- others) {
        scene.change(ball.material("paint"), other.copy(slot = tinted.slot))
        drawn(scene, eye)
      }
      assert(programs == all && scene.shaderHalt == null)
    }
  }

  deviceTest("a material changed in a scene that runs is drawn as if it had been so from the start, by both ways, and only its first change waits and tells") {
    for (other <- others; compiling <- ShaderCompiling.values) withScope { scope =>
      val expected = withScope { ofExpected =>
        val scene = ofExpected(sceneBy(WhenNeeded))
        ballIn(scene, other)
        drawn(scene, eye)
      }
      val scene = scope(sceneBy(compiling))
      val material = ballIn(scene, paint).material("paint")
      val before = drawn(scene, eye)
      scene.change(material, other)
      requireEqual(drawn(scene, eye), expected, s"$other, $compiling")
      val halt = scene.shaderHalt
      val needsOthers = compiling == WhenNeeded && !other.doubleSided
      assert((halt != null) == needsOthers, s"$other, $compiling")
      if (halt != null) assert(halt.cause.contains("material 'paint'") && halt.count > 0 && halt.seconds > 0, halt)

      scene.change(material, paint)
      requireEqual(drawn(scene, eye), before, s"back from $other, $compiling")
      scene.change(material, other)
      assert(scene.shaderHalt eq halt)
    }
  }

  deviceTest("what is prepared for materials to come is not waited for") {
    withScope { scope =>
      val scene = scope(sceneBy(WhenNeeded))
      val ball = ballIn(scene, tinted)
      val before = programs
      scene.prepare(ArraySeq(tinted.copy(state = MaterialState.Blended), tinted.copy(diffuseTransmission = 1)))
      val prepared = before ++ withSwitching("tinted/thin") + "tinted/blended"
      assert(programs == prepared)
      scene.change(ball.material("paint"), tinted.copy(state = MaterialState.Blended, opacity = 0.2))
      assert(programs == prepared && scene.shaderHalt == null)
    }
  }

  deviceTest("a change whose shaders do not compile changes nothing, and the scene is drawn on") {
    withScope { scope =>
      val failing: ShaderCompiler = (stage, source, name) =>
        if (name == "blended.frag") throw new IllegalArgumentException("lit:3: error") else glsl.compile(stage, source, name)
      val scene = scope(sceneBy(WhenNeeded, failing))
      val material = ballIn(scene, paint).material("paint")
      val before = drawn(scene, eye)
      val why = intercept[IllegalArgumentException](scene.change(material, others(0))).getMessage
      assert(why == "material type 'standard': lit:3: error" && material.value == paint && scene.shadersInWork == 0)
      requireEqual(drawn(scene, eye), before, "after a change that failed")
    }
  }

  deviceTest("a list that mirrors otherwise than those before makes the shaders of that once and is drawn as with all made beforehand") {
    def pictures(scene: Scene): Seq[HdrTestPixels] = {
      scene.add(scene.load(Model(TestShapes.wall(2), paint.copy(metallic = 1, roughness = 0.1, slot = even))), ahead(5, y = 2))
      for (hasReflections <- Seq(true, true, false, true)) yield withPicture(eye) { picture =>
        device.queue.run("test/mirroring") { list =>
          val seen = scene.select(list, eye)
          if (hasReflections) seen.reflections = GpuUntypedAddress(list.write(Tiled(0)).bits)
          val draws = scene.prepass(list, seen, picture)
          scene.opaque(list, draws)
          scene.blended(list, draws)
          picture.resolve(list)
        }
        HdrTestPixels.of(picture)
      }
    }

    withScope { scope =>
      val scenes = ShaderCompiling.values.toSeq.map(compiling => scope(sceneBy(compiling, reflections = new EvenReflections(10_000))))
      val ofBoth = scenes.map(pictures)
      for ((a, b) <- ofBoth(0).zip(ofBoth(1))) requireEqual(a, b, "both ways")
      assert(differing(ofBoth(0)(1), ofBoth(0)(2)).nonEmpty)
      requireEqual(ofBoth(0)(0), ofBoth(0)(3), "the world again")
      assert(scenes(0).shaderHalt.nn.cause.contains("mirror the sky") && scenes(1).shaderHalt == null)
    }
  }
}
