package me.kright.prostor.examples

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.acoustics.*
import me.kright.prostor.model.Placement
import me.kright.prostor.sound.{SoundSource, SoundWorld}

import scala.collection.immutable.ArraySeq

/** What sounds in a [[PlaceToHear]], who hears it, and its walls, which are taken away and put back. */
final class PlaceSounds(val place: PlaceToHear, sound: SoundWorld, acoustics: AcousticWorld) extends AutoCloseable {
  private val mesh = AcousticMesh.of(place.model)
  private var walls: ArraySeq[AutoCloseable] = ArraySeq.empty
  private var stopping: MovingBox | Null = null

  val car: SoundSource = sound.play(MadeSounds.motor(hertz = 55), Pga3dPoint(0, 0.7, place.carZ), levelDb = 98, isLooped = true)
  val lorry: SoundSource | Null = if (place.hasLorry) sound.play(MadeSounds.motor(hertz = 31), Pga3dPoint(0, 1, PlaceSounds.lorryZ), levelDb = 74, isLooped = true) else null
  /** aside of the house, where there is one */
  val knocks: SoundSource = sound.play(MadeSounds.knock(), if (place.hasLorry) Pga3dPoint(12, 1.2, 13) else Pga3dPoint(6, 1.2, 3), levelDb = 100, isLooped = true)
  var carPlace: Placement = Placement.id
  var head: Pga3dMotor = PlaceSounds.standing
  /** the ride has begun again */
  var isCut = false
  private var rides = 0
  var lorryPlace: Placement = Placement.id

  isWalled = true
  if (place.isRidden) {
    knocks.gain = 0
    car.isCarried = true
    // of a car that rolls fast walls get the tyres above all, and its open seat hears those through its body
    car.echoDb = 16
  }

  def isWalled: Boolean = walls.nonEmpty

  def isWalled_=(isThere: Boolean): Unit = if (isThere != isWalled) {
    if (isThere) {
      val box = if (place.hasLorry) acoustics.addMoving(PlaceSounds.lorryBox, AcousticMaterial.steel, "the lorry") else null
      stopping = box
      walls = ArraySeq(acoustics.add(mesh)) ++ Option(box)
    } else {
      walls.foreach(_.close())
      walls = ArraySeq.empty
      stopping = null
    }
  }

  /** @param seconds since the car was at the left; it is at the right after [[PlaceSounds.pass]], and then drives back */
  def drive(seconds: Double): Unit = {
    // from 1 at the left to -1 at the right
    val side = if (place.isRidden) 1 - seconds % PlaceSounds.pass / PlaceSounds.pass * 2 else Math.abs(seconds % (2 * PlaceSounds.pass) / PlaceSounds.pass * 2 - 2) - 1
    carPlace = Placement.at(side * place.halfWay, 0, place.carZ)
    car.place = carPlace(Pga3dPoint(0, 0.7, 0))
    if (place.isRidden) {
      head = Placement.at(side * place.halfWay - 0.2, 1.2, place.carZ, yaw = Math.PI / 2).pose
      isCut = (seconds / PlaceSounds.pass).toInt != rides
      rides = (seconds / PlaceSounds.pass).toInt
    }
    if (lorry != null) {
      lorryPlace = Placement.at(-side * 0.5 * place.halfWay, 0, PlaceSounds.lorryZ)
      lorry.place = lorryPlace(Pga3dPoint(0, 1, 0))
      val box = stopping
      if (box != null) box.move(lorryPlace.pose)
    }
  }

  def close(): Unit = {
    isWalled = false
    car.stop()
    knocks.stop()
    if (lorry != null) lorry.stop()
  }
}


object PlaceSounds {
  val standing: Pga3dMotor = Placement.at(0, 1.7, 0).pose
  /** seconds from one end of the way to the other */
  val pass = 9.0
  private val lorryZ = 5.0

  val carBox: Pga3dAABB = Pga3dAABB(Pga3dPoint(-2.2, 0.3, -0.9), Pga3dPoint(2.2, 1.5, 0.9))
  val lorryBox: Pga3dAABB = Pga3dAABB(Pga3dPoint(-5, 0.4, -1.25), Pga3dPoint(5, 3.6, 1.25))
}
