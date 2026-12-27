package me.kright.prostor.light

import me.kright.gametools.pga3d.{Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.*
import me.kright.prostor.model.*
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** A road with balls, a pane of glass and lamps, all behind the viewer at zero, who looks along z into a wall of mirror.
 *
 * @param hasSun its shadows; without it the lamps have theirs
 * @param ev100  the exposure
 * @param side   of the mirror, metres
 * @param hasMeshlets it is made with them, and its things are cut */
final class MirroredRoad(scope: CloseableScope, compiler: ShaderCompiler, environment: Environment, hasSun: Boolean, reflections: SceneReflections = SkyReflections, ev100: Double = 13,
                         side: Double = 40, hasMeshlets: Boolean = false)
                        (using arena: Arena, device: VulkanDevice) {
  private val (width, height) = (320, 200)
  private val placeOfGlass = Placement(Pga3dTranslator.addVector(Pga3dVector(0, 0, 3)).toMotor)

  val scene: Scene = scope(new Scene(compiler, environment, HdrPicture.formats(), new LodByError(pixels = 1), lighting = LampLighting, reflections = reflections,
    leastMeshlets = TestMeshlets.least, hasMeshlets = hasMeshlets))
  scene.prepare(ShadowImage.formats)
  scene.mirrors.scale = 1

  stand(TestShapes.wall(400), Material("road", baseColor = LinearColor(0.3, 0.3, 0.3), roughness = 0.5), Pga3dVector(0, -1.5, 0),
    turn = Pga3dRotor.rotation(Pga3dVector(0, 0, -1), Pga3dVector(0, 1, 0)))
  private val random = new Random(4)
  for (i <- 0 until 30) {
    stand(TestShapes.sphere(), Material(s"ball $i", roughness = 0.4), Pga3dVector(random.between(-9.0, 9.0), random.between(-1.5, 2.0), random.between(-60.0, -6.0)), 0.6)
  }
  val pane: SceneNode = stand(TestShapes.wall(3), Material("pane", transmission = 0.8, roughness = 0.1, doubleSided = true), Pga3dVector(1, 0, -5))
  val glass: SceneNode = scene.add(scene.load(Model(TestShapes.wall(side), MirrorMaterial(Material("silver", baseColor = LinearColor.white)))), placeOfGlass)

  private val lamp = Lamp(Beam.around(MirroredRoad.candela), LampColor.white, reach = 40)
  private val lamps = ArraySeq.tabulate(24)(i => Placement(Pga3dTranslator.addVector(Pga3dVector(if (i % 2 == 0) 4 else -4, 2, -8.0 * (i + 1))).toMotor, 0.1))
  private val lenses = for ((place, i) <- lamps.zipWithIndex) yield {
    val node = scene.add(scene.load(Model(TestShapes.sphere(rings = 8), Material("lens", baseColor = LinearColor.black, emission = LinearColor.white))), place)
    scene.lens(node, lamp = i)
  }

  private val picture = scope(new HdrPicture("test", width, height))
  private val room = scope(new HdrPicture("room", 2 * width, 2 * height))
  ArraySeq(picture, room).foreach(_.exposure = Exposure.ofEv100(if (hasSun) ev100 else 4))
  private val farLamps = scope(new FarLamps(compiler, environment))
  private val beam = scope(new BeamPictures)(lamp.beam)
  private val light = new FrameLamps
  for ((place, i) <- lamps.zipWithIndex) light.still.put(i, lamp, place.pose)
  private val culler = scope(new ShadowCuller(compiler))
  private val placer = scope(new MapRowPlacer(compiler))

  val viewpoint: Viewpoint = Viewpoint(Camera(Pga3dTranslator.id.toMotor, fovY = 0.8, aspect = width.toDouble / height), picture)

  def stand(mesh: Mesh, material: Material, at: Pga3dVector, scale: Double = 1, turn: Pga3dRotor = Pga3dRotor.id): SceneNode =
    scene.add(scene.load(Model(if (hasMeshlets) TestMeshlets.cut(mesh, triangles = 12) else mesh, material)), Placement(Pga3dTranslator.addVector(at).geometric(turn), scale))

  /** what the mirror should show: the world without it, from the image of the eye, left and right exchanged
   *
   * @param aim of its `glass` */
  def truth(name: String, lampPixels: Double = 4, aim: MirrorAim | Null = null): HdrTestPixels = {
    scene.show(glass, isShown = false)
    val seen = drawn(name, TestMirrors.reflected(viewpoint, MirrorShape.of(TestShapes.wall(side)).at(placeOfGlass, aim)), hasPictures = false, lampPixels)()
    scene.show(glass, isShown = true)
    seen
  }

  /** @param hasPictures mirrors by a camera
   *  @param lampPixels  see [[FrameLamps.write]]
   *  @param before      after `select`, before all that draws the scene */
  def drawn(name: String, from: Viewpoint = viewpoint, hasPictures: Boolean = true, lampPixels: Double = 4)
           (before: (VulkanCommandList, SceneSelection) => Unit = (_, _) => ()): HdrTestPixels = {
    val sun = if (hasSun) new SunMaps(scene) else null
    val ofLamps = if (hasSun) null else new LampMaps(scene, placer, LampShadows(texelsAFrame = Int.MaxValue))
    try {
      device.queue.run("test/mirror") { list =>
        val seen = scene.select(list, from)
        before(list, seen)
        if (sun != null) {
          val maps = culler.begin(list, seen)
          sun.plan(list, seen, maps)
          culler.cull(list, maps)
          sun.draw(list)
          sun.write(list, seen)
        }
        if (ofLamps != null) {
          val maps = culler.begin(list, seen)
          ofLamps.plan(list, seen, light, maps)
          culler.cull(list, maps)
          ofLamps.draw(list)
          ofLamps.write(list, seen)
        }
        light.write(list, from, lamps.size, lampPixels, sun, ofLamps)(i => LampRow.of(lamp, beam, lamps(i), lenses(i)))
        if (hasPictures) scene.mirrors.draw(list, seen, room, light) { draws =>
          farLamps.draw(list, draws, light)
        }
        val draws = scene.prepass(list, seen, picture)
        scene.opaque(list, draws, light)
        farLamps.draw(list, draws, light)
        scene.blended(list, draws, light)
        picture.resolve(list)
      }
      HdrTestPixels.of(picture).save(name)
    } finally {
      if (sun != null) sun.close()
      if (ofLamps != null) ofLamps.close()
    }
  }
}


object MirroredRoad {
  /** of each lamp along `way`, they shine along z */
  def candela(way: Pga3dVector): Double = 200 + 3000 * Math.pow(Math.max(way.z, 0), 3)
}
