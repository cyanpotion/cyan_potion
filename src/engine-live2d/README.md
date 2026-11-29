# cyan_potion Live2D Cubism 渲染

应用依赖同版本的 `com.xenoamess.cyan_potion:engine-live2d`。运行时通过 JNA 加载本机的 Cubism Native 5 Core 动态库，项目仓库包含模型资源和引擎接入代码。Core 的获取及发布许可见 Live2D 官方资料。 [Cubism Native SDK](https://www.live2d.com/en/sdk/download/native/) · [SDK 发布许可](https://www.live2d.com/en/sdk/license/)

在拥有当前 OpenGL 3.3 上下文的游戏线程创建和关闭 `CubismRenderer`。它从 `model3.json` 相对路径读取 MOC3 和 PNG 图集，保留画布比例、ArtMesh 次序、裁剪和反向裁剪、混色、透明度以及正反面设置。支持 MOC3 版本 3.0 至 5.0 的 ArtMesh 渲染。输出使用预乘 Alpha，绘制到调用方的当前视口和帧缓冲。若需要独立的透明图层，可以把自己的 RGBA 帧缓冲清成透明后再绘制。

```java
try (var renderer = new CubismRenderer(coreLibraryPath, modelJsonPath)) {
    renderer.model().setParameter("ParamEyeLOpen", 0);
    renderer.drawFitted(0.94f);
}
```

`drawFitted` 等比适配视口。`draw(matrix)` 接收从 Cubism 模型坐标到裁剪空间的变换。每个实例拥有独立参数。`CubismAnimation.loadExpression(path)` 可应用 Add、Multiply、Overwrite 表情，`loadMotion(path)` 可采样动作中的 Parameter 与 PartOpacity 曲线。应用负责时钟、循环和混合。自动眨眼、呼吸、物理及宿主热键映射由应用层接入。 [Cubism Core API](https://cubism.live2d.com/sdk-doc/reference/NativeCoreAPIReference_en_r13.pdf)

Delta 的可运行场景和验收入口见[模型渲染示例](../demo/README.md#model-rendering-demo)。
