package wave.skins;

import java.lang.instrument.Instrumentation;

/**
 * Подключается к игре вместе с ней и подсказывает ей скины. Сервер без проверки лицензии присылает
 * игроков без скинов, и тогда игра рисует обычных. Этот код спрашивает скин по нику у лаунчера.
 */
public final class Agent {
    private Agent() {}

    /** args: адрес службы лаунчера и через запятую номер своего игрока. */
    public static void premain(String args, Instrumentation game) {
        String[] a = args.split(",");
        Hook.start(a[0], a[1]);
        game.addTransformer(new Patch());
    }
}
