package library.experiments;

import java.util.TreeMap;
import library.Book;
import library.BookGenerator;
import library.BstStore;
import library.ResultArray;
import library.WorkMonitor;

// treemap разрешён только здесь: это эталон для сравнительного эксперимента
public class BenchmarkRunner {
    private static String[] names = {"Вставка", "Поиск", "Удаление", "Диапазон", "Последние K"};

    public static ExperimentResult run(int[] sizes, int repeats, WorkMonitor monitor) {
        if (repeats < 1) throw new IllegalArgumentException("Нужен хотя бы один повтор");
        monitor.check();
        StringBuilder csv = new StringBuilder("entries;store;operation;repeats;mean_ms;operations\n");
        StringBuilder text = new StringBuilder("Среднее время серии операций, миллисекунды.\n");
        text.append("Одинаковые книги и порядок вставки; перед замерами выполняется прогрев.\n\n");
        text.append(String.format("%8s  %-8s  %-14s  %12s  %10s%n", "Книг", "Хранилище", "Операция", "Время, мс", "Операций"));
        long done = 0, total = (long) sizes.length * repeats * 2;
        monitor.report(0, total);
        for (int size : sizes) {
            if (size < 1) throw new IllegalArgumentException("Размер набора должен быть положительным");
            Book[] books = new Book[size];
            for (int i = 0; i < size; i++) { monitor.check(); books[i] = BookGenerator.create(i); }
            int[] order = BookGenerator.shuffledOrder(size);
            // прогрев использует небольшой отдельный набор, который не входит в итог
            int warmSize = Math.min(2000, size);
            Book[] warm = new Book[warmSize];
            System.arraycopy(books, 0, warm, 0, warmSize);
            int[] warmOrder = BookGenerator.shuffledOrder(warmSize);
            measureOwn(warm, warmOrder, monitor); measureJava(warm, warmOrder, monitor);
            long[] own = new long[5], java = new long[5];
            for (int repeat = 0; repeat < repeats; repeat++) {
                long[] ownRun = measureOwn(books, order, monitor);
                monitor.report(++done, total);
                long[] javaRun = measureJava(books, order, monitor);
                monitor.report(++done, total);
                for (int i = 0; i < 5; i++) { own[i] += ownRun[i]; java[i] += javaRun[i]; }
            }
            for (int i = 0; i < 5; i++) {
                int operations = i < 3 ? size : Math.min(100, size);
                append(text, csv, size, "BST", names[i], repeats, own[i], operations);
                append(text, csv, size, "TreeMap", names[i], repeats, java[i], operations);
            }
        }
        text.append("\nBST не балансируется автоматически. TreeMap поддерживает балансировку.\n");
        text.append("Диапазон и последние K материализуют результаты в одинаковые временные массивы.\n");
        return new ExperimentResult(text.toString(), csv.toString());
    }

    private static void append(StringBuilder text, StringBuilder csv, int n, String store,
                               String operation, int repeats, long sum, int operations) {
        double milliseconds = sum / (double) repeats / 1_000_000;
        text.append(String.format("%8d  %-8s  %-14s  %12.3f  %10d%n", n, store, operation, milliseconds, operations));
        csv.append(n).append(';').append(store).append(';').append(operation).append(';')
            .append(repeats).append(';').append(String.format("%.3f", milliseconds)).append(';').append(operations).append('\n');
    }

    private static void checkRange(ResultArray<Book> result, Book[] books, int from, int to) {
        if (result.size() != to - from + 1) throw new IllegalStateException("Неверный размер диапазона");
        for (int i = 0; i < result.size(); i++) {
            if (result.get(i) != books[from + i]) throw new IllegalStateException("Неверная книга в диапазоне");
        }
    }

    private static void checkLast(ResultArray<Book> result, Book[] books) {
        if (result.size() != Math.min(100, books.length)) throw new IllegalStateException("Неверное число последних книг");
        for (int i = 0; i < result.size(); i++) {
            if (result.get(i) != books[books.length - 1 - i]) throw new IllegalStateException("Неверная последняя книга");
        }
    }

    private static long[] measureOwn(Book[] books, int[] order, WorkMonitor monitor) {
        BstStore<String, Book> tree = new BstStore<>();
        long[] time = new long[5];
        long start = System.nanoTime();
        for (int index : order) { monitor.check(); tree.add(books[index].getTitle(), books[index]); }
        time[0] = System.nanoTime() - start;
        if (tree.size() != books.length || !tree.validate()) throw new IllegalStateException("Ошибка собственного дерева");
        start = System.nanoTime();
        for (Book book : books) { monitor.check(); if (tree.find(book.getTitle()) != book) throw new IllegalStateException("Неверный поиск"); }
        time[1] = System.nanoTime() - start;
        int queries = Math.min(100, books.length);
        start = System.nanoTime();
        for (int q = 0; q < queries; q++) {
            monitor.check();
            int from = q * Math.max(1, books.length - 99) / queries;
            int to = Math.min(books.length - 1, from + 99);
            ResultArray<Book> result = tree.range(books[from].getTitle(), books[to].getTitle());
            checkRange(result, books, from, to);
        }
        time[3] = System.nanoTime() - start;
        start = System.nanoTime();
        for (int q = 0; q < queries; q++) {
            monitor.check();
            ResultArray<Book> result = tree.last(100);
            checkLast(result, books);
        }
        time[4] = System.nanoTime() - start;
        start = System.nanoTime();
        for (Book book : books) { monitor.check(); if (tree.removeKey(book.getTitle()) != 1) throw new IllegalStateException("Неверное удаление"); }
        time[2] = System.nanoTime() - start;
        if (tree.size() != 0 || !tree.validate()) throw new IllegalStateException("Дерево не очистилось");
        return time;
    }

    private static long[] measureJava(Book[] books, int[] order, WorkMonitor monitor) {
        TreeMap<String, Book> tree = new TreeMap<>();
        long[] time = new long[5];
        long start = System.nanoTime();
        for (int index : order) { monitor.check(); tree.put(books[index].getTitle(), books[index]); }
        time[0] = System.nanoTime() - start;
        if (tree.size() != books.length) throw new IllegalStateException("Ошибка эталонного дерева");
        start = System.nanoTime();
        for (Book book : books) { monitor.check(); if (tree.get(book.getTitle()) != book) throw new IllegalStateException("Неверный поиск эталона"); }
        time[1] = System.nanoTime() - start;
        int queries = Math.min(100, books.length);
        start = System.nanoTime();
        for (int q = 0; q < queries; q++) {
            monitor.check();
            int from = q * Math.max(1, books.length - 99) / queries;
            int to = Math.min(books.length - 1, from + 99);
            ResultArray<Book> result = new ResultArray<>();
            for (Book book : tree.subMap(books[from].getTitle(), true, books[to].getTitle(), true).values()) result.add(book);
            checkRange(result, books, from, to);
        }
        time[3] = System.nanoTime() - start;
        start = System.nanoTime();
        for (int q = 0; q < queries; q++) {
            monitor.check();
            ResultArray<Book> result = new ResultArray<>();
            for (Book book : tree.descendingMap().values()) { result.add(book); if (result.size() == 100) break; }
            checkLast(result, books);
        }
        time[4] = System.nanoTime() - start;
        start = System.nanoTime();
        for (Book book : books) { monitor.check(); if (tree.remove(book.getTitle()) != book) throw new IllegalStateException("Неверное удаление эталона"); }
        time[2] = System.nanoTime() - start;
        if (!tree.isEmpty()) throw new IllegalStateException("Эталон не очистился");
        return time;
    }
}
