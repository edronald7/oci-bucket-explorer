package io.github.edronald7.ocibe.core.tasks;

import io.github.edronald7.ocibe.core.i18n.I18n;
import io.github.edronald7.ocibe.core.oci.ObjectStorageService;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Tarea de la cola: opera objeto a objeto con N hilos, con pausa, cancelación, progreso y log de errores.
 * El estado vive en atómicos (sin JavaFX) y la UI lo consulta periódicamente.
 */
public abstract class BulkTask {

    public enum State { QUEUED, COUNTING, RUNNING, PAUSED, DONE, DONE_WITH_ERRORS, FAILED, CANCELLED }

    /** Origen seleccionado por el usuario: un objeto o una carpeta (prefijo). */
    public record Item(String key, boolean folder, long size) {
    }

    @FunctionalInterface
    protected interface ObjectOp {
        /** Devuelve true si se procesó, false si se omitió. */
        boolean apply(String key, long size, String md5) throws Exception;
    }

    private final String kind;
    private final String title;
    private final String subtitle;

    private volatile State state = State.QUEUED;
    private volatile boolean cancelled;
    private volatile boolean paused;
    private volatile String finishedAt;
    private volatile String failure;
    private volatile String phase;
    private volatile int threadsOverride;

    protected final AtomicLong totalObjects = new AtomicLong(-1);
    protected final AtomicLong totalBytes = new AtomicLong(-1);
    protected final AtomicLong doneObjects = new AtomicLong();
    protected final AtomicLong doneBytes = new AtomicLong();
    protected final AtomicLong skipped = new AtomicLong();
    protected final AtomicLong errors = new AtomicLong();
    private volatile long startedNanos;

    private final List<String> log = Collections.synchronizedList(new ArrayList<>());
    private final List<String> failedKeys = Collections.synchronizedList(new ArrayList<>());

    protected BulkTask(String kind, String title, String subtitle) {
        this.kind = kind;
        this.title = title;
        this.subtitle = subtitle;
    }

    // ------------------------------------------------------------ consulta

    public String kind() { return kind; }
    public String title() { return title; }
    public String subtitle() { return subtitle; }
    public State state() { return state; }
    public long totalObjects() { return totalObjects.get(); }
    public long totalBytes() { return totalBytes.get(); }
    public long doneObjects() { return doneObjects.get(); }
    public long doneBytes() { return doneBytes.get(); }
    public long skipped() { return skipped.get(); }
    public long errors() { return errors.get(); }
    public String finishedAt() { return finishedAt; }
    public String failure() { return failure; }
    /** Fase actual para tareas de varios pasos (null si no aplica). */
    public String phase() { return phase; }

    protected void setPhase(String p) {
        phase = p;
        log(p);
    }

    public List<String> logSnapshot() {
        synchronized (log) {
            return new ArrayList<>(log);
        }
    }

    public List<String> failedKeys() {
        synchronized (failedKeys) {
            return new ArrayList<>(failedKeys);
        }
    }

    public boolean isActive() {
        return state == State.QUEUED || state == State.COUNTING || state == State.RUNNING || state == State.PAUSED;
    }

    public boolean isRunning() {
        return state == State.COUNTING || state == State.RUNNING || state == State.PAUSED;
    }

    /** Bytes por segundo desde el inicio de la ejecución. */
    public long elapsedSeconds() {
        return startedNanos == 0 ? 0 : (System.nanoTime() - startedNanos) / 1_000_000_000L;
    }

    public double rate() {
        long el = System.nanoTime() - startedNanos;
        return startedNanos == 0 || el <= 0 ? 0 : doneBytes.get() / (el / 1e9);
    }

    /** Fracción completada (0..1) o -1 si aún no hay total. */
    public double progress() {
        long t = totalObjects.get();
        if (t <= 0) {
            return t == 0 ? 1 : -1;
        }
        return Math.min(1.0, (doneObjects.get() + skipped.get() + errors.get()) / (double) t);
    }

    /** Hilos propios para esta tarea (0 = el valor de Preferencias). */
    public void setThreads(int n) {
        threadsOverride = n;
    }

    public int threads(int defaultThreads) {
        return threadsOverride > 0 ? threadsOverride : defaultThreads;
    }

    /** Totales aproximados (p. ej. de GetBucket): la UI los muestra con "≈". */
    private volatile boolean approximateTotals;

    public boolean approximateTotals() {
        return approximateTotals;
    }

    public void presetApproximateTotals(long objects, long bytes) {
        presetTotals(objects, bytes);
        approximateTotals = true;
    }

    /** Fija los totales calculados en el diálogo para no volver a contar. */
    public void presetTotals(long objects, long bytes) {
        totalObjects.set(objects);
        totalBytes.set(bytes);
    }

    // ------------------------------------------------------------ control

