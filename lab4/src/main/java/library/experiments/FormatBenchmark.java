package library.experiments;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import library.*;
import library.serialization.*;

public class FormatBenchmark {
    // сравнивает размер и время записи и чтения json и bin
    public static FormatComparison run(int count, int repeats, WorkMonitor monitor) throws IOException {
        if (count < 1 || count > LibraryData.MAX_BOOKS || repeats < 1) throw new IllegalArgumentException("Неверные параметры замера");
        monitor.check();
        // оба формата получают один и тот же набор книг
        LibraryData data = LibraryData.fromTree(BookGenerator.generate(count, monitor), monitor);
        FormatComparison result = new FormatComparison(); result.books = count; result.repeats = repeats;
        Path directory = Files.createTempDirectory("library-formats-");
        try {
            long done = 0, total = 2L * repeats * 2;
            // сначала измеряем json, затем bin
            for (int mode = 0; mode < 2; mode++) {
                Serializer<LibraryData> serializer = mode == 0 ? new JsonBookSerializer() : new BinaryBookSerializer();
                Path file = directory.resolve("books." + serializer.format());
                // первый запуск нужен для прогрева и не входит в среднее
                serializer.save(data, file); verify(data, serializer.load(file));
                long saveTime = 0, loadTime = 0;
                for (int repeat = 0; repeat < repeats; repeat++) {
                    monitor.check();
                    // разность показаний даёт время одной полной операции
                    long start = System.nanoTime();
                    serializer.save(data, file);
                    saveTime += System.nanoTime() - start;
                    monitor.report(++done, total); monitor.check();
                    start = System.nanoTime();
                    LibraryData restored = serializer.load(file);
                    loadTime += System.nanoTime() - start;
                    // проверку совпадения выполняем уже после остановки таймера
                    verify(data, restored);
                    monitor.report(++done, total);
                }
                result.bytes[mode] = Files.size(file);
                // получаем среднее за все повторы и переводим наносекунды в миллисекунды
                result.saveMs[mode] = saveTime / (double) repeats / 1_000_000;
                result.loadMs[mode] = loadTime / (double) repeats / 1_000_000;
                if (mode == 0) {
                    String text = Files.readString(file);
                    result.jsonPreview = text.substring(0, Math.min(1600, text.length()));
                } else {
                    byte[] bytes = Files.readAllBytes(file);
                    StringBuilder hex = new StringBuilder("AC ED 00 05 — заголовок ObjectOutputStream. Далее описание классов и данные.\n\n");
                    for (int i = 0; i < Math.min(128, bytes.length); i++) {
                        if (i % 16 == 0) hex.append(String.format("%04X  ", i));
                        hex.append(String.format("%02X ", bytes[i] & 255));
                        if (i % 16 == 15) hex.append('\n');
                    }
                    result.binaryPreview = hex.toString();
                }
            }
            monitor.check();
            return result;
        } finally {
            Files.deleteIfExists(directory.resolve("books.json"));
            Files.deleteIfExists(directory.resolve("books.bin"));
            Files.deleteIfExists(directory);
        }
    }

    // после загрузки сравниваем все поля, чтобы замер не скрывал потерю данных
    private static void verify(LibraryData expected, LibraryData actual) throws IOException {
        if (!Objects.equals(expected.schema_version, actual.schema_version) || expected.books.length != actual.books.length) {
            throw new IOException("После загрузки изменилось число книг или версия");
        }
        for (int i = 0; i < expected.books.length; i++) {
            BookData a = expected.books[i], b = actual.books[i];
            if (!Objects.equals(a.type, b.type) || !Objects.equals(a.isbn, b.isbn)
                    || !Objects.equals(a.title, b.title) || !Objects.equals(a.authors, b.authors)
                    || !Objects.equals(a.year, b.year) || !Objects.equals(a.genre, b.genre)
                    || !Objects.equals(a.onLoan, b.onLoan) || !Objects.equals(a.course, b.course)
                    || !Objects.equals(a.printRun, b.printRun) || !Objects.equals(a.subtitle, b.subtitle)
                    || !Objects.equals(a.rating, b.rating) || !Objects.equals(a.note, b.note)) {
                throw new IOException("После загрузки изменилась книга " + (i + 1));
            }
        }
    }
}
