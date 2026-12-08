package library.serialization;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import library.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class SerializerTest {
    @TempDir Path directory;

    // находит подготовленный файл для теста
    private Path fixture(String name) throws Exception {
        return Path.of(getClass().getResource("/serialization/" + name).toURI());
    }

    // выбирает сериализатор для проверки каждого формата
    private Serializer<LibraryData> serializer(boolean json) {
        return json ? new JsonBookSerializer() : new BinaryBookSerializer();
    }

    @Test
    // проверяет чтение подготовленного json, типов книг и подзаголовка
    void readsPreparedJsonWithAllTypesAndSubtitle() throws Exception {
        LibraryData data = new JsonBookSerializer().load(fixture("books-v1.json"));
        BstStore<String, Book> tree = data.toTree(WorkMonitor.NONE);
        assertEquals(4, tree.size());
        assertEquals(3, tree.snapshot().keys.length);
        assertInstanceOf(AntiquarianBook.class, tree.find("Евгений Онегин"));
        Textbook textbook = assertInstanceOf(Textbook.class, tree.find("Программирование"));
        assertEquals(2, textbook.getCourse());
        assertEquals(1000, textbook.getPrintRun());
        assertEquals("примеры; задачи", textbook.getSubtitle());
        assertFalse(tree.find("Евгений Онегин") instanceof Editable);
        assertEquals(2, tree.findAll("Мартин Иден").size());
    }

    @Test
    // проверяем путь сохранение → загрузка для обоих форматов
    void bothFormatsPreserveValuesDuplicatesAndTreeShape() throws Exception {
        BstStore<String, Book> original = new JsonBookSerializer().load(fixture("books-v1.json")).toTree(WorkMonitor.NONE);
        LibraryData data = LibraryData.fromTree(original, WorkMonitor.NONE);
        for (boolean json : new boolean[]{true, false}) {
            Serializer<LibraryData> format = serializer(json);
            Path file = directory.resolve("books." + format.format());
            format.save(data, file);
            BstStore<String, Book> restored = format.load(file).toTree(WorkMonitor.NONE);
            assertTrue(restored.validate());
            assertEquals(original.size(), restored.size());
            assertArrayEquals(original.snapshot().keys, restored.snapshot().keys);
            assertArrayEquals(original.snapshot().left, restored.snapshot().left);
            assertArrayEquals(original.snapshot().right, restored.snapshot().right);
            assertArrayEquals(original.snapshot().counts, restored.snapshot().counts);
            LibraryData after = LibraryData.fromTree(restored, WorkMonitor.NONE);
            for (int i = 0; i < data.books.length; i++) {
                assertEquals(data.books[i].isbn, after.books[i].isbn);
                assertEquals(data.books[i].subtitle, after.books[i].subtitle);
                assertEquals(data.books[i].type, after.books[i].type);
                assertEquals(data.books[i].onLoan, after.books[i].onLoan);
            }
        }
    }

    @Test
    // проверяет сохранение и загрузку пустой библиотеки
    void roundtripsEmptyLibrary() throws Exception {
        for (boolean json : new boolean[]{true, false}) {
            Serializer<LibraryData> format = serializer(json);
            LibraryData empty = LibraryData.fromTree(new BstStore<>(), WorkMonitor.NONE);
            Path file = directory.resolve("empty." + format.format());
            format.save(empty, file);
            assertEquals(0, format.load(file).toTree(WorkMonitor.NONE).size());
        }
    }

    @Test
    // проверяет чтение заранее подготовленного bin
    void readsPreparedBinaryFixture() throws Exception {
        LibraryData data = new BinaryBookSerializer().load(fixture("books-v1.bin"));
        assertEquals(4, data.books.length);
        assertEquals("Мартин Иден", data.books[0].title);
        assertEquals("примеры; задачи", data.books[2].subtitle);
    }

    @Test
    // проверяет отказ при повреждённом и пустом json
    void rejectsBrokenAndEmptyJson() throws Exception {
        assertThrows(FormatException.class, () -> new JsonBookSerializer().load(fixture("broken.json")));
        Path file = directory.resolve("empty.json"); Files.writeString(file, "");
        assertThrows(FormatException.class, () -> new JsonBookSerializer().load(file));
    }

    @Test
    // проверяет неподдерживаемую и отсутствующую версию
    void rejectsFutureAndMissingVersion() throws Exception {
        FormatException error = assertThrows(FormatException.class,
            () -> new JsonBookSerializer().load(fixture("future.json")));
        assertEquals(FormatError.UNSUPPORTED_VERSION, error.getCode());
        Path file = directory.resolve("no-version.json"); Files.writeString(file, "{\"books\":[]}");
        assertThrows(FormatException.class, () -> new JsonBookSerializer().load(file));
    }

    @Test
    // проверяет неверные типы, отсутствующие поля и неправильные значения
    void rejectsUnknownTypesMissingFieldsAndWrongNumbers() throws Exception {
        String good = Files.readString(fixture("books-v1.json"));
        String[] invalid = {
            good.replace("\"BOOK\"", "\"UNKNOWN\""),
            good.replace("\"year\":1909", "\"year\":-1"),
            good.replace("\"onLoan\":false", "\"onLoan\":\"false\""),
            good.replace("\"year\":1909", "\"year\":1909.5"),
            good.replace("\"authors\":\"Джек Лондон\"", "\"authors\":null"),
            good.replace("\"course\":2", "\"course\":0")
        };
        for (int i = 0; i < invalid.length; i++) {
            Path file = directory.resolve("invalid-" + i + ".json"); Files.writeString(file, invalid[i]);
            assertThrows(FormatException.class, () -> new JsonBookSerializer().load(file), "случай " + i);
        }
    }

    @Test
    // проверяет лишние данные и повторяющиеся поля в json
    void rejectsTrailingContentAndDuplicateJsonProperties() throws Exception {
        for (String content : new String[]{"{\"schema_version\":1,\"books\":[]} {}",
                "{\"schema_version\":99,\"schema_version\":1,\"books\":[]}"}) {
            Path file = directory.resolve("trailing.json"); Files.writeString(file, content);
            assertThrows(FormatException.class, () -> new JsonBookSerializer().load(file));
        }
    }

    @Test
    // повреждённый заголовок и обрезанный поток нельзя загрузить
    void rejectsBinaryHeaderAndTruncation() throws Exception {
        byte[] good = Files.readAllBytes(fixture("books-v1.bin"));
        byte[] header = good.clone(); header[0] ^= 1;
        byte[][] invalid = {header, Arrays.copyOf(good, good.length - 3), new byte[0]};
        for (int i = 0; i < invalid.length; i++) {
            Path file = directory.resolve("invalid-" + i + ".bin"); Files.write(file, invalid[i]);
            assertThrows(FormatException.class, () -> new BinaryBookSerializer().load(file));
        }
    }

    @Test
    // версия данных проверяется после стандартной десериализации java
    void rejectsFutureVersionInSerializedObject() throws Exception {
        LibraryData data = new JsonBookSerializer().load(fixture("books-v1.json"));
        data.schema_version = 99;
        Path file = directory.resolve("future.bin"); writeObject(data, file);
        FormatException error = assertThrows(FormatException.class, () -> new BinaryBookSerializer().load(file));
        assertEquals(FormatError.UNSUPPORTED_VERSION, error.getCode());
    }

    @Test
    // чужой класс не проходит фильтр разрешённых типов
    void rejectsUnrelatedSerializedClass() throws Exception {
        Path file = directory.resolve("other.bin"); writeObject(new java.util.Date(), file);
        FormatException error = assertThrows(FormatException.class, () -> new BinaryBookSerializer().load(file));
        assertEquals(FormatError.MALFORMED_FILE, error.getCode());
    }

    @Test
    // даже разрешённая строка не является корневым объектом библиотеки
    void rejectsWrongRootObject() throws Exception {
        Path file = directory.resolve("string.bin"); writeObject("это не библиотека", file);
        assertThrows(FormatException.class, () -> new BinaryBookSerializer().load(file));
    }

    @Test
    // после данных библиотеки не должно быть второго объекта
    void rejectsTrailingSerializedObject() throws Exception {
        LibraryData data = new JsonBookSerializer().load(fixture("books-v1.json"));
        Path file = directory.resolve("trailing.bin");
        try (ObjectOutputStream out = new ObjectOutputStream(Files.newOutputStream(file))) {
            out.writeObject(data); out.writeObject("лишние данные");
        }
        assertThrows(FormatException.class, () -> new BinaryBookSerializer().load(file));
    }

    @Test
    // корректный поток java тоже может содержать неверные поля книги
    void rejectsInvalidDataInsideSerializedObject() throws Exception {
        LibraryData data = new JsonBookSerializer().load(fixture("books-v1.json"));
        data.books[0].year = -1;
        Path file = directory.resolve("bad-value.bin"); writeObject(data, file);
        FormatException error = assertThrows(FormatException.class, () -> new BinaryBookSerializer().load(file));
        assertEquals(FormatError.INVALID_DATA, error.getCode());
    }

    @Test
    // другой идентификатор версии класса не совместим с текущим классом данных
    void rejectsIncompatibleClassUid() throws Exception {
        byte[] bytes = Files.readAllBytes(fixture("books-v1.bin"));
        byte[] name = "library.serialization.LibraryData".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        int start = -1;
        for (int i = 0; i <= bytes.length - name.length; i++) {
            if (Arrays.equals(name, Arrays.copyOfRange(bytes, i, i + name.length))) { start = i + name.length; break; }
        }
        assertTrue(start >= 0);
        bytes[start + 7] = 2;
        Path file = directory.resolve("wrong-uid.bin"); Files.write(file, bytes);
        assertThrows(FormatException.class, () -> new BinaryBookSerializer().load(file));
    }

    // формирует файл независимо от метода save, включая неверные данные для тестов
    private void writeObject(Object value, Path file) throws IOException {
        try (ObjectOutputStream out = new ObjectOutputStream(Files.newOutputStream(file))) { out.writeObject(value); }
    }

    @Test
    // ошибка проверки не должна заменить уже существующий файл
    void invalidExportDoesNotOverwriteExistingFile() throws Exception {
        LibraryData data = new JsonBookSerializer().load(fixture("books-v1.json"));
        data.books[0].year = -1;
        for (boolean json : new boolean[]{true, false}) {
            Path file = directory.resolve("important." + serializer(json).format());
            Files.writeString(file, "старые данные");
            assertThrows(FormatException.class, () -> serializer(json).save(data, file));
            assertEquals("старые данные", Files.readString(file));
        }
    }

    @Test
    // проверяет код ошибки при отсутствии файла
    void reportsMissingFileAsIoError() {
        for (boolean json : new boolean[]{true, false}) {
            FormatException error = assertThrows(FormatException.class,
                () -> serializer(json).load(directory.resolve("missing")));
            assertEquals(FormatError.IO_ERROR, error.getCode());
        }
    }

    @Test
    // проверяет, что отмена построения не меняет исходное дерево
    void cancelledRebuildDoesNotChangeOriginalTree() throws Exception {
        BstStore<String, Book> original = new BstStore<>();
        Book book = new RegularBook("old", "Старая книга", "Автор", 2020, "роман", false, "");
        original.add(book.getTitle(), book);
        LibraryData data = new JsonBookSerializer().load(fixture("books-v1.json"));
        WorkMonitor stop = new WorkMonitor() {
            public void report(long done, long total) {}
            public boolean shouldStop() { return true; }
        };
        assertThrows(OperationCancelledException.class, () -> data.toTree(stop));
        assertEquals(1, original.size());
        assertSame(book, original.find("Старая книга"));
    }

    @Test
    // проверяет отказ при сохранении неполной unicode-пары
    void rejectsBrokenUnicodeInsteadOfChangingTextDuringBinaryExport() throws Exception {
        LibraryData data = new JsonBookSerializer().load(fixture("books-v1.json"));
        data.books[0].subtitle = String.valueOf((char) 0xd800);
        for (boolean json : new boolean[]{true, false}) {
            Path file = directory.resolve("unicode." + serializer(json).format());
            assertThrows(FormatException.class, () -> serializer(json).save(data, file));
        }
    }

    @Test
    // проверяет сохранение emoji и перевода строки в обоих форматах
    void bothFormatsPreserveEmojiAndLineBreaks() throws Exception {
        LibraryData data = new JsonBookSerializer().load(fixture("books-v1.json"));
        data.books[0].subtitle = "книга 📚\nвторая строка";
        for (boolean json : new boolean[]{true, false}) {
            Serializer<LibraryData> serializer = serializer(json);
            Path file = directory.resolve("emoji." + serializer.format());
            serializer.save(data, file);
            assertEquals(data.books[0].subtitle, serializer.load(file).books[0].subtitle);
        }
    }
}
