# cyan_potion_demo
game demo for [cyan_potion](https://github.com/cyanpotion/cyan_potion) game engine 1.9.0 (rpg_module)

![image](demo.gif)

| WARNING:<br/> the picture sized 56.7MB |
| --- |

## Build the demos

From the repository root in PowerShell, use the project Maven Wrapper to build the demo module and prepare its runtime classpath.

```powershell
$wrapper = if ($IsMacOS -or $IsLinux) { './mvnw' } else { '.\mvnw.cmd' }
& $wrapper -B -pl src/demo -am package org.apache.maven.plugins:maven-dependency-plugin:3.8.1:build-classpath '-Dmaven.javadoc.skip=true' '-Dmaven.source.skip=true' '-DincludeScope=runtime' '-Dmdep.outputFile=target/runtime-classpath.txt'
. ./scripts/runtime-classpath.ps1
$demoClasspath = Get-RuntimeClassPath -Module demo -LocalModules @('base', 'coordinate', 'rpg_module', 'engine-mcp')
$windowJvmOptions = @(Get-RuntimeWindowJvmOptions)
```

Run the examples below in the same PowerShell session. They use the Java executable from `JAVA_HOME` when set and fall back to `java` on `PATH`.

## RPG demo

Start the RPG demo in a native engine window.

```powershell
./scripts/run-rpg-demo.ps1
```

The launcher defaults to `settings/RpgModuleDemoSettings.x8l`. To use another settings file, pass `SettingFilePath=path` as one argument. The chosen file controls Steam initialization and the engine's debug setting. Set `<debug=0>>` to disable debug event logging and LWJGL diagnostics.

On Windows, `src\demo\Test.bat` launches the built RPG demo using `JAVA_HOME` or Java on `PATH`. It starts from the repository root, so relative settings and resource paths resolve there even when you invoke the batch file from another directory.

## Physics demo

The standalone native demo shows a ball falling through a sensor and resting on a solid floor. A flexible rope
swings from a pinned endpoint and collides with a fixed round peg.

```powershell
Invoke-RuntimeJava @windowJvmOptions -cp $demoClasspath com.xenoamess.cyan_potion.demo.physics.PhysicsDemo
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

## Session destinations

The native demos with MCP check `SessionFile` before starting the engine. Choose a file path and let the bridge create missing parent directories when it publishes the session. A directory target, a parent path blocked by an existing file, and the reserved lock filename are rejected at startup.

## Z-axis example

Start the example in a native engine window after building the demos.

```powershell
Invoke-RuntimeJava @windowJvmOptions -cp $demoClasspath com.xenoamess.cyan_potion.demo.ZAxisExample
```

The four colored panels have Z values of 0, 10, 20, and 1000. Click a panel to see the Z value of the top layer at that point.

The example publishes `src/demo/target/z-axis-automation-session.json`. Pass `SessionFile=path` as one argument to change it. MCP exposes `ui_click` with integer `x` and `y` coordinates in the logical viewport. `engine_status` reports `lastClickedZ`, which starts as `null`. `engine_screenshot` captures the rendered layers. Run `node scripts/z-axis-smoke.mjs` without options to check the native window and public MCP command.

`ui_click` returns an error while the physical left mouse button is held. The physical gesture continues until the user releases the button.
`engine_events` reports physical left presses that hit a panel as `ui_click` events, with integer logical coordinates and the resulting selection.

## Font library gallery

Open the bundled Chinese font specimens in a native engine window after building the demos.

```powershell
Invoke-RuntimeJava @windowJvmOptions -cp $demoClasspath com.xenoamess.cyan_potion.demo.FontLibraryDemo
```

Page Up and Page Down change the selection. Each page compares up to four independently loaded fonts at two text sizes. The demo publishes `src/demo/target/font-library-automation-session.json` by default. The MCP command `font_page` takes an integer `page` starting at 1. Discovery advertises the last page. Status and successful events include the displayed font IDs, and screenshots come from the native framebuffer. [Font catalog](../../resources/www/fonts/catalog.json)

```powershell
node scripts/font-library-smoke.mjs --artifacts F:/cp-audit-tmp/chinese-font-library
```
