package me.kright.prostor.nature

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.scene.MaterialType
import me.kright.prostor.view.Viewpoint

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** All that lies, stands, grows and flows on a [[Land]], its bridges too, followed by one call: `types = Nature.types` of the app. Each part is there to be used as if it was made alone. One of a program's own takes the place of
 * a part whose look is `none`, with the same `ground.windows` and `wind`. Closed with the app.
 *
 * @param startWind null for one of its own
 * @param pictures  see [[Ground]] */
final class Nature(app: ProstorApp, val land: Land, startLook: NatureLook = NatureLook(), startWind: Wind | Null = null, pictures: Arena ?=> GroundPictures = Ground.pictures) extends AutoCloseable {
  val wind: Wind = if (startWind == null) new Wind(app) else startWind
  val ground: Ground = new Ground(app, land, startLook.ground, pictures)
  val grass: Grass = new Grass(app, ground.windows, wind, startLook.grass)
  val woods: Woods = new Woods(app, land, startLook.woods, wind, ground.windows)
  val stones: Stones = new Stones(app, land, startLook.stones, ground.windows)
  val water: Water = new Water(app, ground.windows, wind, startLook.water)

  private var ofRoads = new Roads(app, ground)

  /** another one after another `asphalt` */
  def roads: Roads = ofRoads

  /** what its parts have now */
  def look: NatureLook = NatureLook(ground.look, grass.look, woods.look, stones.look, water.look)

  /** Between two frames: that of a player's settings. Bridges are away for some frames if the asphalt is another one. */
  def look_=(value: NatureLook): Unit = {
    val hasOtherAsphalt = value.ground.asphalt != ground.look.asphalt
    ground.look = value.ground
    if (hasOtherAsphalt) {
      ofRoads.close()
      ofRoads = new Roads(app, ground)
    }
    grass.look = value.grass
    woods.look = value.woods
    stones.look = value.stones
    water.look = value.water
  }

  /** Once a frame, before the draw. */
  def follow(viewpoint: Viewpoint): Unit = {
    ground.follow(viewpoint)
    grass.follow(viewpoint)
    woods.follow(viewpoint)
    stones.follow(viewpoint)
    water.follow(viewpoint)
  }

  /** whether all of it is there, to the horizon */
  def isReady: Boolean = ground.isReady && ofRoads.isReady && grass.isReady && woods.isReady && stones.isReady && water.isReady

  override def close(): Unit = {
    water.close()
    stones.close()
    woods.close()
    grass.close()
    ofRoads.close()
    ground.close()
  }
}


object Nature {
  val types: ArraySeq[MaterialType[?]] = Ground.types ++ Roads.types ++ Grass.types ++ Woods.types ++ Stones.types ++ Water.types
}
