package me.kright.prostor.examples

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dRotor, Pga3dVector}
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.{ChaseCamera, FlyingCamera, OrbitAxes, OrbitCamera, OrbitView}
import me.kright.prostor.engine.handle.PlaceHandles
import me.kright.prostor.engine.layout.StandingLayout
import me.kright.prostor.engine.panel.{LoadingPanel, MenuPad}
import imgui.ImGui
import me.kright.prostor.examples.islands.GroundMaterial
import me.kright.prostor.monitors.WindowSpread
import me.kright.prostor.view.{Camera, Displays, Environment, HdrPicture, LineColor, Viewpoint}
import me.kright.prostor.glfw.{Glfw, GlfwException, GlfwTestWindow, GlfwWindow}
import me.kright.prostor.glsl.GlslReplacement
import me.kright.prostor.gltf.GltfReader
import me.kright.prostor.tracks.{GroundTracks, TrackKind, TrackPicture, TrackSource}
import me.kright.prostor.importer.{ModelCache, ModelReader, ModelSource, TestFolders}
import me.kright.prostor.scenefile.{CollectedLayout, Layout}
import me.kright.prostor.light.{Beam, Lamp, LampColor, LightSettings, PlacedLamp, ProjectorLens, ShadowFilter, SunShadows}
import me.kright.prostor.loading.{CellForm, CellWorld, LeveledModel, LoadedModel, ModelReaders, PartFile, PartThing, WorldPart}
import me.kright.prostor.model.*
import me.kright.prostor.osm.{OsmRegion, Place}
import me.kright.prostor.region.{Building, GroundLine, GroundPoint, GroundShape, HouseBody, HouseRoof, Region, RegionPoint, RegionWater, RoofShape, Street}
import me.kright.prostor.scenery.{HouseLamps, HouseLayer, HouseModel, HouseStyle, Scenery, SceneryLayer, ScenerySky, TrafficCar, TrafficLife}
import me.kright.prostor.tone.Screen
import me.kright.prostor.raytracing.RayMaterial
import me.kright.prostor.remote.RemoteServer
import me.kright.prostor.natives.UserFolders
import me.kright.prostor.scene.{LiveMesh, MaterialType, MirrorFade, MirrorMaterial, NodeLod, Scene, SceneLimits, SceneModel, SceneNode, SceneView, ShaderCompiling}
import me.kright.prostor.sky.{Clouds, CloudsDetail, EarthSky, Heavens, Planet, SkyClock}
import me.kright.prostor.stars.{BrightStars, MoonFace}
import me.kright.prostor.smoke.{Smoke, SmokeHue, SmokeKind, SmokeSettings}
import me.kright.prostor.acoustics.{AcousticMaterial, AcousticMesh, AcousticQuality, AcousticWorld, Ears}
import me.kright.prostor.nature.*
import me.kright.prostor.voices.{BodySound, CarSources, DuctSound, EngineSound, GearSound, PropellerSound, PropellerVoice, WindSound, WindVoice}
import me.kright.prostor.sound.{Compressor, Directivity, LowPass, SoundBus, SoundClip, SoundDecoder, SoundDevice, SoundSource, SoundStream, SoundVoice, SoundWorld}
import me.kright.prostor.vulkan.*
import org.lwjgl.glfw.GLFW.*

import java.io.ByteArrayOutputStream
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.{Arena, MemorySegment}
import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.util.Using

/** the examples of the READMEs of the project, of the engine, of the scene, of smoke and of tracks, of `docs/faults.md` and of `docs/guide.md` */
class ReadmeSuite extends ProstorAppTests {
  /** the page and the guide show a program in a package of its reader */
  private def codeOf(lines: Array[String]): Seq[String] =
    lines.toSeq.map(_.replaceAll("//.*", "").nn.trim.nn).filter(_.nonEmpty).map(line => if (line == "package mygame") "package me.kright.prostor.examples" else line)

  private def gameInTown(app: ProstorApp, scenery: Scenery, car: Placement, velocity: Pga3dVector, wheel: Pga3dPoint, touches: TrafficCar => Boolean): Unit = {
    val (under, wrecks) = (new RegionPoint, mutable.ArrayBuffer.empty[LoadedModel])
    val ground = scenery.ground
    ground.floorAt(wheel.x, wheel.y, wheel.z, under)                            // the street, the kerb or the bridge under it
    val free = ground.push(car.pose.origin, radius = 0.95)                      // out of houses, rails, posts and trunks

    val traffic = scenery.traffic
    if (traffic != null) {
      traffic.obstacle(car, velocity, length = 4.2, width = 1.8)                // the others brake for it, in each frame
      for (other <- traffic.near(car.pose.origin, radius = 3) if touches(other) && traffic.take(other)) wrecks += app.load(other.model, other.place)
    }
    println(free)
  }

  private def wishesInTown(scenery: Scenery, traffic: TrafficLife, car: SprungCar, wheel: Pga3dPoint, place: Pga3dPoint, under: RegionPoint): Unit = {
    scenery.ground.floorAt(wheel.x, wheel.y, wheel.z, under)
    println((scenery.ground.push(car.place, radius = 0.95), scenery.ground.buildingAt(place)))
    traffic.obstacle(car.pose, car.velocity)
  }

