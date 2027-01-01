package me.kright.prostor.region

/** A thing that stands at a point. */
enum SpotKind derives CanEqual {
  case Tree, Shrub, Lamp
  /** where feet cross a street, at one of its nodes */
  case Crossing
  case TrafficLight, StopSign, BusStop, TramStop, Bench, WasteBasket, Bollard, Gate, Fountain, Monument, Flagpole, Chimney, Mast, BicycleParking, Kiosk, Shelter, SubwayEntrance
  /** a door of a house, on its outline */
  case Entrance
}
