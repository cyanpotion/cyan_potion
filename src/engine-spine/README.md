# cyan_potion Spine 渲染

`engine-spine` 在 cyan_potion 自己的桌面窗口中渲染 Spine 4.2 骨骼动画。模块复用游戏线程的 GLFW/OpenGL 3.0+ 上下文，支持 JSON 和二进制骨骼导出。运行时处理插槽顺序、皮肤、网格和裁剪，游戏可以用同一份骨骼数据创建多个独立的播放实例。

## 构建

在仓库根目录启用 Maven 的 `spine` profile。要使用此模块，游戏 POM 依赖同版本的 `com.xenoamess.cyan_potion:engine-spine`。以 Spine 为必需依赖的游戏可以登记在根 POM 的同一个 profile 中，与引擎扩展一起构建。

```powershell
./mvnw.cmd -Pspine -pl src/engine-spine -am test '-Dtest=SpineDataTest,SpinePlaybackTest' '-Dsurefire.failIfNoSpecifiedTests=false'
```

模块使用 `spine-libgdx` 4.2.12，与 Spine 编辑器 4.2.x 导出的骨骼匹配。骨骼文件、`.atlas` 和图集引用的 PNG 页由游戏提供。应按各自的条款使用运行时和素材。参见 [Spine 运行时许可](https://esotericsoftware.com/spine-runtimes-license)和[编辑器与运行时的版本管理](https://esotericsoftware.com/spine-versioning)。

## 接入游戏

在原生组件里按游戏状态的生命周期创建并关闭 `SpineRenderer`。加载在游戏线程执行，动画推进放在更新路径，绘制放在组件的 `draw()`。

```java
SpineRenderer renderer = new SpineRenderer(window);
SpineAsset asset = renderer.load(skeletonPath, atlasPath, 1.0f, false);
SpinePlayback playback = asset.newPlayback();
playback.skeleton().setPosition(320, 160);
playback.play("idle", true);

// 每次更新
playback.update(deltaSeconds);

// 每次绘制
renderer.draw(asset, playback);

// 组件退出时，在关闭窗口之前
renderer.close();
```

Spine 的窗口逻辑坐标从左下角起算。可通过 `playback.skeleton()` 换肤和定位，通过 `playback.animationState()` 设置混合时间或附加动作轨道。替换附件用的独立图片可通过 `asset.loadRegion(path)` 加载，生命周期跟随该资产。

同一资产的多个实例可以用 `renderer.drawAll(asset, playbacks)` 一起绘制。列表按从底层到顶层的绘制顺序排列，每个实例可独立推进动画。同图集和混合模式的连续附件尽可能共用一次提交，返回值是实际的提交次数。列表里每个实例都必须来自该资产。

不同资产可以交错放在同一个 `List<SpineRenderer.Instance>` 中，调用 `renderer.drawAll(instances)` 共用一份 OpenGL 状态保护。用 `new SpineRenderer.Instance(asset, playback)` 配对后可逐帧复用。列表保留从底层到顶层的顺序，每个资产使用自己的 Alpha 约定。渲染器在绘制之前校验全部配对。

`load` 的最后一个参数描述图集像素。普通直通 Alpha 贴图传 `false`，已预乘 Alpha 的图集传 `true`。替换附件的贴图使用相同约定。Alpha 为零的像素仍可能保存 RGB，按预乘格式读取直通贴图时，这些颜色会在透明边缘显现。

## 验证

无窗口测试使用自制 JSON 和二进制骨骼验证版本检查、文件名、坐标缩放、动画时间和实例隔离。不兼容版本的诊断包含文件路径和版本号。原生验收通过游戏会话发现并切换动画，读回状态和事件，再用 `engine_screenshot` 检查完整角色、动作帧差异、换肤和透明边缘。白绮验收所用的本机骨骼、图集和模组贴图分别来自《开拓物语》安装和本地模组，通过路径加载。

在 Windows、JDK 21 和 OpenGL 4.6 上验证了两条路径。白绮使用 4.2.43 二进制骨骼和直通 Alpha，核对了正面、背面、跑步及附件替换。官方 Spineboy 使用 4.2.22 JSON 和预乘图集，核对了跑步、裁剪及绘制后 OpenGL 混合状态的恢复。
