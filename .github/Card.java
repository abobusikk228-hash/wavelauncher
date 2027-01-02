package wave.core;

import java.nio.file.*;

/** Запускает просьбу о видеокарте так же, как лаунчер перед игрой. Нужен card.ps1. */
public class Card {
    public static void main(String[] a) {
        switch (a[0]) {
            case "forget" -> Settings.get().strongCard(false);
            case "count" -> System.exit(10 + (int) Cards.count(a[1].equals("-") ? "" : a[1]));
            case "worth" -> System.exit(Cards.worth() ? 11 : 10);
            case "quiet" -> Cards.prefer(Path.of(a[1]));
            default -> {
                if (!Settings.get().strongCard) Settings.get().strongCard(true);
                Cards.prefer(Path.of(a[1]));
            }
        }
    }
}
