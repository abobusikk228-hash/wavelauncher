package com.mojang.authlib.services;

import com.mojang.authlib.*;
import com.mojang.authlib.minecraft.*;
import com.mojang.authlib.properties.Property;

/** Как в игре с 1.20.2. */
public class MinecraftServicesSessionService {
    public Property getPackedTextures(GameProfile p) {
        return p.textures();
    }

    public MinecraftProfileTextures unpackTextures(Property p) {
        return p.value().startsWith("http") ? new MinecraftProfileTextures(new MinecraftProfileTexture(p.value(), null), null, null, SignatureState.SIGNED) : MinecraftProfileTextures.EMPTY;
    }
}
