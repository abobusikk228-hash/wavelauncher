package wave.core;

import static wave.core.Lang.t;

import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

/** Долгая операция: что сейчас делается, сколько сделано и не попросили ли остановиться. */
public final class Job {
    public volatile String stage = "";
    /** Счёт идёт в байтах; total == 0 значит «сколько всего, неизвестно». */
    public final AtomicLong done = new AtomicLong();
    public final AtomicLong total = new AtomicLong();
    /** Кто решает, ставить ли подозрительные файлы; null, если спросить некого, и тогда они не ставятся. */
    public volatile Predicate<List<Guard.Report>> judge;
    private volatile boolean cancelled;

    public void stage(String text) {
        check();
        stage = text;
        done.set(0);
        total.set(0);
    }

    public void cancel() {
        cancelled = true;
    }

    public boolean isCancelled() {
        return cancelled;
    }

    public void check() {
        if (cancelled) throw new CancellationException(t("Отменено"));
    }
}
