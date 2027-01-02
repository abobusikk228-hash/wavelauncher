package wave.skins;

import java.security.ProtectionDomain;

/**
 * Закрывает дыру Log4Shell: в журнале старых версий log4j строка ${jndi:…} из чата заставляла игру загрузить с чужого сервера
 * программу и запустить её. Mojang закрыла это настройкой журнала, но Forge для 1.12.2, 1.14.4, 1.16.5 и 1.17.1 ставит свою.
 * Поэтому такой поиск отключаем в самом log4j: с ним не справится никакая настройка.
 */
final class NoJndi extends Patch {
    private static final String LOOKUP = "org/apache/logging/log4j/core/lookup/JndiLookup";

    NoJndi() {
        super(false, false);
    }

    @Override public byte[] transform(ClassLoader loader, String name, Class<?> again, ProtectionDomain domain, byte[] code) {
        if (!LOOKUP.equals(name)) return null;
        try {
            return patch(code);
        } catch (Throwable t) {
            System.err.println("[Wavelauncher] log4j: " + t);
            // Без этого класса журнал просто не поймёт слово jndi
            return new byte[0];
        }
    }

    @Override String hook(String name, String type) {
        return name.equals("lookup") && type.endsWith(")Ljava/lang/String;") ? NOTHING : null;
    }
}
