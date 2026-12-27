package me.kright.prostor.bench

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.{FlyingCamera, OrbitCamera, OrbitView}
import me.kright.prostor.engine.handle.PlaceHandles
import me.kright.prostor.examples.{Sphere, SpherePass}
import me.kright.prostor.examples.street.StreetModels
import me.kright.prostor.view.{Displays, LineColor, Radiance}
import me.kright.prostor.glsl.GlslReplacement
import me.kright.prostor.light.*
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.*
import me.kright.prostor.raytracing.RayMaterial
import me.kright.prostor.scene.*
import me.kright.prostor.text.TextAlign
import org.lwjgl.glfw.GLFW.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** one part of the engine each, large in the picture */
object PartScenes {
  private def lookingAt(place: Pga3dPoint, from: Pga3dPoint): Pga3dMotor = {
    val camera = new FlyingCamera(from)
    camera.lookAt(place)
    camera.pose
  }

  /** a field on the ground, not in rows */
  private def field(random: Random, side: Int, step: Double): FlatArray[Placement] = FlatArray.from(ArraySeq.tabulate(side * side) { i =>
    Placement.at(
      x = step * (i % side - side / 2 + random.between(-0.3, 0.3)),
      y = 0,
      z = step * (i / side + random.between(-0.3, 0.3)),
      yaw = random.nextDouble() * 2 * Math.PI,
      scale = random.between(0.6, 1.4))
  })

  private def floor(app: ProstorApp, color: Double = 0.3): Unit = {
    val box = Pga3dAABB(Pga3dPoint(-50, -1, -50), Pga3dPoint(50, 0, 50))
    app.build("floor")(Model(SolidMesh.box("floor", box), Material("floor", baseColor = LinearColor(color, color, color), roughness = 0.8)))
  }

  private val files = new BenchScene("files", "models of glTF for tests of readers: alpha, tangents, mirrored nodes, uv that is turned, glass, a real model")((app, _) => {
    floor(app)
    val names = ArraySeq("FlightHelmet.gltf", "AlphaBlendModeTest.glb", "NormalTangentMirrorTest.glb", "TextureTransformTest.gltf", "TransmissionTest.glb", "NegativeScaleTest.glb")
    for ((name, i) <- names.zipWithIndex) {
      val loaded = app.load(BenchModels.folder.resolve(name.takeWhile(_ != '.')).resolve(name))
      val box = loaded.model.nn.model.box
      val scale = 1 / Math.max(box.halfSize.x, box.halfSize.y)
      app.scene.move(loaded.root, Placement.at(2.2 - 2.2 * (i % 3) - box.center.x * scale, 2.2 * (i / 3) - box.min.y * scale, 0, scale = scale))
    }
    val view = app.look(lookingAt(Pga3dPoint(0, 2.1, 0), from = Pga3dPoint(0, 2.4, 7)), fovY = 0.7)
    () => BenchView(view)
  })

  private val materials = new BenchScene("materials", "spheres of all roughnesses, of metal and not, that shine, of glass, with colours of vertices")((app, _) => {
    floor(app)
    for (row <- 0 until 4; column <- 0 until 8) {
      val roughness = column / 7.0
      val material = row match {
        case 0 => Material("paint", baseColor = LinearColor(0.6, 0.05, 0.03), roughness = roughness)
        case 1 => Material("metal", baseColor = LinearColor(0.9, 0.7, 0.3), metallic = 1, roughness = roughness)
        case 2 => Material("glass", baseColor = LinearColor(0.6, 0.9, 0.7), transmission = 1, roughness = roughness)
        case _ => Material("shining", baseColor = LinearColor(0.1, 0.1, 0.1), roughness = roughness, emission = LinearColor(200 << column, 100 << column, 3000))
      }
      val color = if (row == 0 && column % 2 == 1) LinearColor(0.2, 1, 1) else null
      app.build("sphere", FlatArray.from(ArraySeq(Placement.at(3.5 - column, 0.5 + row, 0, scale = 0.45))))(Model(TestShapes.sphere(color = color, rings = 24), material))
    }
    val view = app.look(lookingAt(Pga3dPoint(0, 2, 0), from = Pga3dPoint(0, 2.4, -6.5)), fovY = 0.75)
    () => BenchView(view)
  })