  test("the listings of the READMEs are code that is compiled here") {
    val root = Path.of("../..").nn
    if (!Files.exists(root.resolve("engine/README.md"))) cancel("no sources here")
    val main = "examples/small/src/main/scala/me/kright/prostor/examples"
    for ((readme, begin, file) <- Seq(
      ("README.md", "package mygame", s"$main/Hello.scala"),
      ("engine/README.md", "@main def spheres(", s"$main/Spheres.scala"),
      ("engine/DESIGN.md", "while (!glfwWindowShouldClose", s"$main/SpheresByHand.scala"),
      ("engine/DESIGN.md", "val flat = new GlslReplacement(", "examples/small/src/test/scala/me/kright/prostor/examples/ReadmeSuite.scala"),
      ("engine/README.md", "val car = app.load(", "examples/small/src/test/scala/me/kright/prostor/examples/ReadmeSuite.scala"),
      ("engine/README.md", "val camera = new OrbitCamera(", "examples/small/src/test/scala/me/kright/prostor/examples/ReadmeSuite.scala"),
      ("loading/README.md", "// a task of the program", "examples/small/src/test/scala/me/kright/prostor/examples/ReadmeSuite.scala"),
      ("engine/README.md", "val app = new ProstorApp(\"Drive\"", "examples/small/src/test/scala/me/kright/prostor/examples/ReadmeSuite.scala"),
      ("engine/DESIGN.md", "val track = app.work(", "examples/small/src/test/scala/me/kright/prostor/examples/ReadmeSuite.scala"),
      ("engine/README.md", "val file = new SettingsFile(", "examples/small/src/test/scala/me/kright/prostor/examples/ReadmeSuite.scala"),
      ("engine/DESIGN.md", "val window = app.windows(0)", "examples/small/src/test/scala/me/kright/prostor/examples/ReadmeSuite.scala"),
      ("docs/faults.md", "while (app.nextFrame()) {", "examples/small/src/test/scala/me/kright/prostor/examples/ReadmeSuite.scala"),
      ("light/README.md", "val app = new ProstorApp(\"Street\"", "examples/small/src/test/scala/me/kright/prostor/examples/ReadmeSuite.scala"),
      ("light/README.md", "val seen = scene.select(list, Viewpoint(rear", "examples/small/src/test/scala/me/kright/prostor/examples/ReadmeSuite.scala"),
      ("light/README.md", "val low = Lamp(", "examples/small/src/test/scala/me/kright/prostor/examples/ReadmeSuite.scala"),
      ("scene/README.md", "val scene = app.scene", "examples/small/src/test/scala/me/kright/prostor/examples/ReadmeSuite.scala"),
      ("scene/README.md", "val house = scene.add(", "examples/small/src/test/scala/me/kright/prostor/examples/ReadmeSuite.scala"),
      ("scene/README.md", "val car = app.build(", "examples/small/src/test/scala/me/kright/prostor/examples/ReadmeSuite.scala"),
      ("import/README.md", "def partOf(car", "examples/small/src/test/scala/me/kright/prostor/examples/ReadmeSuite.scala"),
      ("loading/README.md", "val land = new HillLand(", "examples/small/src/main/scala/me/kright/prostor/examples/Hills.scala"),
      ("loading/README.md", "val boxes = new ModelReader(", "examples/small/src/test/scala/me/kright/prostor/examples/ReadmeSuite.scala"),
      ("scenery/README.md", "@main def fly(", s"$main/Fly.scala"),
      ("scenery/README.md", "def ofBrick(", s"$main/Looks.scala"),
      ("scenery/README.md", "val sky = new ScenerySky(", "examples/small/src/test/scala/me/kright/prostor/examples/ReadmeSuite.scala"),
      ("scenery/README.md", "val ground = scenery.ground", "examples/small/src/test/scala/me/kright/prostor/examples/ReadmeSuite.scala"),
      ("scenery/README.md", "val lamps = new HouseLamps(", "examples/small/src/test/scala/me/kright/prostor/examples/ReadmeSuite.scala"),
      ("smoke/README.md", "val smoke = new Smoke(", "examples/small/src/test/scala/me/kright/prostor/examples/ReadmeSuite.scala"),
      ("tracks/README.md", "val rubber = app.scope(", "examples/small/src/test/scala/me/kright/prostor/examples/ReadmeSuite.scala"))) {
      val listings = Files.readString(root.resolve(readme)).nn.split("```scala\n").nn.drop(1).map(_.nn.split("```").nn.head.nn)
      val listing = codeOf(listings.find(_.startsWith(begin)).get.split("\n").nn.map(_.nn))
      val source = codeOf(Files.readString(root.resolve(file)).nn.split("\n").nn.map(_.nn))
      assert(listing.size >= 4 && source.containsSlice(listing), s"$file: ${listing.filterNot(source.contains(_)).mkString("\n")}")
    }
  }

  test("the listings of docs/guide.md are the lines of the example `evening`") {
    val guide = Path.of("../../docs/guide.md").nn
    if (!Files.exists(guide)) cancel("no sources here")
    val listings = Files.readString(guide).nn.split("```scala\n").nn.drop(1).map(_.nn.split("```").nn.head.nn)
    val source = codeOf(Files.readString(Path.of("src/main/scala/me/kright/prostor/examples/Evening.scala")).nn.split("\n").nn.map(_.nn))
    assert(listings.length >= 10)
    for (listing <- listings.map(text => codeOf(text.split("\n").nn.map(_.nn)))) assert(source.containsSlice(listing), listing.mkString("\n"))
  }

  test("the lines of docs/wishes.md are code that is compiled here") {
    val root = Path.of("../..").nn
    if (!Files.exists(root.resolve("docs/wishes.md"))) cancel("no sources here")
    val rows = Files.readString(root.resolve("docs/wishes.md")).nn.linesIterator.filter(_.startsWith("| ")).drop(1).toSeq
    val source = Files.readString(root.resolve("examples/small/src/test/scala/me/kright/prostor/examples/ReadmeSuite.scala")).nn
    val lines = rows.flatMap(row => "`([^`]+)`".r.findAllMatchIn(row.split('|')(2)).map(_.group(1).nn))
    assert(rows.size > 30 && lines.size > 30)
    for (line <- lines) assert(source.contains(line), line)
  }

  test("the first program of the project is at most 30 lines") {
    val file = Path.of("src/main/scala/me/kright/prostor/examples/Hello.scala")
    if (!Files.exists(file)) cancel("no sources here")
    assert(Files.readAllLines(file).nn.size <= 30)
  }

  /** compiled only */
  def moveByMouse(app: ProstorApp, handles: PlaceHandles, box: SceneNode, viewpoint: Viewpoint): Unit = {
    if (handles.follow(box.places(0), viewpoint, app.input)) app.scene.move(box, handles.place)
    handles.byKeys = true
  }

  /** compiled only */
  def byPad(app: ProstorApp, button: Int, index: Int, buttons: Int, axes: Map[Int, Double]): Unit = {
    val menuPad = new MenuPad(app.input.pad)
    var isOpen = false
    isOpen = menuPad.turn(isOpen)
    if (app.input.pad.isDown(button)) println((app.input.pad.axis(index), app.input.pad.trigger(index)))
    app.input.pad.hold(buttons, axes)
  }

  /** compiled only */
  def moveWithSteps(app: ProstorApp, thing: SceneNode, viewpoint: Viewpoint, undo: mutable.Stack[(node: SceneNode, place: Placement)]): Unit = {
    val handles = new PlaceHandles
    if (handles.follow(thing.places(0), viewpoint, app.input)) app.scene.move(thing, handles.place)
    if (handles.isDone) undo.push((node = thing, place = handles.before))
    handles.draw(app.lines, viewpoint)
  }

  /** compiled only */
  def goRound(app: ProstorApp, car: LoadedModel): Unit = {
    val camera = new OrbitCamera(OrbitView(target = Pga3dPoint(0, 1, 0), distance = 8))
    camera.all = () => car.root.box()
    while (app.nextFrame()) {
      camera.follow(app.input, app.dt, app.height)
      app.draw(app.look(camera))
    }
  }

