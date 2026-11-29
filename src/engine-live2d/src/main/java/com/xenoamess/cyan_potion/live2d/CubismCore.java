package com.xenoamess.cyan_potion.live2d;

import com.sun.jna.Library;
import com.sun.jna.Pointer;

/** Cubism Native Core C ABI used by the engine. */
public interface CubismCore extends Library {
    int csmGetMocVersion(Pointer bytes, int size);
    int csmGetLatestMocVersion();
    int csmHasMocConsistency(Pointer bytes, int size);
    Pointer csmReviveMocInPlace(Pointer bytes, int size);
    int csmGetSizeofModel(Pointer moc);
    Pointer csmInitializeModelInPlace(Pointer moc, Pointer bytes, int size);
    void csmReadCanvasInfo(Pointer model, float[] pixelSize, float[] origin, float[] pixelsPerUnit);
    void csmUpdateModel(Pointer model);
    void csmResetDrawableDynamicFlags(Pointer model);

    int csmGetParameterCount(Pointer model);
    Pointer csmGetParameterIds(Pointer model);
    Pointer csmGetParameterValues(Pointer model);
    Pointer csmGetParameterDefaultValues(Pointer model);
    Pointer csmGetParameterMinimumValues(Pointer model);
    Pointer csmGetParameterMaximumValues(Pointer model);
    int csmGetPartCount(Pointer model);
    Pointer csmGetPartIds(Pointer model);
    Pointer csmGetPartOpacities(Pointer model);

    int csmGetDrawableCount(Pointer model);
    Pointer csmGetRenderOrders(Pointer model);
    Pointer csmGetDrawableConstantFlags(Pointer model);
    Pointer csmGetDrawableDynamicFlags(Pointer model);
    Pointer csmGetDrawableOpacities(Pointer model);
    Pointer csmGetDrawableTextureIndices(Pointer model);
    Pointer csmGetDrawableVertexCounts(Pointer model);
    Pointer csmGetDrawableVertexPositions(Pointer model);
    Pointer csmGetDrawableVertexUvs(Pointer model);
    Pointer csmGetDrawableIndexCounts(Pointer model);
    Pointer csmGetDrawableIndices(Pointer model);
    Pointer csmGetDrawableMaskCounts(Pointer model);
    Pointer csmGetDrawableMasks(Pointer model);
    Pointer csmGetDrawableMultiplyColors(Pointer model);
    Pointer csmGetDrawableScreenColors(Pointer model);
}
