package library;

import javafx.concurrent.Task;

// связываем независимый алгоритм с прогрессом и отменой задачи javafx
public abstract class BackgroundTask<T> extends Task<T> implements WorkMonitor {
    public void report(long done, long total) { updateProgress(done, total); }
    public boolean shouldStop() { return isCancelled(); }
}
