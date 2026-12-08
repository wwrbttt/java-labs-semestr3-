package library.server;

import java.nio.file.*;
import java.util.HashSet;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import library.*;
import library.api.*;
import library.experiments.*;
import library.serialization.*;
import org.springframework.stereotype.Service;

// окно и rest-контроллер обращаются к одному сервису и одному дереву
@Service
public class BookService implements LibraryAccess {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(BookService.class);
    private final LibraryStore store;
    private final Object lock = new Object();
    private long revision;
    private final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();
    public static final int MAX_BODY = 32 * 1024 * 1024;

    public BookService(LibraryStore store) { this.store = store; }

    // фильтрация меняет только строки ответа, снимок показывает настоящее дерево
    @Override public LibraryView view(BookFilter filter) throws Exception {
        BookFilter f = filter == null ? new BookFilter() : filter;
        validateFilter(f);
        synchronized (lock) {
            ResultArray<Book> found = new ResultArray<>();
            ResultArray<Book> all = store.tree.all();
            for (int i = 0; i < all.size(); i++) if (matches(all.get(i), f)) found.add(all.get(i));
            return snapshot(found);
        }
    }

    // точный поиск использует операцию дерева и сохраняет подсветку посещённых узлов
    @Override public LibraryView search(String title) {
        required(title, "название");
        synchronized (lock) { return snapshot(store.tree.findAll(title)); }
    }

    // диапазон включает обе границы и проверяется до обращения к дереву
    @Override public LibraryView range(String from, String to) {
        required(from, "начало диапазона"); required(to, "конец диапазона");
        if (from.compareTo(to) > 0) bad("Начало диапазона должно быть не больше конца");
        synchronized (lock) { return snapshot(store.tree.range(from, to)); }
    }

    @Override public LibraryView last(int count) {
        if (count < 0 || count > LibraryData.MAX_BOOKS) bad("K должно быть от 0 до " + LibraryData.MAX_BOOKS);
        synchronized (lock) { return snapshot(store.tree.last(count)); }
    }

    // isbn уникален, хотя несколько книг могут иметь одно название в дереве
    @Override public BookData one(String isbn) {
        validateId(isbn);
        synchronized (lock) { return BookData.fromBook(find(isbn)); }
    }

    @Override public BookData create(BookData data) throws Exception {
        Book book = checked(data);
        synchronized (lock) {
            if (lookup(book.getIsbn()) != null) throw new ApiException(409, "DUPLICATE_ISBN", "Книга с таким ISBN уже существует");
            // антикварные книги могут появиться только при импорте файла
            if (!(book instanceof Editable)) throw new ApiException(422, "READ_ONLY_CREATION", "Антикварную книгу можно добавить только из файла");
            if (store.tree.size() >= LibraryData.MAX_BOOKS) bad("Библиотека достигла предельного размера");
            store.tree.add(book.getTitle(), book); revision++;
        }
        changed();
        return BookData.fromBook(book);
    }

    // проверка права и замена выполняются под одной блокировкой
    @Override public BookData update(String isbn, BookData data) throws Exception {
        validateId(isbn);
        Book book;
        synchronized (lock) {
            Book old = find(isbn);
            if (!(old instanceof Editable)) throw new ApiException(422, "READ_ONLY", "Антикварную книгу нельзя изменять");
            book = checked(data);
            if (!isbn.equals(book.getIsbn())) bad("ISBN нельзя менять при обновлении");
            // форма редактирования сохраняет исходный тип, api следует тому же правилу
            if (!BookData.fromBook(old).type.equals(data.type)) {
                throw new ApiException(400, "TYPE_CHANGE", "Тип существующей книги нельзя менять");
            }
            store.tree.replace(old.getTitle(), old, book.getTitle(), book); revision++;
        }
        changed();
        return BookData.fromBook(book);
    }

    @Override public void delete(String isbn) {
        validateId(isbn);
        synchronized (lock) {
            Book old = find(isbn); store.tree.remove(old.getTitle(), old); revision++;
        }
        changed();
    }

    // предварительное чтение сообщает версию и предупреждения, не меняя библиотеку
    @Override public ImportInfo preview(String format, byte[] bytes) throws Exception {
        Parsed parsed = parse(format, bytes);
        return parsed.info;
    }

