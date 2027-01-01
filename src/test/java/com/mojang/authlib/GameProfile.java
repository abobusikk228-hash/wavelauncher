package com.mojang.authlib;

import com.mojang.authlib.properties.Property;

import java.util.UUID;

/** Заменяет в проверках класс игры с тем же именем. textures это запись о скине от сервера или null. */
public record GameProfile(UUID id, String name, Property textures) {}
