package wave.skins;

import java.lang.instrument.Instrumentation;

/**
 * Подключается к игре вместе с ней и подсказывает ей скины. Сервер без проверки лицензии присылает
 * игроков без скинов, и тогда игра рисует обычных. Этот код спрашивает скин по нику у лаунчера.
 */
public final class Agent {
    private Agent() {}

    /**
     * args через запятую: адрес службы лаунчера или «-», если чужие скины не нужны; номер своего игрока;
     * слово guest, если игрок без лицензии: с ним игра пустит его в мир друга.
     */
    public static void premain(String args, Instrumentation game) {
        String[] a = args.split(",");
        boolean skins = !a[0].equals("-");
        if (skins) Hook.start(a[0], a[1]);
        game.addTransformer(new Patch(skins, a.length > 2 && a[2].equals("guest")));
    }
}