    // сначала строим и проверяем отдельное дерево, затем атомарно публикуем его
    @Override public ImportInfo importFile(String format, byte[] bytes, boolean migrate) throws Exception {
        Parsed parsed = parse(format, bytes);
        if (parsed.data.schema_version < LibraryData.VERSION && !migrate) {
            throw new ApiException(409, "MIGRATION_REQUIRED", "Файл версии " + parsed.data.schema_version + ". Требуется согласие на миграцию до " + LibraryData.VERSION);
        }
        BstStore<String, Book> tree = parsed.data.toTree(WorkMonitor.NONE);
        synchronized (lock) { store.tree = tree; revision++; }
        changed();
        return parsed.info;
    }

    // версии относятся к json и bin; csv всегда записывает текущие поля модели
    @Override public byte[] exportFile(String format, int version) throws Exception {
        checkFormat(format);
        if (version < 1 || version > LibraryData.VERSION) bad("Версия экспорта должна быть от 1 до " + LibraryData.VERSION);
        LibraryData data;
        synchronized (lock) { data = LibraryData.fromTree(store.tree, WorkMonitor.NONE); }
        Path file = Files.createTempFile("library-export-", "." + format);
        try {
            if (format.equals("csv")) {
                // csv хранит одну книгу в одной строке, поэтому предупреждаем до записи
                for (BookData book : data.books) {
                    String[] fields = {book.type, book.isbn, book.title, book.authors, book.genre, book.subtitle, book.note};
                    for (String field : fields) {
                        if (field.contains("\n") || field.contains("\r")) {
                            throw new ApiException(400, "CSV_MULTILINE_NOT_SUPPORTED", "CSV не поддерживает перевод строки внутри поля. Сохраните данные в JSON или BIN.");
                        }
                    }
                }
                new CsvFile().save(file, data.toTree(WorkMonitor.NONE).preOrder());
            } else serializer(format).save(Migration.forVersion(data, version), file);
            byte[] bytes = Files.readAllBytes(file);
            if (bytes.length > MAX_BODY) throw new ApiException(413, "TOO_LARGE", "Экспорт превышает 32 МБ");
            return bytes;
        } finally { Files.deleteIfExists(file); }
    }

    @Override public void generate(int count) {
        if (count < 1 || count > LibraryData.MAX_BOOKS) bad("Число книг должно быть от 1 до " + LibraryData.MAX_BOOKS);
        BstStore<String, Book> generated = BookGenerator.generate(count, WorkMonitor.NONE);
        synchronized (lock) { store.tree = generated; revision++; }
        changed();
    }

    // эксперименты используют отдельные наборы и не меняют библиотеку
    @Override public ExperimentData benchmark() { return new ExperimentData(BenchmarkRunner.run(new int[]{10000, 100000}, 5, WorkMonitor.NONE)); }
    @Override public ExperimentData race() { return new ExperimentData(RaceRunner.run(10000, 4, WorkMonitor.NONE)); }
    @Override public FormatComparison compareFormats() throws Exception { return FormatBenchmark.run(10000, 5, WorkMonitor.NONE); }
    @Override public void addChangeListener(Runnable listener) { listeners.addIfAbsent(listener); }
    @Override public void removeChangeListener(Runnable listener) { listeners.remove(listener); }

    // слушатель только сообщает окну об изменении; вызов выполняется вне блокировки дерева
    private void changed() {
        for (Runnable listener : listeners) {
            try { listener.run(); }
            catch (RuntimeException error) { log.warn("Не удалось уведомить окно об изменении", error); }
        }
    }

    // создаём независимые dto и массивы снимка внутри общей блокировки
    private LibraryView snapshot(ResultArray<Book> found) {
        LibraryView result = new LibraryView(); result.books = new BookData[found.size()];
        for (int i = 0; i < found.size(); i++) result.books[i] = BookData.fromBook(found.get(i));
        result.tree = store.tree.snapshot(); result.revision = revision;
        return result;
    }

