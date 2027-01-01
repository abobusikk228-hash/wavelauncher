package wave.ui;

import wave.core.*;

import java.nio.file.Path;

/** Что происходит со сборкой с момента запуска лаунчера. */
final class Session {
    Job job;
    /** Сейчас сохраняется или возвращается мир: закрывать лаунчер рано. */
    boolean copying;
    GameProcess game;
    /** Почему не запустилось или упало; null, если всё хорошо. */
    String problem;
    Path crashReport;
    /** Что журнал падения сказал о модах; null, если моды ни при чём. */
    ModCrash.Result mods;

    boolean running() {
        return game != null && game.alive();
    }
}