    public void cancel() {
        cancelled = true;
        synchronized (this) {
            notifyAll();
        }
        if (state == State.QUEUED) {
            state = State.CANCELLED;
        }
    }

    public void pause() {
        if (state == State.RUNNING) {
            paused = true;
            state = State.PAUSED;
        }
    }

    public synchronized void resume() {
        if (state == State.PAUSED) {
            paused = false;
            state = State.RUNNING;
            notifyAll();
        }
    }

    public boolean isCancelled() {
        return cancelled;
    }

    protected synchronized void waitIfPaused() throws InterruptedException {
        while (paused && !cancelled) {
            wait(500);
        }
    }

    protected void log(String msg) {
        log.add(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")) + "  " + msg);
    }

    protected void fail(String key, Exception e) {
        errors.incrementAndGet();
        failedKeys.add(key);
        String m = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        log("ERROR " + key + " — " + (m.length() > 300 ? m.substring(0, 300) + "…" : m));
    }

    // ------------------------------------------------------------ ejecución

    /** Ejecutado por {@link TaskManager} en su hilo de cola. */
    final void execute(int defaultThreads) {
        int threads = threads(defaultThreads);
        if (cancelled) {
            state = State.CANCELLED;
            return;
        }
        try {
            if (totalObjects.get() < 0) {
                state = State.COUNTING;
                count();
            }
            if (cancelled) {
                state = State.CANCELLED;
                return;
            }
            state = State.RUNNING;
            startedNanos = System.nanoTime();
            log(I18n.t("Inicio · ") + title);
            run(threads);
            if (cancelled) {
                state = State.CANCELLED;
                log(I18n.t("Cancelada por el usuario"));
            } else {
                state = errors.get() > 0 ? State.DONE_WITH_ERRORS : State.DONE;
                log(I18n.t("Fin · ") + doneObjects.get() + I18n.t(" procesados, ") + skipped.get() + I18n.t(" omitidos, ") + errors.get() + I18n.t(" errores"));
            }
        } catch (Exception e) {
            failure = e.getMessage();
            log(I18n.t("FALLÓ: ") + e);
            state = cancelled ? State.CANCELLED : State.FAILED;
        } finally {
            finishedAt = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
        }
    }

    /** Calcula totalObjects y totalBytes. */
    protected abstract void count() throws Exception;

    protected abstract void run(int threads) throws Exception;

    /** Cuenta objetos y bytes de una lista de orígenes recorriendo los prefijos. */
    protected void countItems(ObjectStorageService os, String region, String bucket, List<Item> items) throws Exception {
        AtomicLong n = new AtomicLong();
        AtomicLong b = new AtomicLong();
        for (Item it : items) {
            if (it.folder()) {
                os.walk(region, bucket, it.key(), this::isCancelled, o -> {
                    n.incrementAndGet();
                    b.addAndGet(o.getSize() == null ? 0 : o.getSize());
                    return true;
                });
            } else {
                n.incrementAndGet();
                b.addAndGet(Math.max(0, it.size()));
            }
        }
        totalObjects.set(n.get());
        totalBytes.set(b.get());
    }

    /**
     * Aplica {@code op} a cada objeto de los orígenes con un pool acotado. Los prefijos se recorren en streaming
     * (página a página), así que no se cargan millones de claves en memoria.
     */
    protected void forEachObject(ObjectStorageService os, String region, String bucket, List<Item> items,
                                 int threads, ObjectOp op) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, threads), r -> {
            Thread t = new Thread(r, "ocibe-task");
            t.setDaemon(true);
            return t;
        });
        Semaphore inFlight = new Semaphore(threads * 4);
        try {
            for (Item it : items) {
                if (cancelled) {
                    break;
                }
                if (it.folder()) {
                    os.walk(region, bucket, it.key(), this::isCancelled, o -> {
                        submit(pool, inFlight, op, o.getName(), o.getSize() == null ? 0 : o.getSize(), o.getMd5());
                        return !cancelled;
                    });
                } else {
                    submit(pool, inFlight, op, it.key(), it.size(), null);
                }
            }
        } finally {
            pool.shutdown();
            while (!pool.awaitTermination(500, TimeUnit.MILLISECONDS)) {
                if (cancelled) {
                    pool.shutdownNow();
                }
            }
        }
    }

    private void submit(ExecutorService pool, Semaphore inFlight, ObjectOp op, String key, long size, String md5) throws InterruptedException {
        waitIfPaused();
        if (cancelled) {
            return;
        }
        inFlight.acquire();
        pool.execute(() -> {
            try {
                waitIfPaused();
                if (cancelled) {
                    return;
                }
                if (op.apply(key, size, md5)) {
                    doneObjects.incrementAndGet();
                    doneBytes.addAndGet(Math.max(0, size));
                } else {
                    skipped.incrementAndGet();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                fail(key, e);
            } finally {
                inFlight.release();
            }
        });
    }
}
