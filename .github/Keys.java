package wave.core;

import java.nio.file.*;
import java.util.Base64;

/** Ключи входа на диске зашифрованы самой Windows. Запускает keys.ps1: «check» один раз, «read» уже в другой программе. */
public final class Keys {
    private static final String SECRET = "SECRET-TOKEN-1";
    private static final Path FILE = Path.of(System.getProperty("wave.home"), "accounts.json");

    public static void main(String[] a) throws Exception {
        switch (a[0]) {
            // Так файл выглядел до 1.11
            case "check" -> {
                Files.createDirectories(FILE.getParent());
                Files.writeString(FILE, "[{\"type\":\"ely\",\"name\":\"Wave\",\"uuid\":\"ffc8fdc95824509e8a57c99b940fb996\",\"active\":true,\"accessToken\":\"" + SECRET
                        + "\",\"clientToken\":\"SECRET-CLIENT\",\"expires\":4000000000000}]");
                same();
                String text = Files.readString(FILE);
                is(!text.contains("SECRET") && text.contains("dpapi:"), "the keys are still readable:\n" + text);
            }
            case "read" -> {
                same();
                // Чужой или испорченный файл: просим войти заново, а не падаем
                String bad = "dpapi:" + Base64.getEncoder().encodeToString(new byte[200]);
                is(Vault.open(bad) == null && Vault.open("dpapi:?") == null, "garbage was opened");
            }
            // Java 21 и старше открыть их не умеет, но и не теряет
            case "old" -> {
                Account who = Account.active();
                is(who != null && who.accessToken == null, "an old Java opened the keys");
                Account.save();
                try {
                    who.refresh(new Job());
                    is(false, "no word about logging in again");
                } catch (java.io.IOException e) {
                    System.out.println(e.getMessage());
                }
            }
        }
        System.out.println(a[0] + ": fine, Java " + Runtime.version());
    }

    private static void same() {
        Account who = Account.active();
        is(who != null && SECRET.equals(who.accessToken) && "SECRET-CLIENT".equals(who.clientToken) && who.expires == 4_000_000_000_000L, "the keys are lost");
    }

    private static void is(boolean fine, String otherwise) {
        if (fine) return;
        System.out.println(otherwise);
        System.exit(1);
    }
}
