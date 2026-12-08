package library;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

class CsvFileTest {
    private static final String HEADER = "type;isbn;title;authors;year;genre;onLoan;course;printRun;subtitle";
    private static final String BOOK = "BOOK;978-5-17;Мартин Иден;Джек Лондон;1909;роман;false;;;история писателя";
    private final CsvFile csv = new CsvFile();
    // junit создаёт временную папку для теста и затем очищает её
    @TempDir Path folder;

    @Test
    void readsRegularBook() throws Exception {
        Book book = csv.parseLine(BOOK, 2);
        assertInstanceOf(RegularBook.class, book);
        assertEquals("978-5-17", book.getIsbn());
        assertEquals("Мартин Иден", book.getTitle());
        assertEquals("Джек Лондон", book.getAuthors());
        assertEquals(1909, book.getYear());
        assertEquals("роман", book.getGenre());
        assertFalse(book.isOnLoan());
        assertEquals("история писателя", book.getSubtitle());
    }

    @Test
    void readsAntiquarianBook() throws Exception {
        Book book = csv.parseLine("ANTIQUARIAN;old-001;Евгений Онегин;Пушкин;1833;поэзия;false;;;", 2);
        assertInstanceOf(AntiquarianBook.class, book);
        assertFalse(book instanceof Editable);
    }

    @Test
    void readsTextbook() throws Exception {
        Textbook book = (Textbook) csv.parseLine("TEXTBOOK;978-5;Java;Шилдт;2021;учебник;true;2;1000;", 2);
        assertEquals(2, book.getCourse());
        assertEquals(1000, book.getPrintRun());
        assertTrue(book.isOnLoan());
    }

    @Test
    void readsQuotedSeparatorAndEscapedQuotes() throws Exception {
        Book book = csv.parseLine("BOOK;1;\"Книга; \"\"часть 1\"\"\";Автор;2020;роман;false;;;", 2);
        assertEquals("Книга; \"часть 1\"", book.getTitle());
    }

