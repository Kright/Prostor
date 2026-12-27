package me.kright.prostor.loading

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dRotor
import me.kright.prostor.model.{ModelException, Placement}
import me.kright.prostor.scene.{Scene, SceneModel, SceneNode}

import scala.collection.immutable.ArraySeq

/** A model on its way into a scene, and there: made by a [[ModelLoader]], used on the thread that changes the scene.
 *
 * @param root stands in the scene from the first moment; the model comes under it */
final class LoadedModel private[loading](val name: String, val root: SceneNode, scene: Scene, private[loading] val stand: SceneModel,
                                        private[loading] val reading: LoopWork[SceneModel]) extends AutoCloseable {
  private val found = new java.util.HashMap[String, SceneNode]()
  private val atRest = new java.util.IdentityHashMap[SceneNode, Placement]()
  private[loading] var placeholder: SceneNode | Null = null
  private var ofScene: SceneModel | Null = null
  private var isOpen = true

  /** Null until it is loaded. Its materials are those of this model alone. */
  def model: SceneModel | Null = ofScene

  def isLoaded: Boolean = ofScene != null

  def isClosed: Boolean = !isOpen

  /** why it will never be there */
  def failure: ModelException | Null = reading.failure match {
    case why: ModelException => why
    case _ => null
  }

  /** its images and its meshes, and one more when they are in the scene */
  def progress: WorkProgress = reading.progress

  /** @param path of a node of the model: "wheel_fl", or "front/wheel" when a name repeats
   *  @return null until it is loaded */
  def node(path: String): SceneNode | Null = if (!isLoaded) null else {
    val known = found.get(path)
    if (known != null) known
    else {
      val node = root.node(path)
      found.put(path, node)
      node
    }
  }

  /** Turns a part from where the model has it, about the zero of its node: a door, a hatch, the barrel of a gun. Nothing before it is loaded, for a game that says it in each frame.
   *
   * @param path  as of [[node]]
   * @param rotor in the axes of the part at rest: `Placement.turn(…)`, or any other */
  def turn(path: String, rotor: Pga3dRotor): Unit = {
    val part = node(path)
    if (part != null) {
      // it may be one that the program has put under the model
      val rest = atRest.computeIfAbsent(part, _.places(0))
      scene.move(part, Placement(rest.pose.geometric(rotor), rest.scale))
    }
  }

  /** The same by the angles of a wheel and of a steering wheel.
   *
   * @param yaw       radians to the right, as of `Placement.at`: a wheel that is steered
   * @param forwards  radians, its top goes towards its +z: a wheel that rolls. It is `-pitch` of `Placement.turn`
   * @param clockwise radians for who looks along its +z: a steering wheel, to the right. It is `bank` */
  def turn(path: String, yaw: Double = 0, forwards: Double = 0, clockwise: Double = 0): Unit =
    turn(path, Placement.turn(yaw, pitch = -forwards, bank = clockwise))

  /** The pose of its meshes with bones, as [[Scene.bend]] takes it: a spring, an arm, a suspension. Nothing before it is loaded, for a game that says it in each frame. */
  def bend(bones: FlatArray[Placement]): Unit = {
    val loaded = ofScene
    if (loaded != null) scene.bend(loaded, bones)
  }

  private[loading] def arrive(model: SceneModel, node: SceneNode): Unit = {
    ofScene = model
    rememberRest(node)
  }

  private def rememberRest(node: SceneNode): Unit = {
    atRest.put(node, node.places(0))
    node.children.foreach(rememberRest)
  }

  /** what the reader, the import and the scene ignored or changed, in words */
  def notes: ArraySeq[String] = {
    val loaded = ofScene
    if (loaded == null) ArraySeq.empty else loaded.model.notes ++ loaded.notes
  }

  /** `take` gets the error in place of who calls `nextFrame` */
  def onFailure(take: ModelException => Unit): this.type = {
    reading.onFailure { case why: ModelException => take(why) }
    this
  }

  /** All of it leaves the scene, or never comes there. */
  override def close(): Unit = if (isOpen) {
    isOpen = false
    reading.close()
    stand.close()
    val loaded = reading.result
    if (loaded != null) loaded.close()
  }
}


object LoadedModel {
  given CanEqual[LoadedModel | Null, Null] = CanEqual.derived
}
