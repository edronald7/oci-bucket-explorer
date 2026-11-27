package io.github.edronald7.ocibe.core.tasks;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.IntSupplier;

/**
 * Cola de tareas: se ejecutan de una en una (cada una con su propio pool de hilos) para no saturar la API.
 */
public final class TaskManager {

    private final List<BulkTask> tasks = new CopyOnWriteArrayList<>();
    private final List<Consumer<BulkTask>> listeners = new CopyOnWriteArrayList<>();
    private final IntSupplier threads;
    private final ExecutorService queue = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ocibe-queue");
        t.setDaemon(true);
        return t;
    });

    public TaskManager(IntSupplier threads) {
        this.threads = threads;
    }

    public void submit(BulkTask task) {
        tasks.add(task);
        listeners.forEach(l -> l.accept(task));
        queue.execute(() -> task.execute(threads.getAsInt()));
    }

    /** Se invoca (desde el hilo que llama a submit) cada vez que se encola una tarea. */
    public void onSubmit(Consumer<BulkTask> listener) {
        listeners.add(listener);
    }

    public List<BulkTask> tasks() {
        return List.copyOf(tasks);
    }

    public long activeCount() {
        return tasks.stream().filter(BulkTask::isActive).count();
    }

    public BulkTask current() {
        return tasks.stream().filter(BulkTask::isRunning).findFirst().orElse(null);
    }

    public void clearFinished() {
        tasks.removeIf(t -> !t.isActive());
    }

    public void remove(BulkTask t) {
        t.cancel();
        tasks.remove(t);
    }

    public void cancelAll() {
        tasks.forEach(BulkTask::cancel);
    }

    public void shutdown() {
        cancelAll();
        queue.shutdownNow();
    }
}