    // каждая строка задаёт отдельный случай: повреждённую запись и ожидаемый код ошибки
    @ParameterizedTest
    @CsvSource(value = {
        "BOOK;1;Книга;Автор;abc;роман;false;;;|BAD_NUMBER",
        "BOOK;1;Книга;Автор;0;роман;false;;;|BAD_NUMBER",
        "TEXTBOOK;1;Книга;Автор;2020;учебник;false;0;100;|BAD_NUMBER",
        "TEXTBOOK;1;Книга;Автор;2020;учебник;false;2;-1;|BAD_NUMBER",
        "BOOK;1;Книга;Автор;2020;роман;maybe;;;|BAD_BOOLEAN",
        "OTHER;1;Книга;Автор;2020;роман;false;;;|UNKNOWN_TYPE",
        "BOOK;1;Книга|WRONG_FIELD_COUNT",
        "BOOK;1;Книга;Автор;2020;роман;false;;;extra;extra|WRONG_FIELD_COUNT",
        "BOOK;1;Книга;Автор;2020;роман;false;2;100;|WRONG_FIELD_COUNT"
    }, delimiter = '|')
    void reportsErrorCode(String line, ErrorCode expected) {
        // проверка ожидает исключение и возвращает его для проверки кода и номера строки
        CsvLoadException error = assertThrows(CsvLoadException.class, () -> csv.parseLine(line, 7));
        assertEquals(expected, error.getCode());
        assertEquals(7, error.getLineNumber());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "BOOK;;;;2020;;false;;;",
        "ANTIQUARIAN;1; ;Автор;1833;поэзия;false;;;",
        "TEXTBOOK;1;Книга;;2020;учебник;false;2;100;"
    })
    void rejectsEmptyRequiredFields(String line) {
        CsvLoadException error = assertThrows(CsvLoadException.class, () -> csv.parseLine(line, 2));
        assertEquals(ErrorCode.EMPTY_FIELD, error.getCode());
    }

    @Test
    void rejectsUnclosedQuote() {
        CsvLoadException error = assertThrows(CsvLoadException.class,
            () -> csv.parseLine("BOOK;1;\"Книга;Автор;2020;роман;false;;;", 2));
        assertEquals(ErrorCode.MALFORMED_CSV, error.getCode());
    }

    @Test
    void rejectsCharactersAfterClosingQuote() {
        CsvLoadException error = assertThrows(CsvLoadException.class,
            () -> csv.parseLine("BOOK;1;\"Книга\"x;Автор;2020;роман;false;;;", 2));
        assertEquals(ErrorCode.MALFORMED_CSV, error.getCode());
    }

    @Test
    void rejectsQuoteInsideUnquotedField() {
        CsvLoadException error = assertThrows(CsvLoadException.class,
            () -> csv.parseLine("BOOK;1;Кни\"га;Автор;2020;роман;false;;;", 2));
        assertEquals(ErrorCode.MALFORMED_CSV, error.getCode());
    }

    @Test
    void skipsBrokenRowAndKeepsFollowingBooks() throws Exception {
        // правильная запись после ошибочной доказывает, что чтение файла не прервалось
        Path path = folder.resolve("books.csv");
        Files.writeString(path, HEADER + "\n" + BOOK + "\n" + "BOOK;broken\n" + BOOK + "\n");
        LoadResult result = csv.load(path);
        assertEquals(2, result.getBooks().size());
        assertEquals(1, result.getErrors().size());
        assertEquals(3, result.getErrors().get(0).getLineNumber());
    }

    @Test
    void readsBomAndWindowsLineEndings() throws Exception {
        Path path = folder.resolve("books.csv");
        Files.writeString(path, "\uFEFF" + HEADER + "\r\n" + BOOK + "\r\n");
        assertEquals(1, csv.load(path).getBooks().size());
    }

    @Test
    void headerWithoutRecordsIsValid() throws Exception {
        Path path = folder.resolve("books.csv");
        Files.writeString(path, HEADER + "\n");
        assertTrue(csv.load(path).getBooks().isEmpty());
    }

    @Test
    void reportsEmptyFile() throws Exception {
        Path path = folder.resolve("empty.csv");
        Files.writeString(path, "");
        CsvLoadException error = assertThrows(CsvLoadException.class, () -> csv.load(path));
        assertEquals(ErrorCode.INVALID_HEADER, error.getCode());
    }

    @Test
    void reportsWrongHeader() throws Exception {
        Path path = folder.resolve("books.csv");
        Files.writeString(path, "wrong;header\n" + BOOK);
        CsvLoadException error = assertThrows(CsvLoadException.class, () -> csv.load(path));
        assertEquals(ErrorCode.INVALID_HEADER, error.getCode());
    }

    @Test
    void reportsMissingFile() {
        CsvLoadException error = assertThrows(CsvLoadException.class,
            () -> csv.load(folder.resolve("missing.csv")));
        assertEquals(ErrorCode.IO_ERROR, error.getCode());
    }

    @Test
    void savesAndLoadsAllTypesWithoutLosingFields() throws Exception {
        // круговая проверка: сохраняем объекты, читаем файл и сравниваем типы и значения
        Path path = folder.resolve("saved.csv");
        ResultArray<Book> books = ResultArray.of(
            new RegularBook("978-5-17", "Книга; \"часть 1\"", "Первый, Второй", 2020, "роман", true, "подзаголовок; \"часть 1\""),
            new AntiquarianBook("old-001", "Евгений Онегин", "Пушкин", 1833, "поэзия", false, ""),
            new Textbook("978-5", "Java", "Шилдт", 2021, "учебник", false, 2, 1000, "основы программирования")
        );
        csv.save(path, books);
        LoadResult result = csv.load(path);
        assertTrue(result.getErrors().isEmpty());
        assertEquals(3, result.getBooks().size());
        Book first = result.getStore().find("Книга; \"часть 1\"");
        assertEquals("978-5-17", first.getIsbn());
        assertEquals("Книга; \"часть 1\"", first.getTitle());
        assertEquals("Первый, Второй", first.getAuthors());
        assertEquals(2020, first.getYear());
        assertEquals("роман", first.getGenre());
        assertTrue(first.isOnLoan());
        assertEquals("подзаголовок; \"часть 1\"", first.getSubtitle());
        assertInstanceOf(AntiquarianBook.class, result.getStore().find("Евгений Онегин"));
        Textbook last = (Textbook) result.getStore().find("Java");
        assertEquals(2, last.getCourse());
        assertEquals(1000, last.getPrintRun());
        assertEquals("основы программирования", last.getSubtitle());
        assertEquals("", result.getStore().find("Евгений Онегин").getSubtitle());
    }

    @Test
    void savesEmptyLibrary() throws Exception {
        Path path = folder.resolve("empty.csv");
        csv.save(path, ResultArray.of());
        assertEquals(HEADER + System.lineSeparator(), Files.readString(path));
        assertTrue(csv.load(path).getBooks().isEmpty());
    }

    @Test
    void doesNotOverwriteFileWhenValueContainsNewline() throws Exception {
        // ошибка подготовки строки должна возникнуть до открытия существующего файла на запись
        Path path = folder.resolve("saved.csv");
        Files.writeString(path, "old content");
        Book book = new RegularBook("1", "Две\nстроки", "Автор", 2020, "роман", false, "");
        assertThrows(java.io.IOException.class, () -> csv.save(path, ResultArray.of(book)));
        assertEquals("old content", Files.readString(path));
    }
}