  /** compiled only */
  def goToSides(app: ProstorApp, camera: OrbitCamera): Unit = {
    val axes = new OrbitAxes(app, camera)
    axes.follow()
    axes.draw()
    app.floorGrid.isShown = true
  }

  /** compiled only */
  def scripted: HeadlessRun =
    new HeadlessRun(frames = 60, script = (frame, input) => input.keys.set(GLFW_KEY_W, isDown = frame > 10))

  /** compiled only */
  def playLoading(app: ProstorApp, state: TestDrive, physics: FixedStep): Unit = {
    val car = app.load(Path.of("car.glb"))
    val panel = new LoadingPanel(app)
    while (app.nextFrame()) {
      if (!app.loading.isGoingOn) physics.advance(app.dt)(state.step())
      app.scene.move(car.root, state.pose)
      car.turn("wheel_fl", yaw = state.steer, forwards = state.rolled)
      car.bend(state.bones)
      panel.draw(isAlone = true)
      app.draw(app.look(state.head))
    }
  }

  /** compiled only */
  def lampOfFile(yard: StandingLayout, name: String): PlacedLamp | Null = yard.lamp(name)

  /** compiled only */
  def playYardOfFile(app: ProstorApp, next: Layout): SceneNode = {
    val yard = app.stand(Layout.read(Path.of("yard.jsonl")))           // returns at once; its models come as those of `load`
    val post = yard.node("post-k3f9")                                  // to be moved, or given a sound
    yard.show(next)                                                    // another layout: only what differs changes
    yard.readChanged()                                                // a model that is exported again is read again
    post
  }

  /** compiled only */
  def playRoad(app: ProstorApp, land: Land, points: Array[Pga3dPoint], post: Model, iron: Material): Unit = {
    val line = land.roadLines(0)
    app.build("post", line.places(every = 25, aside = 5))(post)
    app.build("rail")(line.swept("rail", iron, aside = 5)(RoadOutline.rail*))
    line.place(along = 20)
    land.line(points).places(every = 3)
  }

  /** compiled only */
  def playBridge(app: ProstorApp, ground: Ground, land: Land, road: Road, points: Array[Pga3dPoint], wheel: Pga3dPoint): Unit = {
    Road.asphalt(points, bridges = ArraySeq(Bridge(Pga3dPoint(115, 0, 0), Pga3dPoint(155, 0, 0))))
    new Roads(app, ground)
    land.floor(wheel.x, wheel.y, wheel.z)
    Bridge.over(land, road)
  }

  /** compiled only */
  def playLand(app: ProstorApp, camera: FlyingCamera, from: Pga3dPoint, way: Pga3dVector, x: Double, z: Double, point: LandPoint, wheels: FlatArray[Pga3dPoint]): Unit = {
    val land = Land(Lands.island(half = 2500, high = 300, seed = 7), water = 0)
    land.withRoads(Road.asphalt(Array(Pga3dPoint(0, 0, 0), Pga3dPoint(200, 0, 50), Pga3dPoint(500, 0, 0))))
    val corners = Array(Pga3dPoint(0, 0, 0), Pga3dPoint(50, 0, 0), Pga3dPoint(0, 0, 50))
    land.withPlots(Plot.rectangle(-60, 200, 60, 320))
    new Plot(corners, height = (x, z) => 12)
    land.heightAround(x, z)
    land.withRoads(Road.asphalt(Array(Pga3dPoint(0, 12, 0), Pga3dPoint(90, 17, 20), Pga3dPoint(180, 12, 0)), autoHeight = false))
    val points = Array(Pga3dPoint(0, 0, 0), Pga3dPoint(200, 0, 50), Pga3dPoint(500, 0, 0))
    Road.asphalt(points, width = 12, tilt = RoadTilt.forSpeed(45, most = 0.2))
    new ProstorApp("Island", 640, 360, types = Ground.types ++ Grass.types)
    val ground = new Ground(app, land)
    ground.look = GroundLook(isSeenByRays = true)
    val grass = new Grass(app, ground.windows, new Wind(app))
    land.at(x, z, point)
    println(land.hit(from, way, within = 200))
    val view = app.look(camera.pose)
    ground.follow(view)
    grass.press(wheels, radius = 0.4)
    grass.follow(view)
  }

  /** compiled only */
  def playNature(app: ProstorApp, land: Land, view: Viewpoint): Unit = {
    new ProstorApp("Nature", 640, 360, types = Nature.types)
    val nature = new Nature(app, land)
    nature.follow(view)
  }

  /** compiled only */
  def playPlainNature(app: ProstorApp, land: Land, clock: SkyClock): Unit = {
    new EarthSky(clock, clouds = Clouds(), detail = CloudsDetail.light)
    app.settings = app.limits.nearest(AppQuality.Light.of(app.settings).copy(scale = 1))
    new Nature(app, land, NatureLook.plain)
  }

  /** compiled only */
  def playWater(app: ProstorApp, ground: Ground, view: Viewpoint): Unit = {
    new ProstorApp("Sea", 640, 360, types = Ground.types ++ Water.types)
    val water = new Water(app, ground.windows, new Wind(app, x = 4))
    water.follow(view)
  }

  /** compiled only */
  def playWoods(app: ProstorApp, land: Land, ground: Ground, view: Viewpoint, x: Double, z: Double, place: Pga3dPoint, file: Path, box: Pga3dAABB): Unit = {
    new ProstorApp("Wood", 640, 360, types = Ground.types ++ Woods.types ++ Stones.types)
    val woods = new Woods(app, land, ground = ground.windows)
    new Stones(app, land)
    woods.follow(view)
    app.build("oak")(Plants.model(PlantKind.oak))
    woods.near(x, z, radius = 8)(tree => println(tree.trunkRadius))
    woods.push(place)
    WoodsLook(shareAt = (kind, x, z, at) => if (kind == PlantKind.pine && x > 400) 5 else 1, tallAt = (kind, x, z, at) => 1.1 - at.height / 600)
    WoodsLook.belts(foot = 0, top = 285, water = 0)
    new WoodsPlan(land, WoodsLook()).near(x, z, radius = 8)(tree => println(tree.place))
    app.load(file, Scatter(land, spacing = 12, seed = 4)(box)(point => 0.5))
  }