  private val weights = new BenchScene("reflection-weights", "black plastic, leather, white and glass under a bright sky: none of the reflection to the left, all to the right")((app, _) => {
    floor(app)
    for (row <- 0 until 4; column <- 0 until 5) {
      val specular = column / 4.0
      val material = row match {
        case 0 => Material("plastic", baseColor = LinearColor(0.005, 0.005, 0.005), roughness = 0.35, specular = specular)
        case 1 => Material("leather", baseColor = LinearColor(0.02, 0.015, 0.01), roughness = 0.7, specular = specular)
        case 2 => Material("white", roughness = 0.2, specular = specular)
        case _ => Material("glass", transmission = 1, roughness = 0.05, specular = specular)
      }
      app.build("sphere", FlatArray.from(ArraySeq(Placement.at(2 - column, 0.5 + row, 0, scale = 0.45))))(Model(TestShapes.sphere(rings = 24), material))
    }
    val view = app.look(lookingAt(Pga3dPoint(0, 2, 0), from = Pga3dPoint(0, 2.4, -6.5)), fovY = 0.75)
    () => BenchView(view)
  })

  private val ownMaterials = new BenchScene("own-materials", "types of materials of a program: numbers that change each frame, vertices that move, a cut-out, a map seen from aside",
    types = ArraySeq(TestTypes.tiled, TestTypes.swinging, TestTypes.tinted))((app, models) => {
    floor(app)
    // in the middle of a tile along z: on its border the last bit of a place chooses the colour
    val tiled = app.build("tiled", FlatArray.from(ArraySeq(Placement.at(1.6, 1.5, 0.25))))(
      Model(TestShapes.wall(3), Material("tiled", baseColor = LinearColor(0.02, 0.02, 0.02), slot = TestTypes.tiledSlot(0.5))))
    val swinging = app.build("swinging", FlatArray.from(ArraySeq(Placement.at(-1.6, 1.5, 0))))(
      Model(TestShapes.wall(3, tiles = 1, cells = 32), Material("swinging", MaterialState.CutOut(0.5), doubleSided = true,
        baseColorMap = StreetShapes.leaves, slot = TestTypes.swingingSlot(0.1))))
    val tinted = TestTypes.tintedSlot(3, 2, 4, new Texture(StreetShapes.leaves(using models.arena).image, Wrap.Repeat, Wrap.Repeat, smooth = true))
    app.build("tinted", FlatArray.from(ArraySeq(Placement.at(0, 0.01, 0))))(
      Model(SolidMesh.box("ground", Pga3dAABB(Pga3dPoint(-20, -1, -20), Pga3dPoint(20, 0, 60))), Material("tinted", baseColor = LinearColor(0.1, 0.1, 0.1), slot = tinted)))
    val (tiles, swing) = (tiled.model.nn.parameters("tiled", TestTypes.tiled), swinging.model.nn.parameters("swinging", TestTypes.swinging))
    val view = app.look(lookingAt(Pga3dPoint(0, 1.5, 0), from = Pga3dPoint(1, 2, -6.5)), fovY = 0.7)
    () => {
      app.scene.change(tiles, Tiled(0.5f))
      app.scene.change(swing, Swing(0.02f * app.frameNumber))
      BenchView(view)
    }
  })

  private val replaced = new BenchScene("replaced", "a text of the program in place of the light on a surface",
    shaders = ArraySeq(new GlslReplacement("lit",
      """struct Lit { vec3 nits; float behind; };
        |Lit lit(Surface s, SurfacePoint at) { return Lit(4000.0 * s.color * (0.6 + 0.4 * s.normal.y), 0.0); }""".stripMargin)))((app, _) => {
    val street = new DrivenStreet(app)
    () => {
      street.drive()
      BenchView(app.look(street.behind))
    }
  })

  private val glass = new BenchScene("glass", "a thousand small panes and four large ones, one behind another: the order", isTimed = true)((app, _) => {
    floor(app)
    val random = new Random(3)
    for (i <- 0 until 4) {
      val color = LinearColor(if (i % 2 == 0) 0.5 else 1, if (i / 2 == 0) 0.6 else 1, 0.8)
      app.build("pane", FlatArray.from(ArraySeq(Placement.at(0.6 * i - 0.9, 1.5, 0.5 * i, yaw = 0.2 * i))))(
        Model(TestShapes.wall(2.4), Material("pane", baseColor = color, transmission = 1, doubleSided = true, roughness = 0.05)))
    }
    val places = FlatArray.from(ArraySeq.fill(1024)(
      Placement.at(random.between(-4.0, 4.0), random.between(0.2, 4.0), random.between(-1.0, 4.0), yaw = random.between(-1.0, 1.0))))
    app.build("small", places)(Model(TestShapes.wall(0.25), Material("small", MaterialState.Blended, baseColor = LinearColor(0.9, 0.4, 0.1), opacity = 0.4, doubleSided = true)))
    val view = app.look(lookingAt(Pga3dPoint(0, 1.6, 0), from = Pga3dPoint(0, 1.9, -5)), fovY = 0.8)
    () => BenchView(view)
  })

