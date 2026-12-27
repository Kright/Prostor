# street

No program: the town of `drift`, all of it made in code but the lanterns, which `tools/models Lantern` brings. `bench` draws much of it too.

| | |
|---|---|
| `StreetPiece` | a part of a street, straight or bent; the next one is put to its end: `first.toRight(radius = 21).straight(100)` |
| `Street` | where houses, trees and lanterns stand along such pieces; `Street.lamps` lights the lanterns, `Street.isDark` tells when |
| `Square` | the same round a square, with streets out of it |
| `Roadside`, `HouseKind` | houses by their kinds and trees; two of them make one, `square ++ street`, so each model is there once |
| `StreetModels` | the ground of a street and of a square, houses, trees: what is dry and rough, brighter by one's own lamps |
| `CarBeams` | the light of dipped headlamps and of those that brake |
| `Vienna` | the sky over it at an hour of a midsummer day |

In `src/testkit`, for `bench` and suites alone: `CarModel` and `CarLamps`, a car made in code; `buildStreet`, a street that repeats, `DrivenCar` on it, `LitStreet`, the same by night; `buildSquare`.
In `src/test` are programs that measure a start of the engine and a change of settings there: `engine/DESIGN.md`.
