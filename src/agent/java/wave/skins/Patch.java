package wave.skins;

import java.io.*;
import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import java.util.*;

/**
 * Меняет в игре один класс: тот, что достаёт скины из профиля игрока. Его нужные методы получают
 * другое имя, а под прежним появляется новый: он зовёт старый и отдаёт ответ классу Hook.
 * Библиотека с этим классом называется authlib, её имена одинаковы во всех версиях и с любым загрузчиком модов.
 */
class Patch implements ClassFileTransformer {
    private static final String PROFILE = "(Lcom/mojang/authlib/GameProfile;", PROPERTY = "(Lcom/mojang/authlib/properties/Property;";
    static final String OLD = "wave$";
    /** Так отмечаем метод, который больше ничего не делает, а если должен что-то вернуть, возвращает null. */
    static final String NOTHING = "";
    private final boolean skins, guest;

    /** guest: игрок без лицензии. Перед входом игра отмечается на сайте Minecraft, ему там откажут, и она прервёт вход сама. */
    Patch(boolean skins, boolean guest) {
        this.skins = skins;
        this.guest = guest;
    }

    @Override public byte[] transform(ClassLoader loader, String name, Class<?> again, ProtectionDomain domain, byte[] code) {
        if (name == null || !name.startsWith("com/mojang/authlib/") || !name.endsWith("SessionService")) return null;
        try {
            return patch(code);
        } catch (Throwable t) {
            // Игра важнее скинов: без правки она просто работает как раньше
            Hook.failed(t);
            return null;
        }
    }

    /** Чем дополнить метод; null, если его не трогаем, и NOTHING, если он не должен ничего делать. */
    String hook(String name, String type) {
        // Кого пускать, всё равно решает тот, к кому заходят: сервер с проверкой лицензии по-прежнему откажет, а мир друга пустит
        if (guest && name.equals("joinServer") && type.endsWith(")V")) return NOTHING;
        if (!skins) return null;
        if (name.equals("getTextures") && type.equals(PROFILE + "Z)Ljava/util/Map;")) return "wave.skins.Hook$Textures";
        if (name.equals("getPackedTextures") && type.startsWith(PROFILE + ")L")) return "wave.skins.Hook$Packed";
        if (name.equals("unpackTextures") && type.startsWith(PROPERTY + ")L")) return "wave.skins.Hook$Unpacked";
        return null;
    }