  private val handles = new BenchScene("handles", "handles of a box that stands behind a wall, of one that is moved and of one that is turned", isTimed = true)((app, _) => {
    floor(app)
    val paint = Material("paint", baseColor = LinearColor(0.7, 0.25, 0.05), roughness = 0.5)
    app.build("wall")(Model(SolidMesh.box("wall", 1.6, 0, -2, 2.6, 0.7, -1.9), paint))
    // where the mouse is in the picture, as shares of it, at first and then: over nothing, on an arrow, on a ring
    val mice = ArraySeq((x = 2.2, from = (0.0, 0.0), to = (0.0, 0.0)), (x = 0.0, from = (0.393, 0.577), to = (0.33, 0.585)), (x = -2.4, from = (0.79, 0.60), to = (0.85, 0.57)))
    val boxes = for ((x, from, to) <- mice) yield {
      val box = app.build("box", FlatArray.from(ArraySeq(Placement.at(x, 0, 0, yaw = 0.2))))(Model(SolidMesh.box("box", -0.5, 0, -0.5, 0.5, 1, 0.5), paint))
      (box = box, handles = new PlaceHandles, input = new FrameInput, from = from, to = to)
    }
    val view = app.look(lookingAt(Pga3dPoint(0, 0.4, 0), from = Pga3dPoint(0.8, 2.6, -6)), fovY = 0.8)
    () => {
      for (one <- boxes) {
        val (x, y) = if (app.frameNumber < 3) one.from else one.to
        one.input.begin()
        one.input.x = x * app.width
        one.input.y = y * app.height
        one.input.mouseButtons.set(GLFW_MOUSE_BUTTON_LEFT, isDown = app.frameNumber > 1)
        if (one.handles.follow(one.box.root.places(0), view, one.input)) app.scene.move(one.box.root, one.handles.place)
        one.handles.draw(app.lines, view)
      }
      BenchView(view)
    }
  })

  private val handleKeys = new BenchScene("handle-keys", "a box moved by G X 2, one that R turns around the look, one that S scales, and in words what they do")((app, _) => {
    floor(app)
    val paint = Material("paint", baseColor = LinearColor(0.05, 0.25, 0.7), roughness = 0.5)
    val boxes = for ((x, keys) <- ArraySeq((2.2, ArraySeq(GLFW_KEY_G, GLFW_KEY_X, GLFW_KEY_2)), (0.0, ArraySeq(GLFW_KEY_R)), (-2.4, ArraySeq(GLFW_KEY_S)))) yield {
      val box = app.build("box", FlatArray.from(ArraySeq(Placement.at(x, 0, 0, yaw = 0.2))))(Model(SolidMesh.box("box", -0.5, 0, -0.5, 0.5, 1, 0.5), paint))
      val handles = new PlaceHandles
      handles.byKeys = true
      (box = box, handles = handles, input = new FrameInput, keys = keys)
    }
    val view = app.look(lookingAt(Pga3dPoint(0, 0.4, 0), from = Pga3dPoint(0.8, 2.6, -6)), fovY = 0.8)
    () => {
      for ((one, i) <- boxes.zipWithIndex) {
        one.input.begin()
        one.input.x = (if (app.frameNumber < 6) 0.55 else 0.6) * app.width
        one.input.y = (if (app.frameNumber < 6) 0.2 else 0.3) * app.height
        for ((key, number) <- one.keys.zipWithIndex) one.input.keys.set(key, isDown = app.frameNumber == 2 + number)
        if (one.handles.follow(one.box.root.places(0), view, one.input)) app.scene.move(one.box.root, one.handles.place)
        one.handles.draw(app.lines, view)
        app.text.line(one.handles.text, y = 0.05 + 0.06 * i, size = 0.04)
      }
      BenchView(view)
    }
  })

  private val panes = new BenchScene("panes", "four panes over the whole display: what a pixel of glass costs", width = 1280, height = 800, isUsual = false)((app, _) => {
    floor(app)
    app.build("pane", FlatArray.from(ArraySeq.tabulate(4)(i => Placement.at(0, 1.5, 5 + i))))(
      Model(TestShapes.wall(100), Material("pane", baseColor = LinearColor(0.9, 0.95, 0.9), transmission = 1, doubleSided = true)))
    val view = app.look(lookingAt(Pga3dPoint(0, 1.5, 5), from = Pga3dPoint(0, 1.5, 0)))
    () => BenchView(view)
  })