  /** compiled only */
  def playSounds(app: ProstorApp, camera: FlyingCamera, bell: SoundClip, tower: Pga3dPoint, motor: SoundVoice, pipe: Pga3dPoint, wind: SoundVoice, ear: Pga3dPoint, mp3: SoundDecoder): Unit = {
    val sound = new SoundWorld
    app.scope(new SoundDevice(sound))
    sound.space = app.scope(new AcousticWorld(AcousticQuality.Usual, ears = Ears.Headphones))
    sound.echoBus = new SoundBus("walls", parent = sound.outside)
    val walls = sound.echoBus
    walls.effects = ArraySeq(new LowPass(4000), new Compressor())
    walls.parent = sound.master
    walls.close()
    val source = sound.play(bell, tower, levelDb = 90)
    val horn = source
    horn.directivity = Directivity(lowDb = -3, highDb = -15)
    sound.add(new SoundSource(motor, pipe, levelDb = 95))
    val rush = new SoundSource(wind, ear, levelDb = 95, hasEcho = false)
    rush.isCarried = true
    sound.add(rush)
    sound.playFlat(SoundStream.open(Path.of("drive.ogg")), isLooped = true)
    val track = sound.playFlat(new SoundStream(mp3), isLooped = true)
    track.isHeld = !track.isHeld
    println(track.heardSeconds > 3)
    val car = new CarSources(sound, EngineSound.six)
    car.engine.sound = EngineSound.eight.copy(limitRpm = 7000)
    val text = car.engine.sound.withNumber("exhaust.silencer", 1800).text
    println(text)
    car.gears.sound = GearSound.straight
    car.engine.sound = EngineSound.four.copy(body = BodySound(levelDb = 74))
    car.engine.sound = EngineSound.six.copy(exhaust = DuctSound.exhaust.copy(pipes = ArraySeq(0.4, 0.9)))
    val (propeller, air) = (new PropellerVoice(PropellerSound(radius = 1.1)), new WindVoice(WindSound()))
    println(s"$propeller $air")
    sound.settings = sound.settings.withVolume("flat", 0.5)
    while (app.nextFrame()) {
      car.engine.rpm = 3000
      car.gears.gear = 3
      val pose = camera.pose
      car.follow(pose)
      car.follow(pose, isCarried = true, tyreEchoDb = 16)
      horn.ahead = pose.axisZ
      sound.next(app.dt, camera.pose)
      app.text.line(sound.explain(source), y = 0.03)
      app.draw(app.look(camera.pose))
    }
  }

  /** compiled only */
  def hideBehindHouses(acoustics: AcousticWorld, town: Model, box: Pga3dAABB, pose: Pga3dMotor): Unit = {
    acoustics.add(AcousticMesh.of(town))
    acoustics.hasMirrors = false
    val lorry = acoustics.addMoving(box, AcousticMaterial.steel)
    lorry.move(pose)
  }

  /** compiled only */
  def giveYardAway(): Unit = {
    val yard = CollectedLayout.of(Layout.read(Path.of("yard.jsonl")))(GltfReader.filesOf)   // of `prostor-gltf`
    println(s"${yard.files.size} files, ${yard.bytes / 1000000} MB")
    yard.write(Path.of("given/yard/yard.jsonl"))
  }

  /** compiled only */
  def playForest(app: ProstorApp, trees: FlatArray[Placement], felled: Placement, blue: Material, state: TestDrive): Unit = {
    val scene = app.scene
    val car = app.load(Path.of("car.glb"))
    val forest = app.load(Path.of("tree.glb"), trees)
    scene.lod(forest.root, NodeLod(detail = 0.5))
    while (app.nextFrame()) {
      scene.move(car.root, state.pose)
      scene.move(forest.root, 7, felled)
      if (car.isLoaded) {
        scene.emit(car.root, if (state.isBraking) 1 else 0, car.model.nn.material("brake"))
        scene.change(car.model.nn.material("paint"), blue)
      }
      app.draw(app.look(state.head))
    }
  }

  /** compiled only */
  def giveVersions(scene: Scene, near: SceneModel, far: SceneModel, place: Placement, factor: Double): Unit = {
    val house = scene.add(place, name = "house")
    scene.add(near, Placement.id, under = house)
    scene.add(far, Placement.id, under = house)
    val r = scene.ballOf(house).nn.r
    scene.lod(house, NodeLod(distances = ArraySeq(Math.max(150 * factor - r, 1)), childrenAreVersions = true))
  }

  /** compiled only */
  def playPick(app: ProstorApp): Unit = {
    val hits = app.pick(app.input.x, app.input.y)
    val behind = app.pick(app.input.x, app.input.y, without = hits.take(1).map(_.node.root))
    println(behind)
  }

  /** compiled only, and the two after it */
  def partOf(car: Path, part: String): ModelSource =
    ModelSource(key = part, version = 3, car)(files => CarPack.read(files.read(car), part))

  def ring(seed: Int): ModelSource = ModelSource(s"my game/ring $seed", version = 1)(_ => ringOf(seed))

  def loadCar(app: ProstorApp, car: Path): LoadedModel = {
    app.load(ring(seed = 7))
    app.load(partOf(car, "body"))
  }

  private def ringOf(seed: Int)(using Arena): Model = Model(SolidMesh.box("ring", Pga3dAABB(Pga3dPoint(0, 0, 0), Pga3dPoint(seed, 1, 1))), Material("stone"))

  /** compiled only */
  def playMirrors(app: ProstorApp, adjusted: Pga3dRotor): Unit = {
    val car = app.build("car")(GltfReader.read(Path.of("car.glb")).withMaterials(m => if (m.name == "mirror") MirrorMaterial(m) else m))
    app.scene.mirrors.longestSide = 1024
    app.scene.mirrors.fade = MirrorFade(gone = 16, whole = 32)
    // in a frame
    if (car.isLoaded) app.scene.mirrors.turn(car.node("mirror_left").nn, adjusted)
  }

  /** compiled only */
  def playTree(file: Path, readers: ModelReaders, cache: ModelCache, scene: Scene, places: FlatArray[Placement])(using VulkanDevice): Unit = {
    var isStanding = false
    // a task of the program
    val tree = LeveledModel.open(readers.source(file), cache, scene)          // reads the head, or makes the file; nothing is on the card yet
    val cost = tree.costOf(grain = 0.3)                    // any thread, reads no file: what `comes` and what `goes`, geometry and bytes of images
    if (scene.images.fits(cost.comes.imageBytes)) tree.prepare(grain = 0.3)   // reads, checks, copies

    // the loop
    if (tree.show() && !isStanding) {                      // drawn so from the next frame on, all of it at once
      scene.add(tree.model.nn, places)                     // the same `model` from the first `show` on
      isStanding = true
    }
  }

