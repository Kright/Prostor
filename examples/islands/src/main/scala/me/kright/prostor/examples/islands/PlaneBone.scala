package me.kright.prostor.examples.islands

/** The bones of the plane, by `ordinal`. A wing at rest is on the [[Body]], and so an aileron has two: one for the wing at rest, one for the bent wing. */
enum PlaneBone derives CanEqual {
  case Body, Propeller, LeftElevator, RightElevator, Rudder, LeftWing, RightWing, LeftAileron, RightAileron, LeftAileronOfWing, RightAileronOfWing,
    LeftLeg, RightLeg, LeftWheel, RightWheel, TailLeg, TailWheel
}