  private val markings = new BenchScene("markings", "paint and patches in the plane of a road up to 200 m away, one layer over another, under glass; lines before things and behind them",
    isTimed = true)((app, models) => {
    def flat(name: String, halfX: Double, halfZ: Double, material: Material): Model =
      Model(SolidMesh.box(name, Pga3dAABB(Pga3dPoint(-halfX, -1, -halfZ), Pga3dPoint(halfX, 0, halfZ)))(using models.arena), material)

    app.build("road", FlatArray.from(ArraySeq(Placement.at(0, 0, 100))))(flat("road", 20, 110, Material("asphalt", baseColor = LinearColor(0.05, 0.05, 0.05), roughness = 0.9)))
    val patch = Material("patch", MaterialState.Marking(), baseColor = LinearColor(0.02, 0.02, 0.02), roughness = 0.6, opacity = 0.8)
    app.build("patch", FlatArray.from(ArraySeq.tabulate(12)(i => Placement.at(1.5 * (i % 3) - 1.5, 0, 4 + 9 * i, yaw = 0.3 * i))))(flat("patch", 0.8, 1.5, patch))
    val paint = Material("paint", MaterialState.Marking(layer = 1), baseColor = LinearColor(0.8, 0.8, 0.75), roughness = 0.5)
    app.build("paint", FlatArray.from(ArraySeq.tabulate(150)(i => Placement.at(3.5 * (i % 3) - 3.5, 0, 4 * (i / 3)))))(flat("paint", 0.08, 1.2, paint))
    app.build("post", FlatArray.from(ArraySeq.tabulate(6)(i => Placement.at(if (i % 2 == 0) 2.4 else -2.4, 1, 6 + 5 * i))))(
      Model(TestShapes.sphere(rings = 24), Material("post", baseColor = LinearColor(0.6, 0.1, 0.05), roughness = 0.4)))
    app.build("pane", FlatArray.from(ArraySeq(Placement.at(-1.6, 1, 2))))(
      Model(TestShapes.wall(1.6), Material("pane", baseColor = LinearColor(0.5, 0.8, 0.6), transmission = 1, doubleSided = true)))
    val view = app.look(lookingAt(Pga3dPoint(0, 0.4, 12), from = Pga3dPoint(0, 1.5, -2)), fovY = 0.7)
    () => {
      app.lines.hidden = 0.3
      for (side <- ArraySeq(-2.4, 2.4)) app.lines.add(Pga3dPoint(side, 1, 0), Pga3dPoint(side, 1, 40), LineColor.yellow, width = 3)
      BenchView(view)
    }
  })

  private val orthographic = new BenchScene("orthographic", "without perspective: posts of one size near and far, plates of 1 to 5 mm on the floor, the handles of a box",
    isTimed = true)((app, models) => {
    floor(app)
    app.build("post", FlatArray.from(ArraySeq.tabulate(60)(i => Placement.at(3.0 * (i % 6) - 7.5, 0, 6.0 * (i / 6) - 27))))(
      Model(SolidMesh.box("post", -0.15, 0, -0.15, 0.15, 1.5, 0.15), Material("post", baseColor = LinearColor(0.6, 0.1, 0.05), roughness = 0.5)))
    for ((height, i) <- ArraySeq(0.001, 0.002, 0.005).zipWithIndex) {
      app.scene.move(app.build(s"plate $i")(Model(SolidMesh.box(s"plate $i", -1.2, -0.5, -1.2, 1.2, height, 1.2), Material("plate", baseColor = LinearColor(0.1, 0.3, 0.6), roughness = 0.6))).root,
        Placement.at(3.0 * i - 3, 0, 3))
    }
    val box = app.build("box")(Model(SolidMesh.box("box", -0.5, 0, -0.5, 0.5, 1, 0.5), Material("box", baseColor = LinearColor(0.7, 0.5, 0.1), roughness = 0.5)))
    app.scene.move(box.root, Placement.at(0, 0, -1, yaw = 0.4))
    val camera = new OrbitCamera(OrbitView(Pga3dPoint(0, 0.5, 0), distance = 14, yaw = 0.5, pitch = -0.6))
    camera.isOrthographic = true
    val handles = new PlaceHandles
    () => {
      val view = app.look(camera)
      handles.follow(box.root.places(0), view, app.input)
      handles.draw(app.lines, view)
      BenchView(view)
    }
  })

