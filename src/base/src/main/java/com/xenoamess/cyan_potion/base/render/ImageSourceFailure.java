package com.xenoamess.cyan_potion.base.render;

import java.io.IOException;

/** Exposes a transport failure hidden by an ImageIO format probe. */
interface ImageSourceFailure {
    IOException sourceFailure();
}
