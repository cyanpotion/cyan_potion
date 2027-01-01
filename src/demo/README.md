# cyan_potion_demo
game demo for [cyan_potion](https://github.com/cyanpotion/cyan_potion) game engine (rpg_module)

![image](demo.gif)

| WARNING:<br/> the picture sized 56.7MB |
| --- |

## Build the demos

From the repository root in PowerShell, use the project Maven Wrapper to build the demo module and prepare its runtime classpath.

```powershell
$wrapper = if ($IsMacOS -or $IsLinux) { './mvnw' } else { '.\mvnw.cmd' }
& $wrapper -B -pl src/demo -am package '-Dmaven.javadoc.skip=true' '-Dmaven.source.skip=true'
. ./scripts/runtime-classpath.ps1
$demoClasspath = Get-RuntimeClassPath -Module demo -LocalModules @('i18n', 'base', 'coordinate', 'rpg_module', 'engine-mcp', 'engine-3d', 'engine-live2d')
$windowJvmOptions = @(Get-RuntimeWindowJvmOptions)
```

Run the examples below in the same PowerShell session. They use the Java executable from `JAVA_HOME` when set and fall back to `java` on `PATH`.

## RPG demo

Start the RPG demo in a native engine window.

```powershell
./scripts/run-rpg-demo.ps1
```

The launcher reads `settings/RpgModuleDemoSettings.json` by default. If the JSON file is absent it also accepts the old `.x8l` file. Pass `SettingFilePath=path` to choose an explicit file. Set `"debug": false` to disable debug event logging, F5 translation reloads and LWJGL diagnostics. Pass `Language=zh-CN` to try the Chinese pack. The legacy export helper writes `.legacy.json` and `.xml` beside the old X8L file.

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

## Model rendering demo

从仓库根目录运行。模型会在 cyan_potion 的 GLFW / OpenGL 原生窗口显示。白绮支持单独启动。要同时显示 Delta，从 Cubism SDK for Native 5-r.5 提取与系统及 JVM 架构匹配的 Core 动态库，再把路径传给 `CUBISM_CORE_LIBRARY` 或启动参数 `CubismCore=路径`。Delta 图集为 8192 × 8192，两个模型渲染模块要求 OpenGL 3.3。 [Cubism Native SDK](https://www.live2d.com/en/sdk/download/native/)

```powershell
$env:CUBISM_CORE_LIBRARY = 'F:/SDK/CubismSdkForNative-5-r.5/Core/dll/windows/x86_64/Live2DCubismCore.dll'
Invoke-RuntimeJava @windowJvmOptions -cp $demoClasspath com.xenoamess.cyan_potion.demo.ModelRenderingDemo
```

右侧白绮用 C 换装、V 切换正面／斜面／背面相机，空格在静置与 1 秒屈臂姿态之间切换。左侧 Delta 用 1 恢复默认态、2 闭眼、3 切换外套表情、4 跳到右手动作的 1 秒姿态。

MCP 默认会话文件为 `src/demo/target/model-rendering-automation-session.json`。可传入 `SessionFile=路径`。键盘和 MCP 共用同一姿态入口。

| 命令 | 参数 |
| --- | --- |
| `baiqi_pose` | `form` 为 `coat_on` 或 `coat_off`，`view` 为 `front`、`oblique` 或 `back`，`seconds` 为 0 到 2 |
| `delta_pose` | `pose` 为 `default`、`blink`、`coat` 或 `motion`，`seconds` 为 0 到右手动作的长度 2.967，仅 `motion` 采样动作时间 |

配置 Core 时，`engine_commands` 会公布 `delta_pose`。状态和成功事件可读回当前形态、相机、采样时间、模型统计和 Delta 参数。截图来自原生窗口的帧缓冲。冒烟测试默认检查白绮，设置 Core 后也检查 Delta。每个场景都会核对命令 schema、状态、事件和模型像素变化。

```powershell
$env:TEMP = $env:TMP = 'F:/cp-audit-tmp/model-rendering'
New-Item -ItemType Directory -Force $env:TEMP | Out-Null
node scripts/model-rendering-smoke.mjs --artifacts-dir $env:TEMP
```

引擎侧的加载、绘制和生命周期说明见 [Live2D 模块](../engine-live2d/README.md) 和 [3D 模块](../engine-3d/README.md)。模型文件和校验值见[示例资源](../../resources/model-demo/README.md)。

## Windows 原生发布验证

在交互桌面使用 JDK 25、Node.js 20+ 和支持 OpenGL 3.3 的驱动运行 `./scripts/verify-native-engine.ps1 -ArtifactsDir F:/cp-audit-tmp/native-validation`。脚本通过 Maven `test` 运行原生窗口、帧缓冲、模型和 OpenAL Soft 回环测试，再利用生成的类目录与运行时类路径清单，通过 MCP 操作 Z 轴示例、模型示例和《余烬堤》。原生截图和日志写入指定目录。设置 `CUBISM_CORE_LIBRARY` 可同时验证 Live2D。

GitHub Actions 的 `Windows native engine validation` 在主分支手动运行同一脚本，需要带 `cyan-potion-native` 标签、以交互桌面账号运行的 Windows x64 自托管 runner。

`NativeCanvasUpdateTest` 在实际 GLFW 窗口运行 1280×800 画布的静止、97×63 局部变化、两处远距变化和全屏变化负载。每种负载在预热后采样 120 帧，报告发生上传的帧数、传输字节数以及重绘、上传和呈现的 P50/P95。远距变化对照旧的包围矩形，其余负载对照整帧实现。核对半透明像素、透明清除、窗口缩放和 GL 裁剪，并用两个 4K 画布检查创建时的直接缓冲占用。

资源生命周期验证还覆盖临时纹理和 OpenAL Soft 缓冲的重复创建与释放、待加载和失败重试的注册保护、多次 Spine 图集和替换纹理释放。
