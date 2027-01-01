package wave.core;

import com.mojang.authlib.*;
import com.mojang.authlib.minecraft.*;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.services.MinecraftServicesSessionService;
import com.mojang.authlib.yggdrasil.YggdrasilMinecraftSessionService;

import java.util.*;

/** «Игра» для проверок: запускается отдельной программой с дополнением скинов и печатает, какие скины увидела. */
public final class Game {
    public static void main(String[] args) {
        for (String a : args) {
            String[] p = a.split(",");
            UUID id = p[0].equals("online") ? new UUID(0x4000L, 1) : new UUID(new java.math.BigInteger(p[0].substring(0, 16), 16).longValue(), new java.math.BigInteger(p[0].substring(16), 16).longValue());
            GameProfile who = new GameProfile(id, p[1], p.length > 2 ? new Property("textures", p[2], null) : null);
            var old = new YggdrasilMinecraftSessionService().getTextures(who, true).get(MinecraftProfileTexture.Type.SKIN);
            System.out.println("old " + p[1] + " " + (old == null ? "-" : old.url() + " " + old.metadata()));
            var now = new MinecraftServicesSessionService();
            Property packed = now.getPackedTextures(who);
            MinecraftProfileTextures t = packed == null ? MinecraftProfileTextures.EMPTY : now.unpackTextures(packed);
            System.out.println("new " + p[1] + " " + (t.skin() == null ? "-" : t.skin().url() + " " + t.skin().metadata() + " " + t.signatureState()));
        }
    }
}
