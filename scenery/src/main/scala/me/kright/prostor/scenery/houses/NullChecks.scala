package me.kright.prostor.scenery.houses

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.model.LinearColor
import me.kright.prostor.region.{GeoPoint, GroundPoint, HouseFace, RoofMaterial, Street}
import me.kright.prostor.scenery.HouseStyle

private[houses] given nullChecks: CanEqual[LinearColor | GroundPoint | FlatArray[?] | HouseFace | Street | HouseStyle | Null, Null] = CanEqual.derived
private[houses] given CanEqual[RoofMaterial | Null, RoofMaterial | Null] = CanEqual.derived
private[houses] given CanEqual[GeoPoint | Null, Null] = CanEqual.derived
