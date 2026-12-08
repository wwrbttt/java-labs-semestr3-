package library;

// алгоритм сообщает прогресс, не зная ничего об элементах javafx
public interface WorkMonitor {
    void report(long done, long total);
    boolean shouldStop();

    WorkMonitor NONE = new WorkMonitor() {
        public void report(long done, long total) { }
        public boolean shouldStop() { return false; }
    };

    default void check() {
        if (shouldStop() || Thread.currentThread().isInterrupted()) throw new OperationCancelledException();
    }
}
