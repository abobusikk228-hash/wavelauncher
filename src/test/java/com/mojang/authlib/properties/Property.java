package com.mojang.authlib.properties;

public record Property(String name, String value, String signature) {
    public Property(String name, String value) {
        this(name, value, null);
    }
}
