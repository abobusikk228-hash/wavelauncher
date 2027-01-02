package wave.core;

import java.lang.invoke.MethodHandle;
import java.lang.reflect.Array;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;

/**
 * Запирает ключи входа средствами Windows (DPAPI), как это делают браузеры: открыть их может только тот же пользователь
 * на том же компьютере, а украденный файл бесполезен. Нужна Java 22 или новее, у Wavelauncher.exe она своя.
 * Сам лаунчер собирается для Java 17, поэтому новые классы вызываются по именам.
 */
final class Vault {
    private static final String MARK = "dpapi:";
    private static final boolean ABLE = Os.CURRENT == Os.WINDOWS && Os.ARCH.equals("x64") && Runtime.version().feature() >= 22;

    private Vault() {}

    static boolean able() {
        return ABLE;
    }

    /** Запертый текст; null, если запереть нечем. */
    static String seal(String text) {
        byte[] r = crypt("CryptProtectData", text.getBytes(StandardCharsets.UTF_8));
        return r == null ? null : MARK + Base64.getEncoder().encodeToString(r);
    }

    /** Прежний текст; null, если он заперт не здесь. */
    static String open(String sealed) {
        if (!sealed.startsWith(MARK)) return null;
        try {
            byte[] r = crypt("CryptUnprotectData", Base64.getDecoder().decode(sealed.substring(MARK.length())));
            return r == null ? null : new String(r, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static byte[] crypt(String name, byte[] data) {
        if (!ABLE) return null;
        try {
            return new Call().run(name, data);
        } catch (Throwable t) {
            System.err.println("DPAPI: " + t);
            return null;
        }
    }

    /** Один вызов Windows. Обе функции принимают и отдают пару «длина, адрес». */
    private static final class Call {
        private final Class<?> segment = of("MemorySegment"), arena = of("Arena"), layout = of("MemoryLayout"), lookup = of("SymbolLookup"),
                linker = of("Linker"), option = of("Linker$Option"), descriptor = of("FunctionDescriptor");
        private final Object address = of("ValueLayout").getField("ADDRESS").get(null), number = of("ValueLayout").getField("JAVA_INT").get(null);
        private final Object nothing = segment.getField("NULL").get(null);
        private Object room;

        Call() throws ReflectiveOperationException {}

        private static Class<?> of(String name) throws ClassNotFoundException {
            return Class.forName("java.lang.foreign." + name);
        }

        byte[] run(String name, byte[] data) throws Throwable {
            try (AutoCloseable a = (AutoCloseable) arena.getMethod("ofConfined").invoke(null)) {
                room = a;
                Object from = memory(Math.max(1, data.length)), in = memory(16), out = memory(16);
                bytes(from).put(data);
                bytes(in).putInt(0, data.length).putLong(8, (long) segment.getMethod("address").invoke(from));
                // 1: не показывать окон
                Object ok = function("crypt32.dll", name, number, address, address, address, address, address, number, address)
                        .invokeWithArguments(in, nothing, nothing, nothing, nothing, 1, out);
                if ((int) ok == 0) return null;
                Object made = segment.getMethod("ofAddress", long.class).invoke(null, bytes(out).getLong(8));
                try {
                    byte[] r = new byte[bytes(out).getInt(0)];
                    bytes(segment.getMethod("reinterpret", long.class).invoke(made, (long) r.length)).get(r);
                    return r;
                } finally {
                    function("kernel32.dll", "LocalFree", address, address).invokeWithArguments(made);
                }
            }
        }

        private Object memory(long size) throws ReflectiveOperationException {
            return arena.getMethod("allocate", long.class, long.class).invoke(room, size, 8L);
        }

        private ByteBuffer bytes(Object memory) throws ReflectiveOperationException {
            return ((ByteBuffer) segment.getMethod("asByteBuffer").invoke(memory)).order(ByteOrder.LITTLE_ENDIAN);
        }

        private MethodHandle function(String library, String name, Object result, Object... takes) throws ReflectiveOperationException {
            Object found = lookup.getMethod("libraryLookup", Path.class, arena).invoke(null, Os.system(library), room);
            Object at = ((Optional<?>) lookup.getMethod("find", String.class).invoke(found, name)).orElseThrow();
            Object types = Array.newInstance(layout, takes.length);
            for (int i = 0; i < takes.length; i++) Array.set(types, i, takes[i]);
            Object type = descriptor.getMethod("of", layout, types.getClass()).invoke(null, result, types), none = Array.newInstance(option, 0);
            return (MethodHandle) linker.getMethod("downcallHandle", segment, descriptor, none.getClass()).invoke(linker.getMethod("nativeLinker").invoke(null), at, type, none);
        }
    }
}