  private val live = new BenchScene("live", "flags whose vertices are new in each frame", isTimed = true)((app, models) => {
    floor(app)
    val flags = ArraySeq.tabulate(5)(i => app.scope(app.scene.live(
      TestFlag.mesh(using models.arena),
      Material("cloth", doubleSided = true, baseColor = LinearColor(0.7, 0.1 * i, 0.1)),
      Placement.at(4.4 - 2.2 * i, 1.4, 0))))
    val view = app.look(lookingAt(Pga3dPoint(0, 1.3, 0), from = Pga3dPoint(-3, 2, -10)), fovY = 0.7)
    () => {
      for ((flag, i) <- flags.zipWithIndex) {
        TestFlag.wave(flag, height = 0.12, phase = i + 6 * app.time)
        app.scene.update(flag)
      }
      BenchView(view)
    }
  })

  private val liveLarge = new BenchScene("live-large", "half a million vertices that are new in each frame", isUsual = false)((app, models) => {
    val sheets = ArraySeq.tabulate(5)(i => app.scope(app.scene.live(
      TestShapes.wall(1, cells = 316)(using models.arena), Material("cloth", doubleSided = true), Placement.at(2.4 - 1.2 * i, 0, 0))))
    val view = app.look(lookingAt(Pga3dPoint(0, 0, 0), from = Pga3dPoint(0, 0, -6)))
    () => {
      sheets.foreach(app.scene.update)
      BenchView(view)
    }
  })

  private val bent = new BenchScene("bent", "a pole, a coil and an arm bent by bones: their shadows, a mirror and the paint of a wall that mirrors by rays", isTimed = true, hasRays = true)((app, _) => {
    floor(app)
    val wall = Pga3dAABB(Pga3dPoint(-4, 0, 2), Pga3dPoint(0.4, 3, 2.2))
    app.build("wall")(Model(SolidMesh.box("wall", wall), RayMaterial(Material("paint", baseColor = LinearColor(0.02, 0.03, 0.06), roughness = 0.08))))
    val mirror = app.build("mirror")(Model(TestShapes.wall(2.6), MirrorMaterial(Material("mirror", metallic = 1, roughness = 0))))
    app.scene.move(mirror.root, Placement.at(2.2, 1.6, 2, yaw = -0.43, pitch = 0.21))

    def stand(arm: TestArm, color: LinearColor, place: Placement)(mesh: Arena ?=> Mesh): LoadedModel = {
      val made = app.build("arm")(Model(mesh, Material("painted", baseColor = color, roughness = 0.4)))
      app.scene.move(made.root, place)
      made
    }
    val upwards = Math.PI / 2
    val (pole, coil, arm) = (new TestArm(length = 3, bones = 12), new TestArm(length = 1.2, bones = 2), new TestArm(length = 1.8, bones = 24))
    val ofPole = stand(pole, LinearColor(0.7, 0.5, 0.1), Placement.at(-2.4, 0, 0.6, bank = upwards))(pole.tube("pole", radius = 0.05))
    val ofCoil = stand(coil, LinearColor(0.6, 0.05, 0.05), Placement.at(-0.4, 0, 0, bank = upwards))(coil.coil("coil", radius = 0.25, wire = 0.04, turns = 7))
    val ofArm = stand(arm, LinearColor(0.1, 0.4, 0.15), Placement.at(1.2, 0, 0, bank = upwards))(arm.tube("arm", radius = 0.14, rings = 80, sides = 24))
    val (poleBones, coilBones, armBones) = (pole.rest, coil.rest, arm.rest)

    val view = app.look(lookingAt(Pga3dPoint(0, 1.2, 0), from = Pga3dPoint(-1.4, 2, -6.5)), fovY = 0.7)
    () => {
      val swing = Math.sin(6 * app.time)
      pole.bend(poleBones, angle = 0.5 * swing)
      ofPole.bend(poleBones)
      coil.bend(coilBones, angle = 0.3 * swing, stretch = 1 + 0.3 * swing)
      ofCoil.bend(coilBones)
      arm.bend(armBones, angle = 3 + swing)
      ofArm.bend(armBones)
      BenchView(view)
    }
  })

  private val bentLarge = new BenchScene("bent-large", "eight things of 72 000 vertices and 150 bones that bend in each frame", isUsual = false)((app, _) => {
    val arm = new TestArm(length = 3, bones = 150)
    val arms = ArraySeq.tabulate(8) { i =>
      val made = app.build(s"arm $i")(Model(arm.tube(s"arm $i", radius = 0.12, rings = 999, sides = 71), Material("painted", baseColor = LinearColor(0.1 + 0.1 * i, 0.4, 0.15))))
      app.scene.move(made.root, Placement.at(2.8 - 0.8 * i, -1.5, 0, bank = Math.PI / 2))
      made
    }
    // made before, for the cost of an engine is asked and not that of a program
    val poses = ArraySeq.tabulate(16) { i =>
      val pose = arm.rest
      arm.bend(pose, angle = Math.sin(2 * Math.PI * i / 16))
      pose
    }
    val view = app.look(lookingAt(Pga3dPoint(0, 0, 0), from = Pga3dPoint(0, 0, -6)))
    () => {
      for ((made, i) <- arms.zipWithIndex) made.bend(poses((app.frameNumber.toInt + i) % 16))
      BenchView(view)
    }
  })