  /** compiled only */
  def playWorld(tiles: ArraySeq[TestTile], post: Path, lamp: Lamp, state: TestDrive, displays: Displays): Unit = {
    val app = new ProstorApp("Drive", 7680, 1440, sceneLimits = SceneLimits.ofCard())   // half of what the card has free, or your own `SceneLimits(…)`
    val world = app.world
    for (tile <- tiles) world.add(WorldPart(tile.name, tile.box, PartFile(tile.file, tile.place), PartFile(post, tile.posts)))
    while (app.nextFrame()) {
      val viewpoint = app.look(state.head, displays).copy(forecast = state.velocity)   // metres a second: what lies ahead comes in time
      world.follow(viewpoint)                                                          // what has come stands in the scene from here on
      for (part <- world.arrived; posts <- part.nodesOf(post)) app.lights.add(lamp, posts, "lens")   // they go with their nodes
      app.draw(viewpoint)
    }
  }

  /** compiled only */
  def playRearCamera(app: ProstorApp, rear: Camera, small: HdrPicture, viewpoint: Viewpoint): Unit = {
    val (scene, lights) = (app.scene, app.lights)
    app.draw(viewpoint) { list =>
      val seen = scene.select(list, Viewpoint(rear, small).withOriginOf(viewpoint))
      val draws = scene.prepass(list, seen, small)
      scene.opaque(list, draws, lights.drawn)
      small.resolve(list)
    }
  }

  /** compiled only: `scenery/README.md` */
  def night(region: Region): Unit = {
    val sky = new ScenerySky(region.middle, startHour = 21.5)
    Using.resource(Scenery.app("Night", 1280, 720, environment = sky.environment)) { app =>
      val scenery = new Scenery(app, region)
      val eye = new AppEye(app)
      while (app.nextFrame()) {
        sky.follow(eye, scenery)
        val view = app.look(Placement.looking(Pga3dPoint(0, 60, 200), Pga3dPoint(0, 20, 0)).pose)
        scenery.follow(view)
        app.draw(view)
      }
    }
  }

  /** compiled only: `scenery/README.md` */
  def oneHouse(app: ProstorApp, land: Land, x: Double, z: Double, yaw: Double): Unit = {
    val lamps = new HouseLamps(app)
    val house = Building.of(GroundShape.rectangle(0, 0, 14, 9), levels = 2, roof = RoofShape.Gabled)
    val built = app.build("house", Placement.at(x, land.height(x, z), z, yaw))(HouseModel.of(house, below = 3))
    lamps.light(built)
    while (app.nextFrame()) {
      val view = app.look(Placement.looking(Pga3dPoint(x, 40, z + 60), Pga3dPoint(x, 5, z)).pose)
      lamps.follow(view, app.dt, hour = 22)
      app.draw(view)
    }
  }

  /** compiled only: places of one's own in `docs/wishes.md` */
  def ownPlaces(app: ProstorApp, lamps: HouseLamps, quay: GroundLine, houses: ArraySeq[Building], home: Building, stand: Placement, basin: GroundShape, district: GroundShape, hills: GroundPoint => Double): ArraySeq[Region] = {
    val region = Region.of("harbour", streets = ArraySeq(Street.of(quay)), buildings = houses, waters = ArraySeq(RegionWater.of(basin)), ground = hills)
    val built = app.build("home", stand)(HouseModel.of(home, below = 3))
    lamps.light(built)
    ArraySeq(region, region.withBuildings("plan 3", houses, within = district))
  }

