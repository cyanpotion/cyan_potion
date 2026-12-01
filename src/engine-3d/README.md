# cyan_potion glTF 2.0 渲染

应用依赖同版本的 `com.xenoamess.cyan_potion:engine-3d`。在引擎的 OpenGL 3.3 游戏线程创建和关闭 `GltfRenderer`。它用 JglTF 读取默认场景、稀疏 accessor、内嵌或独立的纹理，并使用 LWJGL 绘制。GLB 与 glTF 都可直接加载。 [JglTF](https://github.com/javagl/JglTF) · [glTF 2.0 规范](https://registry.khronos.org/glTF/specs/2.0/glTF-2.0.html)

```java
try (var renderer = new GltfRenderer(glbPath)) {
    renderer.seek("handoff_arm_check", 1.0f);
    renderer.draw(viewProjection, worldTransform, cameraPosition);
}
```

坐标保留 glTF 的 Y 向上、右手系与米制单位。调用方负责视口、深度缓冲、相机和世界变换。每个实例拥有独立姿态。支持 STEP、LINEAR、CUBICSPLINE 动画采样，两组共八项蒙皮影响，以及蒙皮前的位置、法线和切线修形。`morphTargets()` 返回网格节点索引及各节点的修形数量，`setMorphWeight` 可在采样后修改单个权重。

材质支持 UV0、金属度／粗糙度、切线空间法线、遮蔽、自发光、顶点色、双面、透明模式和 `KHR_materials_unlit`，也读取可选 `KHR_materials_specular` 的常量因子。示例使用固定双方向光和环境补光，支持三角形图元。白绮的生产受光图、布料和姿态驱动规则属于源引擎，交接 GLB 以便携材质和内嵌动作播放。 [模型渲染示例](../demo/README.md#model-rendering-demo)

半透明图元按中心的投影深度从远到近绘制。投影深度相同时，绘制顺序沿用默认场景的加载顺序。