    /** Новый класс или null, если менять в нём нечего. */
    byte[] patch(byte[] code) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(code));
        in.readInt();
        in.readInt();
        int count = in.readUnsignedShort();
        String[] texts = new String[count];
        int[] names = new int[count];
        for (int i = 1; i < count; i++) {
            int tag = in.readUnsignedByte();
            switch (tag) {
                case 1: texts[i] = in.readUTF(); break;
                case 7: names[i] = in.readUnsignedShort(); break;
                case 8: case 16: case 19: case 20: in.readUnsignedShort(); break;
                case 3: case 4: case 9: case 10: case 11: case 12: case 17: case 18: in.readInt(); break;
                case 15: in.readUnsignedByte(); in.readUnsignedShort(); break;
                case 5: case 6: in.readLong(); i++; break;
                default: throw new IOException("constant " + tag);
            }
        }
        int poolEnd = code.length - in.available();
        in.readUnsignedShort();
        String self = texts[names[in.readUnsignedShort()]];
        in.readUnsignedShort();
        in.skipBytes(2 * in.readUnsignedShort());
        members(in, code.length, new ArrayList<>());
        int methodsAt = code.length - in.available();
        List<int[]> methods = new ArrayList<>();
        members(in, code.length, methods);
        int methodsEnd = code.length - in.available();

        Pool pool = new Pool(count);
        byte[] changed = code.clone();
        ByteArrayOutputStream added = new ByteArrayOutputStream();
        int n = 0;
        for (int[] m : methods) {
            String name = texts[m[2]], type = texts[m[3]], hook = hook(name, type);
            // Только обычные методы с телом: не static, не abstract
            if (hook == null || (m[1] & 0x0408) != 0) continue;
            int other = pool.text(OLD + name);
            changed[m[0] + 2] = (byte) (other >> 8);
            changed[m[0] + 3] = (byte) other;
            if (hook.equals(NOTHING)) nothing(new DataOutputStream(added), pool, m, type);
            else wrapper(new DataOutputStream(added), pool, self, m, name, type, hook);
            n++;
        }
        if (n == 0) return null;
        if (pool.count > 65535) throw new IOException("constants");
        ByteArrayOutputStream out = new ByteArrayOutputStream(code.length + 1024);
        out.write(changed, 0, 8);
        out.write(pool.count >> 8);
        out.write(pool.count);
        out.write(changed, 10, poolEnd - 10);
        pool.bytes.writeTo(out);
        out.write(changed, poolEnd, methodsAt - poolEnd);
        int total = methods.size() + n;
        out.write(total >> 8);
        out.write(total);
        out.write(changed, methodsAt + 2, methodsEnd - methodsAt - 2);
        added.writeTo(out);
        out.write(changed, methodsEnd, changed.length - methodsEnd);
        return out.toByteArray();
    }

    /** Проходит поля или методы; в found кладёт место в файле, права, номер имени и номер типа каждого. */
    private static void members(DataInputStream in, int size, List<int[]> found) throws IOException {
        for (int i = in.readUnsignedShort(); i > 0; i--) {
            found.add(new int[]{size - in.available(), in.readUnsignedShort(), in.readUnsignedShort(), in.readUnsignedShort()});
            for (int a = in.readUnsignedShort(); a > 0; a--) {
                in.readUnsignedShort();
                in.skipBytes(in.readInt());
            }
        }
    }

    /** Метод из одного возврата: ничего или null. */
    private static void nothing(DataOutputStream out, Pool pool, int[] m, String type) throws IOException {
        int locals = 1;
        for (int i = 1; type.charAt(i) != ')'; i++, locals++) {
            if (type.charAt(i) == 'J' || type.charAt(i) == 'D') locals++;
            while (type.charAt(i) == '[') i++;
            if (type.charAt(i) == 'L') i = type.indexOf(';', i);
        }
        out.writeShort(m[1]);
        out.writeShort(m[2]);
        out.writeShort(m[3]);
        out.writeShort(1);
        out.writeShort(pool.text("Code"));
        boolean empty = type.endsWith(")V");
        out.writeInt(empty ? 13 : 14);
        out.writeShort(empty ? 0 : 1);
        out.writeShort(locals);
        out.writeInt(empty ? 1 : 2);
        if (!empty) out.write(0x01);
        out.write(empty ? 0xb1 : 0xb0);
        out.writeShort(0);
        out.writeShort(0);
    }

    private static void wrapper(DataOutputStream out, Pool pool, String self, int[] m, String name, String type, String hook) throws IOException {
        boolean flag = type.contains("Z)");
        String result = type.substring(type.indexOf(")L") + 2, type.length() - 1);
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        DataOutputStream c = new DataOutputStream(body);
        // Object answer = this.wave$name(a[, b]);
        c.write(0x2a);
        c.write(0x2b);
        if (flag) c.write(0x1c);
        c.write(0xb6);
        c.writeShort(pool.method(10, self, OLD + name, type));
        c.write(flag ? 0x4e : 0x4d);
        // Class.forName(hook, true, ClassLoader.getSystemClassLoader()).newInstance(): классы загрузчиков модов наш код сами не видят
        c.write(0x13);
        c.writeShort(pool.one(8, pool.text(hook)));
        c.write(0x04);
        c.write(0xb8);
        c.writeShort(pool.method(10, "java/lang/ClassLoader", "getSystemClassLoader", "()Ljava/lang/ClassLoader;"));
        c.write(0xb8);
        c.writeShort(pool.method(10, "java/lang/Class", "forName", "(Ljava/lang/String;ZLjava/lang/ClassLoader;)Ljava/lang/Class;"));
        c.write(0xb6);
        c.writeShort(pool.method(10, "java/lang/Class", "newInstance", "()Ljava/lang/Object;"));
        c.write(0xc0);
        c.writeShort(pool.type("java/util/function/BinaryOperator"));
        // return (Result) hook.apply(answer, a);
        c.write(flag ? 0x2d : 0x2c);
        c.write(0x2b);
        c.write(0xb9);
        c.writeShort(pool.method(11, "java/util/function/BinaryOperator", "apply", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"));
        c.write(3);
        c.write(0);
        c.write(0xc0);
        c.writeShort(pool.type(result));
        c.write(0xb0);

        out.writeShort(m[1]);
        out.writeShort(m[2]);
        out.writeShort(m[3]);
        out.writeShort(1);
        out.writeShort(pool.text("Code"));
        out.writeInt(12 + body.size());
        out.writeShort(3);
        out.writeShort(flag ? 4 : 3);
        out.writeInt(body.size());
        body.writeTo(out);
        out.writeShort(0);
        out.writeShort(0);
    }

    /** Новые постоянные в конец списка, который уже есть в классе. */
    private static final class Pool {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final DataOutputStream out = new DataOutputStream(bytes);
        private final Map<String, Integer> known = new HashMap<>();
        int count;

        Pool(int count) {
            this.count = count;
        }

        int text(String s) throws IOException {
            Integer old = known.get(s);
            if (old != null) return old;
            out.write(1);
            out.writeUTF(s);
            known.put(s, count);
            return count++;
        }

        int one(int tag, int a) throws IOException {
            out.write(tag);
            out.writeShort(a);
            return count++;
        }

        private int two(int tag, int a, int b) throws IOException {
            out.write(tag);
            out.writeShort(a);
            out.writeShort(b);
            return count++;
        }

        int type(String name) throws IOException {
            return one(7, text(name));
        }

        int method(int tag, String owner, String name, String type) throws IOException {
            return two(tag, type(owner), two(12, text(name), text(type)));
        }
    }
}
