package com.mojang.authlib.minecraft;

import java.util.Map;

public record MinecraftProfileTexture(String url, Map<String, String> metadata) {
    public enum Type { SKIN, CAPE, ELYTRA }
}
