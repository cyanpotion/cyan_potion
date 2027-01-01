package com.xenoamess.cyan_potion.engine3d;

import de.javagl.jgltf.model.GltfModels;
import de.javagl.jgltf.model.NodeModel;
import de.javagl.jgltf.model.impl.DefaultMeshModel;
import de.javagl.jgltf.model.impl.DefaultNodeModel;
import de.javagl.jgltf.model.io.GltfAssetReader;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.IdentityHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class GltfPoseTest {
    @Test
    void loadsNodeMatrixAndRestoresNodeWeightsOverMeshDefaults() {
        var mesh = new DefaultMeshModel();
        mesh.setWeights(new double[]{0.25});
        var node = new DefaultNodeModel();
        node.addMeshModel(mesh);
        node.setMatrix(new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 1.5, -2, 0.75, 1});
        assertArrayEquals(new float[]{0.25f}, new GltfPose(node, null).weights());

        node.setWeights(new double[]{0.6});
        var pose = new GltfPose(node, null);
        pose.evaluate(1);
        assertPosition(pose, 1.5f, -2, 0.75f);
        pose.weights()[0] = 0;
        pose.reset();
        assertArrayEquals(new float[]{0.6f}, pose.weights());
    }

    @Test
    void samplesJointAnimationAndSparseMorphsInAStandaloneAsset() throws Exception {
        var fixture = getClass().getResource("/sparse-skinned-triangle.gltf");
        assertNotNull(fixture);
        var model = GltfModels.create(new GltfAssetReader().read(Path.of(fixture.toURI())));
        var primitive = model.getMeshModels().get(0).getMeshPrimitiveModels().get(0);
        assertTrue(primitive.getAttributes().containsKey("JOINTS_1"));
        assertTrue(primitive.getAttributes().containsKey("WEIGHTS_1"));
        var sparse = primitive.getTargets().get(0).get("POSITION");
        assertNull(sparse.getAccessorData());
        assertArrayEquals(new float[]{0, 0, 0, 0.25f, 0.5f, -0.125f, 0, 0, 0}, GltfAccess.floats(sparse));

        var poses = new IdentityHashMap<NodeModel, GltfPose>();
        var child = pose(model.getNodeModels().get(1), poses);
        var clip = GltfPose.Clip.read(model.getAnimationModels().get(0), poses);
        assertEquals(2, clip.duration(), 1e-5);
        clip.sample(0);
        child.evaluate(1);
        assertPosition(child, 1, 2, 3);
        clip.sample(0.5f);
        child.evaluate(2);
        assertPosition(child, 1.5f, 3, 4.5f);
        clip.sample(2);
        child.evaluate(3);
        assertPosition(child, 1, 2, 3);
    }

    @Test
    void samplesHandoffJointsAndMaterializesSparseMorphsWithoutOpenGl() throws Exception {
        Path path = Path.of("../../resources/model-demo/BaiQi/BaiQi_611_coat_on.glb");
        assumeTrue(Files.isRegularFile(path), "The character handoff is available in the game repository");
        var model = GltfModels.create(new GltfAssetReader().read(path));
        var primitives = model.getMeshModels().get(0).getMeshPrimitiveModels();
        assertEquals(26, primitives.size());
        assertTrue(primitives.stream().allMatch(primitive -> primitive.getAttributes().containsKey("WEIGHTS_1")));
        var delta = primitives.stream().flatMap(primitive -> primitive.getTargets().stream())
                .map(target -> target.get("POSITION"))
                .filter(accessor -> accessor != null && accessor.getAccessorData() == null)
                .filter(accessor -> {
                    for (float value : GltfAccess.floats(accessor)) {
                        if (value != 0) {
                            return true;
                        }
                    }
                    return false;
                }).findFirst();
        assertTrue(delta.isPresent(), "Sparse accessor must contain its substituted deltas");

        var poses = new IdentityHashMap<NodeModel, GltfPose>();
        for (var node : model.getNodeModels()) {
            pose(node, poses);
        }
        var handNode = model.getNodeModels().stream().filter(node -> "BaiQi_J_Bip_R_Hand".equals(node.getName()))
                .findFirst().orElseThrow();
        var hand = poses.get(handNode);
        var clip = GltfPose.Clip.read(model.getAnimationModels().get(0), poses);
        assertEquals(2, clip.duration(), 1e-5);
        clip.sample(0);
        hand.evaluate(1);
        assertPosition(hand, -0.541516f, 1.262464f, 0.013510f);
        clip.sample(1);
        hand.evaluate(2);
        assertPosition(hand, -0.526003f, 1.387683f, 0.000703f);
        clip.sample(2);
        hand.evaluate(3);
        assertPosition(hand, -0.541516f, 1.262464f, 0.013510f);
    }

    private static void assertPosition(GltfPose pose, float x, float y, float z) {
        var position = pose.global.getTranslation(new Vector3f());
        assertEquals(x, position.x, 0.001);
        assertEquals(y, position.y, 0.001);
        assertEquals(z, position.z, 0.001);
    }

    private static GltfPose pose(NodeModel node, Map<NodeModel, GltfPose> poses) {
        var existing = poses.get(node);
        if (existing != null) {
            return existing;
        }
        var result = new GltfPose(node, node.getParent() == null ? null : pose(node.getParent(), poses));
        poses.put(node, result);
        return result;
    }
}