  /** compiled only: the lines of `docs/wishes.md` */
  def wishes(options: Seq[String], smoke: Smoke, rubber: GroundTracks, wheelTrack: TrackSource, contact: Pga3dPoint, normal: Pga3dVector, slip: Double, iron: Material, silver: Material, paint: Material, blue: Material, plastic: Material, leaf: Material, lantern: Lamp, lowBeam: Pga3dVector => Double, spots: Pga3dVector => Double, hues: Pga3dVector => LampColor, wetRoad: MaterialType[?],
             places: FlatArray[Placement], bones: FlatArray[Placement], mesh: Mesh, near: Mesh, far: Mesh, sign: Mesh, box: Pga3dAABB, latitude: Double, heavens: Heavens, head: Pga3dMotor, viewpoint: Viewpoint, from: Pga3dPoint, to: Pga3dPoint, text: String,
             x: Double, z: Double, yaw: Double, steer: Double, rolled: Double, step: () => Unit, pass: TestPass, outlines: ArraySeq[ArraySeq[Pga3dPoint]], color: LinearColor, light: LightSettings, file: Path, folder: Path, read: MemorySegment => Model, cells: CellRange, thingsIn: (WorldCell, CellForm) => ArraySeq[PartThing], outline: GroundShape): Unit = {
    HeadlessRun.of(options)
    val (run, own) = HeadlessRun.split(options)
    val sky = new EarthSky(heavens, clouds = Clouds(), stars = BrightStars.load(), moonMap = MoonFace.load())
    sky.twinkle = 0
    new ChaseCamera(nearest = 3, usual = 5, farthest = 40)
    new ProstorApp("test", 640, 360, new HeadlessRun(frames = 60))
    new ProstorApp("test", 1280, 720, hasDesktop = false)
    val app = new ProstorApp("Wishes", 1280, 720, run, panels = true, inspector = true, environment = sky, types = ArraySeq(wetRoad), hasRays = true, hasMeshlets = true)
    val car = app.load(Path.of("car.glb"))
    new ProstorApp("Drive", 1280, 720, readers = ArraySeq(boxes))
    new ProstorApp("Drive", 1280, 720, compiling = ShaderCompiling.Beforehand, needs = VulkanNeeds(pipelineFolder = folder))
    app.load(ModelSource("body", version = 1, file)(files => read(files.read(file))))
    val post = app.build("post")(Model(SolidMesh.cone("post", radius = 0.1, toRadius = 0.05, y = 0, toY = 3), iron))
    app.load(Path.of("tree.glb"), places)
    app.world.add(WorldPart("tile 7", box, PartFile(Path.of("tile-7.glb"))))
    app.world.follow(viewpoint)
    new CellWorld(app.world, "hills 1", cells, CellForm.doubling(side = 500, most = 32_000))((cell, form) => thingsIn(cell, form))
    val region = OsmRegion.open(Place.read("50.0865,14.4114"), folder)
    Scenery.app("Town", 1280, 720)
    val scenery = new Scenery(app, region)
    scenery.follow(viewpoint)
    new Scenery(app, region, SceneryLayer.usual(region) :+ new WindTurbineLayer)
    new Scenery(app, region, ArraySeq(new HouseLayer("brick 1")((house, usual) => usual.copy(style = HouseStyle.Brick))))
    HouseBody.of(outline, HouseRoof(RoofShape.Hipped, rise = 3, fall = GroundPoint(0, 1)), bottom = 0, eaves = 6)
    val hills = HeightMap.around(half = 3200, cell = 10)((x, z) => 40 * Math.sin(x / 300) * Math.sin(z / 200))
    app.build("land")(Model(Node("land", parts = hills.tiles("land").map(MeshPart(_, iron)))))
    app.build("wall")(Model(SolidShape.Box.mesh("wall", Pga3dVector(12, 2.4, 0.3)), iron))
    app.build("hull")(Model(SolidMesh.loft("hull", outlines), paint))
    val grass = app.build("grass")(Model(hills.tiles("land").map(mesh => mesh.colored((place, normal) => color)).head, iron))
    new ProstorApp("Ground", 640, 360, types = ArraySeq(GroundMaterial.ground))
    println((hills.height(x, z), Placement.at(x, 90, z, yaw, pitch = 0.1, bank = 0.3), Placement.looking(from, to)))
    app.build("arm")(Model(mesh.onBones(0, 1)(point => point.x), iron))
    car.bend(bones)
    app.scene.lod(grass.root, NodeLod(end = 150))
    app.scene.lod(car.root, NodeLod(detail = 4))
    WoodsLook(detail = 0.5)
    val stand = app.build("stand")(Model(Mesh.ofVersions("stand", near -> 0, far -> 0.1), iron))
    app.build("sign")(Model(Node("sign", parts = ArraySeq(MeshPart(sign, paint, limits = LodLimits(most = 1))))))
    app.scene.lod(stand.root, NodeLod(distances = ArraySeq(120)))
    val (house, ridge) = (app.scene.node("house"), stand)
    val (mirror, turn) = (car.node("mirror_left").nn, Pga3dRotor.id)
    app.scene.mirrors.turn(mirror, turn)
    app.scene.mirrors.longestSide = 1024
    app.scene.mirrors.fade = MirrorFade(gone = 16, whole = 32)
    app.scene.lod(house, NodeLod(distances = ArraySeq(120), childrenAreVersions = true))
    app.scene.lod(ridge.root, NodeLod(begin = 900))
    app.scene.show(car.root, isShown = false)
    app.scene.change(car.model.nn.material("paint"), blue)
    val lamp = app.lights.add(lantern, post.root, "lamp")
    lamp.castsShadow = false
    lamp.mapScale = 2
    val lens = new ProjectorLens(lowBeam)
    println((Beam.around(spots, side = 513, color = hues), Beam.picture(lens.candela, width = 1.4, height = 0.5, columns = 1024, color = lens.color)))
    app.settings = app.settings.copy(light = light)
    app.settings = app.settings.copy(light = light.copy(sun = SunShadows(leastLux = 1)))
    app.settings = app.settings.copy(light = app.settings.light.withFilter(ShadowFilter.Penumbra))
    println(Material("asphalt", baseColor = LinearColor(0.08, 0.08, 0.08), roughness = 0.9, diffuseRoughness = 0.9))
    println(plastic.copy(specular = 0.2))
    println(leaf.copy(diffuseTransmission = 0.5, doubleSided = true))
    println(Material("cover", transmission = 1, baseColor = LinearColor(0.8, 0.02, 0.02), doubleSided = true))
    println((MirrorMaterial(silver), RayMaterial(paint), app.lights.drawn, app.input.controllers, own, classOf[LiveMesh]))
    val dust = smoke.source(SmokeKind.dust)
    smoke.settings = SmokeSettings(farthest = 1500)
    smoke.settings = SmokeSettings(farthest = 1500, hue = SmokeHue.grey)
    val trail = smoke.source(SmokeKind(radius = 0.4, rise = 0, spread = 0.3, life = 20, billows = 0.15, fineness = 0.25, turbulence = 0.2))
    sky.planet = Planet.earth.foggy(visibility = 150, scaleHeight = 30)
    app.settings = app.settings.copy(eye = app.settings.eye.copy(leastNits = 1), border = 64)
    app.settings = app.settings.copy(eye = app.settings.eye.copy(brightBias = 1))
    app.settings = app.settings.copy(eye = app.settings.eye.copy(highlightsFrom = 0.3))
    app.settings = AppSettings.parse(text)
    println(app.settings.text)
    app.inspecting.nn.show(AppPanel.Monitors)
    app.monitors.spread = WindowSpread.Three
    app.monitors.spread = WindowSpread.Monitor
    val camera = new FlyingCamera(from)
    new FlyingCamera(from, holdsMouse = true)
    val pace = new AppPace(app)
    pace.draw()
    val physics = new FixedStep(1.0 / 240)
    val eye = new AppEye(app)
    val panel = new LoadingPanel(app)
    while (app.nextFrame()) {
      camera.fly(app.input, app.dt)
      camera.turn(app.input)
      physics.advance(app.dt)(step())
      if (app.input.wasPressed(GLFW_KEY_R)) eye.jump()
      if (app.input.isDown(GLFW_KEY_W)) dust.emit(from, Pga3dVector.zero, amount = 1)
      wheelTrack.touch(contact, normal, width = 0.2, strength = slip)
      rubber.advance(app.dt)
      app.scene.move(car.root, Placement.at(x, 0, z, yaw))
      car.turn("wheel_fl", yaw = steer, forwards = rolled)
      sky.heavens = Heavens.over(latitude, dayOfYear = 172, solarHour = 20)
      new SkyClock(latitude, dayOfYear = 172, solarHour = 20, pace = 60)
      app.input.needsPointer = true
      sky.clouds = Clouds(cover = 0.6)
      sky.advance(app.dt)
      eye.follow()
      app.text.line("3 of 10", y = 0.1)
      val mark = app.onDisplay(viewpoint, to)
      if (mark != null) app.text.line("120 m", mark.x, mark.y, display = mark.display)
      ImGui.button("Start")
      panel.draw(isAlone = !car.isLoaded)
      app.lines.add(from, to, LineColor.red)
      app.look(head, Displays.row(2, width = 0.6, height = 0.34, distance = 0.7))
      app.draw(viewpoint)(list => pass.draw(list))
      app.view = SceneView.Overdraw
      app.marks.lamps = true
      app.savePng(Path.of("won.png"))
      Using.resource(app.shownPixels(hasOverlay = false))(_.await())
      Using.resource(app.hdrPixels())(_.await())
      println(app.pick(app.input.x, app.input.y))
    }
    println(app.explain(car.root))
    val remote = app.scope(new RemoteServer(app))
    remote.answer()
  }

  /** compiled only */
  def playLantern(night: Environment, places: FlatArray[Placement], head: Pga3dMotor): Unit = {
    val app = new ProstorApp("Street", 1280, 720, environment = night)
    app.load(Path.of("street.glb"))
    val post = app.load(Path.of("post.glb"), places)
    val lantern = Lamp(Beam.cone(candela = 4000, inner = 1.1, outer = 1.3), LampColor.ofKelvin(2700), reach = 30)
    app.lights.add(lantern, post.root, "lantern")
    while (app.nextFrame()) app.draw(app.look(head))
  }