  private val crowd = new BenchScene("crowd", "100 000 small things of eight kinds, a third of them in view: culling, commands", isTimed = true)((app, _) => {
    for (kind <- 0 until 8) {
      val side = 112
      app.build(s"kind $kind", field(new Random(kind), side, step = 3))(
        Model(TestShapes.sphere(rings = 2 + kind % 4), Material("plain", doubleSided = kind % 2 == 1, baseColor = LinearColor(0.1 * kind, 0.5, 0.8 - 0.1 * kind))))
    }
    val view = app.look(lookingAt(Pga3dPoint(0, 0, 60), from = Pga3dPoint(0, 12, -10)))
    () => BenchView(view)
  })

  /** @param settings a band of 1 is so wide that most things are inside of it */
  private def switching(name: String, shows: String, settings: AppSettings): BenchScene =
    new BenchScene(name, shows, settings = settings, isTimed = settings.samples > 1)((app, _) => {
      app.build("rock", field(new Random(1), side = 40, step = 5))(SwitchShapes.rock())
      app.build("tree", field(new Random(2), side = 25, step = 9))(SwitchShapes.tree())
      val view = app.look(lookingAt(Pga3dPoint(0, 0, 60), from = Pga3dPoint(0, 6, -10)))
      () => BenchView(view)
    })

  private val ending = new BenchScene("ending", "bushes that end at 60 m, softly, and rocks of twice, of a quarter of the detail and by distances", isTimed = true)((app, _) => {
    floor(app)
    val bushes = app.build("bush", field(new Random(1), side = 60, step = 2))(
      Model(SolidMesh.cone("bush", radius = 0.6, toRadius = 0.1, y = 0, toY = 1), Material("leaves", baseColor = LinearColor(0.06, 0.16, 0.03))))
    app.scene.lod(bushes.root, NodeLod(end = 60, band = 0.4))
    for ((own, i) <- ArraySeq(NodeLod(detail = 2), NodeLod(detail = 0.25), NodeLod(distances = ArraySeq(8, 15, 25, 40))).zipWithIndex) {
      val rocks = app.build(s"rocks $i", field(new Random(5 + i), side = 20, step = 7))(SwitchShapes.rock())
      app.scene.lod(rocks.root, own)
    }
    val view = app.look(lookingAt(Pga3dPoint(0, 0, 40), from = Pga3dPoint(0, 6, -10)))
    () => BenchView(view)
  })

  private val authored = new BenchScene("authored", "versions made by an author, houses and trees of other meshes and materials, that change over as the eye goes by; far hills that begin at 60 m")((app, _) => {
    floor(app)
    def nodeOf(name: String, mesh: Mesh, material: Material): Node = Node(name, parts = ArraySeq(MeshPart(mesh, material)))
    def box(name: String, side: Double, height: Double)(using Arena): Mesh =
      SolidMesh.box(name, Pga3dAABB(Pga3dPoint(-side / 2, 0, -side / 2), Pga3dPoint(side / 2, height, side / 2)))

    val houses = app.build("house", field(new Random(1), side = 16, step = 7)) {
      val near = nodeOf("near", box("walls", side = 3, height = 2.6), Material("bricks", baseColor = LinearColor(0.5, 0.2, 0.12), roughness = 0.9))
      val roof = nodeOf("roof", SolidMesh.cone("roof", radius = 2.4, toRadius = 0.1, y = 2.6, toY = 4), Material("tiles", baseColor = LinearColor(0.3, 0.08, 0.05)))
      val far = nodeOf("far", box("block", side = 3.2, height = 3.2), Material("painted bricks", baseColor = LinearColor(0.42, 0.17, 0.11)))
      Model(Node("house", children = ArraySeq(Node("fine", children = ArraySeq(near, roof)), far)))
    }
    val trees = app.build("tree", field(new Random(2), side = 24, step = 5)) {
      val leaves = Material("leaves", baseColor = LinearColor(0.06, 0.16, 0.03))
      val shapes = ArraySeq(24, 8).zipWithIndex.map((rings, i) => nodeOf(s"crown $i", TestShapes.sphere(rings = rings), leaves.copy(name = s"leaves $i", roughness = 0.6 + 0.2 * i)))
      val farthest = nodeOf("cone", SolidMesh.cone("cone", radius = 1, toRadius = 0.2, y = -1, toY = 1), Material("green", baseColor = LinearColor(0.05, 0.13, 0.03)))
      Model(Node("tree", children = shapes :+ farthest))
    }
    val hills = app.build("hills", FlatArray.from(ArraySeq.tabulate(5)(i => Placement.at(30.0 * i - 60, 0, 90 + 10 * (i % 2)))))(
      Model(SolidMesh.cone("hill", radius = 25, toRadius = 2, y = -1, toY = 9), Material("hill", baseColor = LinearColor(0.2, 0.25, 0.15))))
    app.scene.lod(houses.root.node("house"), NodeLod(band = 0.3, distances = ArraySeq(35), childrenAreVersions = true))
    app.scene.lod(trees.root.node("tree"), NodeLod(band = 0.3, end = 90, distances = ArraySeq(12, 30), childrenAreVersions = true))
    app.scene.lod(hills.root, NodeLod(begin = 60, band = 0.2))
    () => BenchView(app.look(lookingAt(Pga3dPoint(0, 0, 45), from = Pga3dPoint(0, 7, -12 + 3 * app.time))))
  })