    private Book lookup(String isbn) {
        ResultArray<Book> all = store.tree.all();
        for (int i = 0; i < all.size(); i++) if (all.get(i).getIsbn().equals(isbn)) return all.get(i);
        return null;
    }
    private Book find(String isbn) {
        Book book = lookup(isbn);
        if (book == null) throw new ApiException(404, "NOT_FOUND", "Книга с ISBN «" + isbn + "» не найдена");
        return book;
    }
    private Book checked(BookData data) throws Exception {
        if (data == null) { bad("Не переданы данные книги"); }
        data.validate(1); validateId(data.isbn);
        return data.toBook();
    }
    private void validateId(String isbn) {
        required(isbn, "ISBN");
        if (isbn.length() > 256 || isbn.contains("/") || isbn.contains("\\") || !isbn.equals(isbn.trim())) bad("Недопустимый ISBN");
        // эти сегменты заняты дополнительными операциями rest и не могут быть идентификаторами
        if (isbn.equals("search") || isbn.equals("range") || isbn.equals("last")) {
            bad("ISBN search, range и last зарезервированы для операций API");
        }
    }
    private void required(String value, String name) {
        if (value == null || value.isBlank() || value.length() > 100000) bad("Не заполнено или слишком длинное поле: " + name);
    }
    private void bad(String message) { throw new ApiException(400, "INVALID_DATA", message); }

    private void validateFilter(BookFilter f) {
        if (f.year != null && f.year < 1) bad("Год должен быть положительным");
        if (f.type != null && !f.type.isBlank() && !f.type.equals("BOOK") && !f.type.equals("ANTIQUARIAN") && !f.type.equals("TEXTBOOK")) bad("Неизвестный тип книги");
    }
    private boolean contains(String text, String part) { return part == null || part.isBlank() || text.toLowerCase(Locale.ROOT).contains(part.toLowerCase(Locale.ROOT)); }
    private boolean matches(Book book, BookFilter f) {
        BookData data = BookData.fromBook(book);
        return contains(book.getTitle(), f.title) && contains(book.getAuthors(), f.author) && contains(book.getGenre(), f.genre)
            && (f.type == null || f.type.isBlank() || f.type.equals(data.type))
            && (f.year == null || f.year == book.getYear()) && (f.onLoan == null || f.onLoan == book.isOnLoan());
    }
    private void checkFormat(String format) {
        if (!"json".equals(format) && !"bin".equals(format) && !"csv".equals(format)) bad("Поддерживаются форматы json, bin и csv");
    }
    private Serializer<LibraryData> serializer(String format) { return format.equals("json") ? new JsonBookSerializer() : new BinaryBookSerializer(); }

    private static class Parsed { LibraryData data; ImportInfo info; }

    // один раз читаем файл и проверяем уникальность идентификаторов до замены хранилища
    private Parsed parse(String format, byte[] bytes) throws Exception {
        checkFormat(format);
        if (bytes == null || bytes.length == 0) bad("Файл пуст");
        if (bytes.length > MAX_BODY) throw new ApiException(413, "TOO_LARGE", "Размер файла превышает 32 МБ");
        Path file = Files.createTempFile("library-import-", "." + format);
        try {
            Files.write(file, bytes); Parsed parsed = new Parsed();
            if (format.equals("csv")) {
                LoadResult loaded = new CsvFile().load(file);
                parsed.data = LibraryData.fromTree(loaded.getStore(), WorkMonitor.NONE);
                parsed.info = new ImportInfo(LibraryData.VERSION, parsed.data.books.length);
                parsed.info.warnings = new String[loaded.getErrors().size()];
                for (int i = 0; i < parsed.info.warnings.length; i++) parsed.info.warnings[i] = loaded.getErrors().get(i).toString();
            } else {
                parsed.data = serializer(format).load(file);
                parsed.info = new ImportInfo(parsed.data.schema_version, parsed.data.books.length);
            }
            HashSet<String> ids = new HashSet<>();
            for (BookData book : parsed.data.books) {
                validateId(book.isbn);
                if (!ids.add(book.isbn)) throw new ApiException(409, "DUPLICATE_ISBN", "В файле повторяется ISBN: " + book.isbn);
            }
            return parsed;
        } finally { Files.deleteIfExists(file); }
    }
}