  /** compiled only */
  def playHeadlamps(app: ProstorApp, lowBeam: Pga3dVector => Double, cabin: Pga3dAABB, isDark: => Boolean, pose: => Pga3dMotor, head: => Pga3dMotor): Unit = {
    val low = Lamp(Beam.picture(lowBeam, width = 1.4, height = 0.5), LampColor.ofKelvin(4300), reach = 120)
    val car = app.load(Path.of("car.glb"))
    val headlamps = ArraySeq("lamp_left", "lamp_right").map(app.lights.add(low, car.root, _, shinesThrough = car.root))
    app.lights.addPreciseBox(car.root, cabin)

    while (app.nextFrame()) {
      headlamps.foreach(_.factor = if (isDark) 1 else 0)
      app.scene.move(car.root, pose)
      app.draw(app.look(head))
    }
  }

  /** compiled only */
  def playTrack(app: ProstorApp, car: LoadedModel, ghost: TestGhost, pose: Pga3dMotor): Unit = {
    val track = app.work("the way of the ghost") { progress =>
      for (i <- 0 until 1000) yield {
        progress(i, 1000)
        ghost.poseAt(i)
      }
    }
    val panel = new LoadingPanel(app)
    while (app.nextFrame()) {
      if (track.isDone) app.scene.move(car.root, track.result.nn(app.frameNumber.toInt % 1000))
      panel.draw(isAlone = !track.isDone)
      app.draw(app.look(pose))
    }
  }

  /** compiled only */
  def playSmoke(heavens: Heavens, wheels: ArraySeq[TestWheel], carBox: Pga3dAABB, cabinBox: Pga3dAABB, car: TestDrive, displays: Displays): Unit = {
    val smoke = new Smoke(new EarthSky(heavens))
    val app = new ProstorApp("Drift", 1600, 900, environment = smoke)
    val tyres = wheels.map(_ => smoke.source(SmokeKind.tyre))
    val body = smoke.body(carBox, cabinBox)

    while (app.nextFrame()) {
      body.move(car.pose, car.velocity)
      for ((tyre, wheel) <- tyres.zip(wheels)) tyre.emit(wheel.contact, wheel.thrown, amount = 45 * wheel.sliding)
      smoke.advance(app.dt)
      app.draw(app.look(car.head, displays))
    }
  }

  /** compiled only */
  def playTracks(app: ProstorApp, wheels: ArraySeq[TestWheel], car: TestDrive, displays: Displays): Unit = {
    val rubber = app.scope(new GroundTracks(app.scene, TrackKind.rubber, metres = 4000))
    val marks = wheels.map(_ => rubber.source())

    while (app.nextFrame()) {
      for ((mark, wheel) <- marks.zip(wheels)) {
        if (wheel.isOnGround) mark.touch(wheel.contact, wheel.normal, width = 0.2, strength = wheel.sliding)   // 0: it rolls and leaves nothing
        else mark.lift()
      }
      rubber.advance(app.dt)
      app.draw(app.look(car.head, displays))
    }
  }

  test("a kind of track of one's own is numbers and a picture") {
    val clay = TrackKind(Material("clay", MaterialState.Marking(layer = 4), baseColor = LinearColor(0.2, 0.08, 0.04), opacity = 0.8, roughness = 0.9,
      baseColorMap = TrackPicture("clay")((across, along) => 1 - Math.abs(2 * across - 1))), pictureMetres = 2, seconds = 300)
    assert(clay.seconds == 300)
  }

  /** compiled only */
  def validationOfPlayer: VulkanValidation =
    if (Option(VulkanInstance.refusal(VulkanValidation.Core)).isEmpty) VulkanValidation.Core else VulkanValidation.Off

  /** compiled only */
  def fileOfPlayer(): Unit = {
    val file = new SettingsFile(new UserFolders("drive").config.resolve("settings.txt"))
    println(file.refusal)
  }

  /** compiled only */
  def playSettings(path: Path, pose: Pga3dMotor): Unit = {
    val file = new SettingsFile(path)
    Using.resource(new ProstorApp("Drive", 1280, 720, startWith = _.nearest(file.saved))) { app =>
      while (app.nextFrame()) {
        if (app.input.wasPressed(GLFW_KEY_M)) app.settings = app.settings.copy(samples = if (app.settings.samples == 1) 4 else 1)
        app.draw(app.look(pose))
      }
      file.save(app.settings)
    }
  }

  /** compiled only */
  def askForHdr(app: ProstorApp): Unit = {
    val window = app.windows(0)
    println(window.display)
    app.settings = app.settings.withScreen(window.display, Screen(VulkanSignal.Hdr10, white = 200, peak = 1000))
    Option(window.refusal).foreach(println)
  }

  def playLooking(app: ProstorApp, pose: Pga3dMotor, picture: Path): Unit = {
    while (app.nextFrame()) {
      if (app.input.wasPressed(GLFW_KEY_F7)) app.view = if (app.view == null) SceneView.Overdraw else null
      app.draw(app.look(pose))
      if (app.input.wasPressed(GLFW_KEY_F8)) {
        println(app.explain(app.scene.node("car/wheel_fl")))
        println(app.counts)
        println(app.report)
        println(app.pixel(640, 360).radiance)
        app.savePng(picture)
      }
    }
  }

