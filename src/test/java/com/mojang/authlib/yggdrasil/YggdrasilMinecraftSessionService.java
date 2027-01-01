package com.mojang.authlib.yggdrasil;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;

import java.util.*;

/** Как в игре до 1.20.2. */
public class YggdrasilMinecraftSessionService {
    private static final long LONG = 1L << 40;
    private static final double DOUBLE = .1;

    public Map<MinecraftProfileTexture.Type, MinecraftProfileTexture> getTextures(GameProfile p, boolean secure) {
        if (p.textures() == null) return new HashMap<>();
        return Map.of(MinecraftProfileTexture.Type.SKIN, new MinecraftProfileTexture(p.textures().value(), secure ? null : Map.of("n", "" + LONG + DOUBLE)));
    }
}
