# Sound: what is not built

`prostor-sound` is there, a head and walls upon it, `prostor-acoustics`, and engines, tyres and winds, `prostor-voices`: their `README.md`, and `DESIGN.md` for how they are made. Here is what is not: tools for an agent, a shorter way to the speaker.
**S** comes from a car simulator that has such a mixer.

## 1. For an agent
With `prostor-remote` a program gives `explain`, `report` and the last seconds as a spectrogram as three `RemoteTool`s: an agent sees and does not hear.

## 2. From a frame to the speaker
A target of 45 ms: age of the frame 8, block 5, queue 11, period of the device 5, limiter 3, head 2; 11 are left for the sound server and the card, of which SDL tells nothing: a microphone will. On Windows SDL asks `IAudioClient3` for the period nearest to ours that the driver allows, else it is 10 ms. Neither Windows nor the Deck is measured.
With ZGC such a queue had no gap in 5.5 minutes on a desktop, one or two a session on a Steam Deck; they come when all cores are busy and the thread sleeps for 14 ms S.

## 3. Not planned
More than two speakers, supersonic flight, near walls as mirrors, the way round a corner.
**Risk**: a crash in native code ends the program.

## 4. Weighed and rejected

| What | Why not |
|---|---|
| Resonance Audio, Project Acoustics; FMOD, Wwise | archived; closed |
| our rays through callbacks of the library | up into Java for each batch |
| baked reflections and paths | nothing is baked here |
| a process of its own | safe from crashes, dearer to build |

Sources: [Steam Audio](https://valvesoftware.github.io/steam-audio/doc/capi/index.html), [SDL3](https://wiki.libsdl.org/SDL3/CategoryAudio), [sound on Windows](https://learn.microsoft.com/en-us/windows-hardware/drivers/audio/low-latency-audio).
