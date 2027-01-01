package wave.core;

import java.io.*;
import java.nio.charset.StandardCharsets;

/** Пакеты Minecraft, какими они ходят до входа в игру: длина, потом номер и содержимое. С 1.7.2 они не менялись. */
final class Packet {
    private Packet() {}

    static int number(InputStream in) throws IOException {
        int r = 0;
        for (int i = 0; i < 5; i++) {
            int b = in.read();
            if (b < 0) throw new EOFException();
            r |= (b & 127) << 7 * i;
            if (b < 128) return r;
        }
        throw new IOException("varint");
    }

    static void number(OutputStream out, int v) throws IOException {
        for (; (v & ~127) != 0; v >>>= 7) out.write(v & 127 | 128);
        out.write(v);
    }

    static String text(InputStream in, int max) throws IOException {
        int n = number(in);
        if (n < 0 || n > max) throw new IOException("text " + n);
        byte[] b = in.readNBytes(n);
        if (b.length < n) throw new EOFException();
        return new String(b, StandardCharsets.UTF_8);
    }

    static void text(OutputStream out, String s) throws IOException {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        number(out, b.length);
        out.write(b);
    }

    /** Один пакет без длины, от номера до конца. */
    static byte[] read(InputStream in, int max) throws IOException {
        int n = number(in);
        if (n < 1 || n > max) throw new IOException("packet " + n);
        byte[] b = in.readNBytes(n);
        if (b.length < n) throw new EOFException();
        return b;
    }

    /** Отправляет пакет, который уже собран вместе с номером. */
    static void write(OutputStream out, byte[] packet) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(packet.length + 5);
        number(b, packet.length);
        b.write(packet);
        out.write(b.toByteArray());
        out.flush();
    }

    /** Пакет номер 0 с одной строкой: так выглядят и рассказ сервера о себе, и отказ пустить. */
    static byte[] words(String json) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(0);
        text(b, json);
        return b.toByteArray();
    }

    /** С него начинается любое соединение. next: 1 значит «расскажи о себе», остальное «пусти играть». */
    record Hello(int protocol, String host, int port, int next) {
        static Hello of(byte[] packet) throws IOException {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(packet));
            if (number(in) != 0) throw new IOException("hello");
            return new Hello(number(in), text(in, 1024), in.readUnsignedShort(), number(in));
        }

        byte[] packet() throws IOException {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            b.write(0);
            number(b, protocol);
            text(b, host);
            b.write(port >> 8);
            b.write(port);
            number(b, next);
            return b.toByteArray();
        }
    }
}
