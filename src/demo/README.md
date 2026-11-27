# cyan_potion_demo
game demo for [cyan_potion](https://github.com/cyanpotion/cyan_potion) game engine 1.9.0 (rpg_module)

![image](demo.gif)

| WARNING:<br/> the picture sized 56.7MB |
| --- |

I assume everyone who get here is familiar with java, and has ability to use maven.

So simply build it and run com.xenoamess.cyan_potion.cyan_potion_demo.ForceEntrance.main, to start the demo.

Notice that I have only tested this (and the engine itself) on windows, so don't feel weird if it broke on other system.

It is tested on Win10-x64/Win10-x86 with AdoptOpenJDK12.

It should be able to run on some different environments, but I just have no plan to test it.

Notice that the rpg_module has been started for not long time, it is far from completed.

## Physics demo

The standalone native demo shows a ball falling through a sensor and resting on a solid floor. A flexible rope
swings from a pinned endpoint and collides with a fixed round peg.
From the repository root, build and launch it with PowerShell.

```powershell
.\mvnw.cmd -B -pl src/demo -am package org.apache.maven.plugins:maven-dependency-plugin:3.8.1:build-classpath '-Dmaven.javadoc.skip=true' '-Dmaven.source.skip=true' '-DincludeScope=runtime' '-Dmdep.outputFile=target/runtime-classpath.txt'
. ./scripts/runtime-classpath.ps1
$physicsDemoClasspath = Get-RuntimeClassPath -Module demo -LocalModules @('base', 'coordinate', 'rpg_module', 'engine-mcp')
java -cp $physicsDemoClasspath com.xenoamess.cyan_potion.demo.physics.PhysicsDemo
```

Space advances one tick, Enter advances 60 ticks and R resets the scene. The simulation clock advances only when
requested. Each tick lasts 1/60 second.

Use `src/demo/target/physics-automation-session.json` with the shared MCP server. Pass `SessionFile=path` at launch
to choose a different session file. The `engine_commands` discovery tool advertises these operations.

| Command | Arguments | Result |
| --- | --- | --- |
| `step` | `ticks` is an integer from 1 to 240 | Body and rope snapshots with the ordered rigid contact transitions from all ticks in the batch |
| `reset` | Empty object | Initial body and rope snapshots, tick zero and an empty contact list |

State includes `tick`, `stepSeconds`, `bodies`, `rope` and `contacts`. Body snapshots include their shape, center and velocity.
The rope has ordered `nodes` and a `peg`. Each node reports its center, velocity, radius and pinned state.
Contact records include `tick`, `type`, `firstId`, `secondId` and `sensor`. `engine_events` records both keyboard and
MCP commands and their results. `engine_screenshot` returns a PNG of the current native framebuffer.

For a native smoke check, screenshot the initial scene, step 25 ticks, screenshot the fallen ball, then step 95 more
ticks. The sensor begins at tick 42 and ends at tick 53. The floor contact begins at tick 62 and the ball rests at
approximately `y = 460` at tick 120. Capture the resting pose, inspect `engine_events`, then reset and check tick zero.
Compare the rope end across screenshots and check that the pinned node keeps its original coordinates.
`PhysicsDemoSessionTest` checks the same rules and command validation without starting GLFW.