  private val changes = new BenchScene("changes", "things that come, go, hide, change their paint and glow while others are drawn", frames = 12)((app, models) => {
    floor(app)
    val mesh = SolidMesh.box("box", Pga3dAABB(Pga3dPoint(-0.4, 0, -0.4), Pga3dPoint(0.4, 0.8, 0.4)))(using models.arena)
    val box = app.scope(app.scene.load(Model(mesh, Material("paint", baseColor = LinearColor(0.7, 0.5, 0.1), emission = LinearColor(500, 500, 500)))))
    val boxes = ArraySeq.tabulate(64)(i => app.scene.add(box, Placement.at(i % 8 - 3.5, 0, i / 8)))
    val view = app.look(lookingAt(Pga3dPoint(0, 0, 3.5), from = Pga3dPoint(0, 6, -6)), fovY = 0.9)
    () => {
      val frame = app.frameNumber.toInt
      if (frame % 60 == 4) boxes.zipWithIndex.foreach((node, i) => app.scene.emit(node, i % 5))
      if (frame % 60 == 5) for (i <- boxes.indices by 3) app.scene.show(boxes(i), isShown = false)
      if (frame % 60 == 6) app.scene.change(box.material("paint"), box.material("paint").value.copy(baseColor = LinearColor(0.1, 0.4, 0.7), metallic = 1))
      if (frame % 60 == 7) for (i <- boxes.indices by 6) app.scene.show(boxes(i))
      if (frame % 60 == 8) for (i <- 1 until boxes.length by 4) app.scene.move(boxes(i), Placement.at(i % 8 - 3.5, 0.5, i / 8, yaw = i))
      if (frame == 9) for (i <- 2 until boxes.length by 7) app.scene.remove(boxes(i))
      if (frame == 10) app.scene.add(box, FlatArray.from(ArraySeq.tabulate(9)(i => Placement.at(i - 4, 1.2, 4, yaw = 0.1 * i, scale = 0.6))))
      BenchView(view)
    }
  })

  private val farAway = new BenchScene("far-away", "a street 1000 km from zero, where a float holds no less than 6 cm")((app, _) => {
    val at = Pga3dPoint(1_000_000.3, 40, -800_000.7)
    val places = field(new Random(5), side = 12, step = 6)
    for (i <- 0 until places.size) places(i) = Placement.at(at.x, at.y, at.z) * places(i)
    app.build("tree", places)(StreetModels.tree(new Random(1)))
    app.build("house", FlatArray.from(ArraySeq(Placement.at(at.x + 12, at.y, at.z + 25, yaw = 0.6 + Math.PI))))(StreetModels.house(windows = 4, floors = 3, LinearColor(0.62, 0.36, 0.26)))
    val view = app.look(lookingAt(at + Pga3dVector(2, 2, 25), from = at + Pga3dVector(0.123, 3, -9)))
    () => BenchView(view)
  })

