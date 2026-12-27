package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.*
import me.kright.prostor.scene.TestScenes.at
import me.kright.prostor.vulkan.VulkanDevice

import scala.collection.immutable.ArraySeq

/** What a lamp may leave out of its shadows. */
class SceneGroupSuite extends SceneSuite {
  /** by stands */
  private def groupsOf(scene: Scene, node: SceneNode)(using VulkanDevice): Seq[Int] = {
    device.queue.run("test/groups")(scene.select(_, looking(Pga3dPoint(0, 0, 0), 64, 40)))
    records(scene.tables.objects.extras, node.parts.head.firstSlot, node.objectCount).map(_.group)
  }

  private def car(scene: Scene): SceneModel = {
    def ball(name: String, children: Node*): Node = {
      Node(name, if (name == "car") Placement.id else at(0, 1, 0), ArraySeq(MeshPart(TestShapes.sphere(rings = 4), Material(name))), children.to(ArraySeq))
    }

    scene.load(new Model(ball("car", ball("mirror", ball("glass")), ball("wheel")), ArraySeq.empty))
  }

  deviceTest("a tree is a group at each of its stands, a node that is asked about is one with all below it") {
    withScene(dark, new OneVersion(0)) { scene =>
      val model = car(scene)
      val (first, cars) = (scene.add(model, at(0, 0, 0)), scene.add(model, FlatArray.from(ArraySeq(at(3, 0, 0), at(6, 0, 0)))))
      val names = ArraySeq("mirror", "glass", "wheel")
      val whole = scene.groupOf(first)
      assert(names.forall(name => groupsOf(scene, first.node(name)) == Seq(whole)))
      val ofCars = groupsOf(scene, cars)
      assert(ofCars.distinct.size == 2 && !ofCars.contains(whole) && groupsOf(scene, cars.node("glass")) == ofCars)

      val mirrors = Seq(0, 1).map(scene.groupOf(cars.node("mirror"), _))
      assert(mirrors.distinct.size == 2 && (mirrors ++ ofCars :+ whole).distinct.size == 5)
      assert(groupsOf(scene, cars.node("mirror")) == mirrors && groupsOf(scene, cars.node("glass")) == mirrors)
      assert(groupsOf(scene, cars) == ofCars && groupsOf(scene, cars.node("wheel")) == ofCars)
      assert(scene.groupOf(cars.node("mirror"), 1) == mirrors(1) && scene.groupOf(cars.node("glass"), 1) == mirrors(1))

      val later = scene.add(model, at(9, 0, 0))
      assert(!(mirrors ++ ofCars :+ whole).contains(groupsOf(scene, later).head))
      val hung = scene.add(model, at(0, 0, 1), under = cars.node("glass"))
      assert(groupsOf(scene, hung) == mirrors)
    }
  }

  deviceTest("a thing is in one group, that of the outermost node asked about") {
    withScene(dark, new OneVersion(0)) { scene =>
      val node = scene.add(car(scene), at(0, 0, 0))
      val glass = scene.groupOf(node.node("glass"))
      val mirror = scene.groupOf(node.node("mirror"))
      assert(glass != mirror && scene.groupOf(node.node("glass")) == mirror && groupsOf(scene, node.node("glass")) == Seq(mirror))
      val whole = scene.groupOf(node)
      assert(scene.groupOf(node.node("glass")) == whole && scene.groupOf(node.node("mirror")) == whole)
      for (name <- ArraySeq("mirror", "glass", "wheel")) assert(groupsOf(scene, node.node(name)) == Seq(whole))
      assert(intercept[IllegalArgumentException](scene.groupOf(node, 1)).getMessage == "car stands at 1 places and is asked about the place 1, they count from 0")
    }
  }
}
