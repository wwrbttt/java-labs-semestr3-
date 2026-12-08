package library.experiments;

import java.util.concurrent.CountDownLatch;
import library.Book;
import library.BookGenerator;
import library.BstStore;
import library.OperationCancelledException;
import library.WorkMonitor;

public class RaceRunner {
    static int actualCount(BstStore<?, ?> tree) { return tree.all().size(); }

    public static ExperimentResult run(int count, int workers, WorkMonitor monitor) {
        if (count < 1 || workers < 2 || workers > 16) throw new IllegalArgumentException("Нужны книги и от 2 до 16 потоков");
        monitor.check();
        Book[] books = new Book[count];
        for (int i = 0; i < count; i++) { monitor.check(); books[i] = BookGenerator.create(i); }
        int[] order = BookGenerator.shuffledOrder(count);
        StringBuilder csv = new StringBuilder("mode;expected;actual;valid;time_ms;threads;bookkeeping_counter\n");
        StringBuilder text = new StringBuilder("Запись " + count + " книг из " + workers + " потоков в отдельные деревья.\n");
        for (int mode = 0; mode < 2; mode++) {
            monitor.check();
            boolean protectedWrites = mode == 1;
            BstStore<String, Book> tree = new BstStore<>(protectedWrites);
            CountDownLatch start = new CountDownLatch(1);
            Thread[] threads = new Thread[workers];
            Throwable[] errors = new Throwable[workers];
            long beginning = System.nanoTime();
            for (int t = 0; t < workers; t++) {
                int worker = t;
                threads[t] = new Thread(() -> {
                    try {
                        start.await();
                        for (int i = worker; i < count; i += workers) {
                            monitor.check();
                            Book book = books[order[i]];
                            tree.add(book.getTitle(), book);
                        }
                    } catch (Throwable e) { errors[worker] = e; }
                });
                threads[t].start();
            }
            start.countDown();
            try {
                for (Thread thread : threads) thread.join();
            } catch (InterruptedException e) {
                // отменяем все потоки и дожидаемся их выхода перед завершением эксперимента
                for (Thread thread : threads) thread.interrupt();
                for (Thread thread : threads) {
                    try { thread.join(); } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
                }
                Thread.currentThread().interrupt();
                throw new OperationCancelledException();
            }
            monitor.check();
            for (Throwable error : errors) if (error != null) throw new IllegalStateException("Ошибка рабочего потока", error);
            double milliseconds = (System.nanoTime() - beginning) / 1_000_000.0;
            int actual = actualCount(tree);
            int counter = tree.size();
            boolean valid = tree.validate();
            text.append(protectedWrites ? "Защищённая: " : "Незащищённая: ")
                .append(actual).append(" из ").append(count).append(", структура корректна: ")
                .append(valid ? "да" : "нет").append(", счётчик: ").append(counter).append(String.format(", время %.3f мс%n", milliseconds));
            if (!protectedWrites && actual == count && counter != count) text.append("Все записи достижимы, но счётчик потерял обновления.\n");
            if (!protectedWrites && actual == count && valid) text.append("В этом запуске гонка не проявилась. Это не доказывает безопасность.\n");
            csv.append(protectedWrites ? "protected" : "unprotected").append(';').append(count).append(';')
                .append(actual).append(';').append(valid).append(';').append(String.format("%.3f", milliseconds)).append(';').append(workers).append(';').append(counter).append('\n');
            monitor.report(mode + 1, 2);
            if (protectedWrites && (actual != count || !valid)) throw new IllegalStateException("Защита не сохранила данные");
        }
        text.append("\nГонка: несколько потоков читают старое состояние и перезаписывают изменения друг друга.\n");
        text.append("Защита: synchronized разрешает только одному потоку выполнять вставку в данный момент.\n");
        return new ExperimentResult(text.toString(), csv.toString());
    }
}