  cardTest("a game looks for faults by two keys: a view in place of the light, and why a wheel is seen, the counts, the times, a pixel and a picture") { card =>
    val run = new HeadlessRun(frames = 5, script = (frame, input) => {
      input.keys.set(GLFW_KEY_F7, isDown = frame == 2)
      input.keys.set(GLFW_KEY_F8, isDown = frame == 4)
    })
    val folder = Files.createTempDirectory("prostor-faults-").nn
    val said = new ByteArrayOutputStream
    Using.resource(new ProstorApp("faults", 1280, 720, run, validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { app =>
      app.build("car") {
        val wheel = SolidMesh.box("tyre", -0.3, -0.3, -0.3, 0.3, 0.3, 0.3)
        Model(Node("car", children = ArraySeq(Node("wheel_fl", Placement.at(0, 0, 4), parts = ArraySeq(MeshPart(wheel, Material("rubber")))))))
      }
      Console.withOut(said)(playLooking(app, Pga3dMotor.id, folder.resolve("seen.png")))
      assert(app.view == SceneView.Overdraw)
    }
    val text = said.toString
    for (part <- Seq("wheel_fl stands at 0.00 0.00 4.00", "display 1: seen", "1 object in the scene", "main/color_over_depth", "Radiance(")) assert(text.contains(part), text)
    assert(Files.size(folder.resolve("seen.png")) > 0)
  }

  cardTest("hello with a text of its own for the light: every surface shines in its own colour") { card =>
    val run = new HeadlessRun(frames = 3)
    val flat = new GlslReplacement("lit", """
      struct Lit { vec3 nits; float behind; };
      Lit lit(Surface s, SurfacePoint at) { return Lit(4000.0 * s.color, 0.0); }""")
    val app = new ProstorApp("Hello", 480, 270, run, shaders = ArraySeq(flat))
    Using.resource(app) { app =>
      playHello(app)
      val box = app.pixel(240, 125).radiance
      assert(Math.abs(box.r / (4000 * 0.8) - 1) < 0.01 && Math.abs(box.g / (4000 * 0.2) - 1) < 0.01)
    }
  }

  /** compiled only: a test takes nobody's screen */
  def showOnAllMonitors(app: ProstorApp, inOneWindow: Boolean): Unit = {
    if (inOneWindow) app.window.nn.span()
    else {
      val monitors = app.glfw.nn.monitors
      app.window.nn.fullScreen(monitors.head)
      for (monitor <- monitors.tail) app.addWindow(1280, 720).window.nn.fullScreen(monitor)
    }
  }

  /** compiled only: the answers to a cross */
  def playClosing(app: ProstorApp, isSaved: Boolean): Boolean = {
    var isAsking = false
    while (app.nextFrame() && !app.windows.exists(_.isCloseAsked)) app.draw(app.look(Pga3dMotor.id))
    if (app.windows(0).isCloseAsked && !isSaved) {
      app.windows(0).keepOpen()
      isAsking = true
    }
    app.removeWindow(app.windows(2))
    isAsking
  }

  cardTest("the short program runs without a window: a ball falls before the camera, W flies to it") { card =>
    val run = new HeadlessRun(frames = 30, script = (frame, input) => input.keys.set(GLFW_KEY_W, isDown = frame > 10))
    Using.resource(headlessApp(card, run = run, width = 320, height = 180)) { app =>
      playSpheres(app)
      assert(app.frameNumber == 30)
      val white = app.pixel((0.5 * 320 - 2.2 * 27).toInt, 100)
      val sky = app.pixel(5, 5)
      assert(sky.isBackground && sky.radiance.b > sky.radiance.r && sky.radiance.r > 100)
      assert(!white.isBackground && white.distance < 5.5, "8.3 m away at the start, 10 m/s for a third of a second")
      val ground = app.pixel(160, 175)
      assert(!ground.isBackground && Math.abs(ground.place.nn.y) < 0.02)
    }
  }

  for (label <- Seq("color", "depth")) cardTest(s"F1 shows the times, the memory and main/$label over the balls") { card =>
    val folder = Path.of("target", "pictures", s"f1-$label", card.name.replaceAll("[^A-Za-z0-9]+", "-"))
    val run = new HeadlessRun(frames = 60, png = folder, every = 60, script = (frame, input) => input.keys.set(GLFW_KEY_F1, isDown = frame == 2))
    Using.resource(new ProstorApp("Spheres", 1280, 720, run, inspector = true, validation = VulkanValidation.Core,
      card = _.devices.find(_.name == card.name).get)) { app =>
      val image = app.inspecting.nn.image
      image.choose(s"main/$label")
      image.distanceRange.set(1.0, 100.0)
      playSpheres(app)
      assert(app.report.contains("inspector/image"))
    }
  }

  val boxes = new ModelReader(version = 1, ".boxes")((file, files) => {
    def text(of: Path): String = new String(files.read(of).toArray(JAVA_BYTE), "UTF-8")   // a file that is not there is an error with its name

    val color = text(file.resolveSibling("colour.txt")).split(' ').map(_.toDouble)        // a file beside it: a change of it is seen too
    val paint = Material("paint", baseColor = LinearColor(color(0), color(1), color(2)))
    val parts = for ((line, i) <- text(file).linesIterator.zipWithIndex.to(ArraySeq)) yield line.split(' ') match {
      case Array(name, x, y, z) => MeshPart(SolidShape.Box.mesh(name, Pga3dVector(x.toDouble, y.toDouble, z.toDouble)), paint)
      case _ => throw new ModelException(file.toString, s"line ${i + 1}", s"'$line' is no box")
    }
    Model(Node("boxes", parts = parts))
  })

  def playBoxes(yard: Path): Unit = {
    val app = new ProstorApp("Yard", 1280, 720, readers = ArraySeq(boxes))
    app.load(yard)                                                                        // "yard.boxes"
  }

  test("the reader of the README reads its format") {
    val folder = Files.createTempDirectory("prostor-boxes")
    Files.writeString(folder.resolve("colour.txt"), "0.8 0.1 0.05")
    val file = Files.writeString(folder.resolve("yard.boxes"), "crate 1 0.6 1\nlid 1.1 0.1 1.1")
    given Arena = Arena.ofAuto()
    val model = new ModelReaders(boxes).source(file).read(new ModelFiles)
    assert(model.root.parts.map(_.mesh.name) == ArraySeq("crate", "lid") && model.root.parts(0).material.baseColor == LinearColor(0.8, 0.1, 0.05))
    TestFolders.delete(folder)
  }

  test("the program written by hand runs in a window until it is closed") {
    val glfw = try new Glfw catch { case e: GlfwException => cancel(e) }
    Using.resource(glfw) { glfw =>
      GlfwTestWindow.hint(isVisible = false)
      Using.resource(new GlfwWindow(glfw, "a test of Prostor", 320, 180)) { window =>
        val closing = new Thread(() => {
          Thread.sleep(1000)
          glfwSetWindowShouldClose(window.handle, true)
        })
        closing.start()
        try playSpheresByHand(window) finally closing.join()
      }
    }
  }
}


trait TestDrive {
  def step(): Unit
  def pose: Pga3dMotor
  def velocity: Pga3dVector
  def steer: Double
  def rolled: Double
  def bones: FlatArray[Placement]
  def head: Pga3dMotor
  def isBraking: Boolean
}


trait TestTile {
  def name: String
  def box: Pga3dAABB
  def file: Path
  def place: Placement
  def posts: FlatArray[Placement]
}


trait TestPass {
  def draw(list: VulkanCommandList): Unit
}


trait TestWheel {
  def contact: Pga3dPoint
  def thrown: Pga3dVector
  /** 0 to 1 */
  def sliding: Double
  def isOnGround: Boolean
  def normal: Pga3dVector
}


/** a reader of a program */
object CarPack {
  def read(bytes: MemorySegment, part: String)(using Arena): Model = Model(SolidMesh.box(part, Pga3dAABB(Pga3dPoint(0, 0, 0), Pga3dPoint(1, 1, 1))), Material(s"${bytes.byteSize}"))
}
