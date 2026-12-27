# prostor-remote: who is let in, how a question goes, what was rejected

For who changes the module; how to use it is in `README.md`.

```
client → RemoteDoor → McpProtocol → RemoteQuestions → a RemoteTool, on the thread of the loop
          who may ask   MCP            waits, gives up    RemoteAnswering.poll once a turn → RemoteAnswer → png beside
```
Each knows only the next one: MCP may change and no tool notices, and a tool is tested without HTTP.

## The door
It has no password: a game runs on the machine of its owner, who starts the agent too. What stays is what nobody notices:

| Who | What stops them |
|---|---|
| another machine | the socket is bound to 127.0.0.1, by number, for a file of hosts may give `localhost` another; no argument gives another address |
| a web page in a browser of this machine | it cannot leave `Origin` out, and any `Origin` is refused; a name of its own that leads to 127.0.0.1 (DNS rebinding) comes with its `Host`, and only `127.0.0.1:port` and `localhost:port` pass. No header of CORS is ever sent |
| one who sends without an end | 1 MiB a body, read no further; a request comes whole in 10 s; 64 connections, 32 requests answered at once, more get 503; JSON nested 32 deep |
| one who asks without an end | 16 questions wait, more are refused at once; the loop takes one piece a turn whatever waits |

- Not stopped: any program and any user of this machine sees the picture and changes settings while the door is open.
- **Tools run no code and take no path.** `save` of the editor writes the open file alone, and a line of a model there may only have a file that its owner offers. That is what holds when an agent is talked into something by a text it has read.
- **The port is 21767 for all programs**, so that a client is told once. It has no owner at IANA, a search finds no program that uses it, and it is below 32768, where Linux begins to take ports for passing connections. *Rejected*: 7077, the port of Apache Spark.
- **A port that is taken leaves the program without a door**, and `app.tell` says so: a game that does not start because of a door is worse. *Rejected*: the next free port, for the client would ask the first program and nobody would know why.
- **A door is shut in order**: the questions first, so who waits gets an answer, then the server, which gives a second to those answers. Cut off at once a client saw a broken connection and did not know why.
- *Rejected*: a password, new at each start, in a header: each start wanted a command or a file of its own.
- The limits of time and of connections are properties of the process, read once by `jdk.httpserver`: who has set them keeps their own.

## MCP
- One address, one POST, one JSON object back; no streams and no sessions, so there is nothing to keep of a client. The JDK's server is enough, JSON is by jsoniter, which `prostor-gltf` has already.
- [2026-07-28](https://modelcontextprotocol.io/specification/2026-07-28/basic/transports/streamable-http): `server/discover`, a version and capabilities in each request, headers that must say what the body does. 2025-11-25, 2025-06-18 and 2025-03-26 begin with `initialize`. One is told from the other by the version in the request.
- **Claude Code 2.1.358 takes the new one**: `server/discover`, then the list of the tools (looked at by a relay between them, 2026-12-25).
- An unknown tool is an error of the protocol with HTTP 200, for clients do not show the body of a 400 to the model. Wrong arguments are an *answer* with `isError`: the model reads it and asks better.
- Claude Code cuts instructions and descriptions at 4096 letters and puts a text over 50 000 into a file: texts are cut at 40 000, at the end of a line.
- *Rejected*: the SDK of MCP for Java, with Jackson and Reactor for some 200 lines; a thin adapter process between, one more thing to install and to start; `stdio`, for the program is there before the agent.

## The loop
- A tool runs between two frames on the thread of the loop, the only one that may touch a scene. What waits for the GPU is polled, never awaited; `pixel` and `explain` alone wait for one list, 1 to 6 ms.
- **Who asks always gets a reply**: `beginS` for the loop to take the question up, then `answerS`. The reply says in which line of the program the loop stands, by `LoopWatch`. A question that was given up before it was begun is never carried out: an agent that asks again would else change a thing twice.
- Pictures are copied out of the memory of the GPU in the loop and reduced and packed on the thread of who asked: the png of 2560×1440 takes 0.15 s.
- `answer()` stands after `app.draw`: panels and text are in the picture then, and `pixel`, `pick` and `explain` are of the frame just drawn. A question after a change is taken a turn later, so it sees the change.
- `picture` from another place is a `SceneShot` of the engine: one list with light, shadows and mirrors of its own, beside the frames. From the eye of the window it is the picture of the window to the bit, and the frames after it are those of a run nobody asks. Under clouds alone a byte may differ by one: they compute a part of their next picture in each list, so one list more brings it a sixtieth of a second sooner (`SceneShotSuite`, `SceneShotOfDriftSuite`).
- The shaders of the views are made beside the frames at the first question that wants one.

## Texts
They are half of the module, for an agent has nothing else. A description says when to ask, what the answer means and what the tool cannot; an answer has units and names for the next question; an error says what is right: the paths there are, the names of settings, the range.
`instructions.txt` is `docs/faults.md` in 2.2 KB: change them together.

## Measured
`remote/Test/runMain me.kright.prostor.remote.RemoteBenchmark 2560 1440`; the numbers are in `README.md`, of a machine with a load of 25 on its processor. Not measured: the Steam Deck.
