package net.minecraftforge.fml.common;

import java.lang.annotation.*;

/** Копия аннотации старого Forge: лаунчер читает её прямо из class-файлов. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface Mod {
    String modid();

    String name() default "";

    String version() default "";

    String dependencies() default "";

    String acceptedMinecraftVersions() default "";
}