  private val passes = new BenchScene("passes", "passes of the program between what is opaque and glass: spheres by rays, far lamps at dusk",
    environment = _ => BenchSky(height = -0.06, aside = 0.5))((app, _) => {
    import app.given
    floor(app)
    app.build("pane", FlatArray.from(ArraySeq(Placement.at(1.5, 1.5, -2))))(
      Model(TestShapes.wall(2.4), Material("pane", baseColor = LinearColor(0.9, 0.5, 0.5), transmission = 1, doubleSided = true)))
    val spheres = app.scope(new SpherePass(app.glsl, app.environment))
    val farLamps = app.scope(new FarLamps(app.glsl, app.environment))
    val pictures = app.scope(new BeamPictures)
    val lamp = Lamp(Beam.cone(candela = 300, inner = 1.1, outer = 1.3), LampColor.ofKelvin(3000))
    val picture = pictures(lamp.beam)
    val places = ArraySeq.tabulate(200)(i => Placement.at(if (i % 2 == 0) 8 else -8, 6, 30 + 15 * (i / 2), yaw = Math.PI))
    val lamps = new FrameLamps
    val balls = ArraySeq.tabulate(3)(i => Sphere(Pga3dPoint(3 - 2.5 * i, 1, i), 1, Radiance(0.7, 0.3 * i, 0.2), roughness = 0.3 * i, isMetal = i == 1))
    val eye = new AppEye(app)
    val view = app.look(lookingAt(Pga3dPoint(0, 2, 20), from = Pga3dPoint(0, 2.4, -8)))
    () => {
      eye.follow()
      BenchView(view, { list =>
        spheres.draw(list, view, app.picture, balls)
        lamps.write(list, view, places.size)(i => LampRow.of(lamp, picture, places(i), SeenArea.ball(0.2)))
        farLamps.draw(list, view, app.picture, lamps)
      })
    }
  })

  private val border = new BenchScene("border", "a lamp at dusk just beyond the edge of the screen, whose halo is there by the border of the settings", settings = AppSettings(border = 64),
    environment = _ => BenchSky(height = -0.06, aside = 0.5))((app, _) => {
    floor(app)
    app.build("lamp", FlatArray.from(ArraySeq(Placement.at(7.3, 1, 0, scale = 0.1))))(
      Model(TestShapes.sphere(rings = 12), Material("lamp", baseColor = LinearColor(0, 0, 0), emission = LinearColor(3e5, 2e5, 1e5))))
    val eye = new AppEye(app)
    val view = app.look(lookingAt(Pga3dPoint(0, 1, 0), from = Pga3dPoint(0, 1, -8)))
    () => {
      eye.follow()
      BenchView(view)
    }
  })

  private val text = new BenchScene("text", "letters of all sizes, signs, colours, a line that is too long, over the light of noon")((app, _) => {
    floor(app)
    val view = app.look(lookingAt(Pga3dPoint(0, 1, 0), from = Pga3dPoint(0, 2, 8)), fovY = 0.7)
    () => {
      app.text.line("3 of 10", y = 0.1, size = 0.12)
      app.text.line("Все фонари горят: №7, 21:45 — «Гав!»", y = 0.25)
      app.text.line("A line that is longer than its display is drawn smaller, so that it is whole, and this is said once. " * 2, y = 0.35)
      app.text.line("no rim", x = 0.03, y = 0.5, size = 0.1, align = TextAlign.Left, edge = LineColor.black.withOpacity(0))
      app.text.line("AVA To Ту Ω", x = 0.97, y = 0.5, size = 0.1, color = LineColor(1, 0.6, 0.1), align = TextAlign.Right)
      for (i <- 0 until 8) app.text.line("small letters, 0123456789", x = 0.03, y = 0.62 + 0.045 * i, size = 0.012 + 0.004 * i, align = TextAlign.Left)
      app.text.line("&", x = 0.8, y = 0.8, size = 0.4, color = LineColor.white.withOpacity(0.5))
      BenchView(view)
    }
  })

  private val textOnThree = new BenchScene("text-three", "50 lines of text on three displays of 2560x1440, over a floor", width = 7680, height = 1440, displays = 3, isTimed = true)((app, _) => {
    floor(app)
    val view = app.look(lookingAt(Pga3dPoint(0, 1, 0), from = Pga3dPoint(0, 2, 8)), Displays.row(3, width = 0.6, height = 0.34, distance = 0.7, turn = 1))
    () => {
      for (i <- 0 until 50) app.text.line("lap 3 of 10, 1:21.45, Все фонари горят", x = 0.05, y = 0.05 + 0.053 * (i / 3), size = 0.03, align = TextAlign.Left, display = i % 3)
      BenchView(view)
    }
  })

  val all: ArraySeq[BenchScene] = ArraySeq(files, materials, weights, ownMaterials, replaced, glass, panes, markings, handles, handleKeys, orthographic, live, liveLarge, bent, bentLarge, crowd,
    switching("switching", "most rocks and trees in the midst of a switch between two versions", AppSettings(lodBand = 1)),
    switching("switching-hard", "the same with 1 sample a pixel", AppSettings(lodBand = 1, samples = 1)),
    ending, authored, changes, farAway, passes, border, text, textOnThree)
}
