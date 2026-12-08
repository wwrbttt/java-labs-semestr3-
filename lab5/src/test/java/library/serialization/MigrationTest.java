package library.serialization;

import java.io.*;
import java.nio.file.*;
import library.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class MigrationTest {
    @TempDir Path directory;

    // читаем подготовленные файлы из ресурсов, независимо от рабочей папки
    private Path fixture(String name) throws Exception {
        return Path.of(getClass().getResource("/migration/" + name).toURI());
    }

    // используем одинаковые проверки для json и bin
    private Serializer<LibraryData>[] formats() {
        return new Serializer[]{new JsonBookSerializer(), new BinaryBookSerializer()};
    }

    // версия 1 получает рейтинг, но пока не получает заметку
    @Test void firstStepAddsRatingWithoutChangingSource() throws Exception {
        LibraryData source = new JsonBookSerializer().load(fixture("books-v1.json"));
        LibraryData result = MigrationV1ToV2.apply(source);
        assertEquals(2, result.schema_version);
        assertEquals(0.0, result.books[0].rating);
        assertNull(result.books[0].note);
        assertEquals(1, source.schema_version);
        assertNull(source.books[0].rating);
    }

    // версия 2 получает пустую заметку и сохраняет существующий рейтинг
    @Test void secondStepAddsNonNullNoteAndKeepsRating() throws Exception {
        LibraryData source = new JsonBookSerializer().load(fixture("books-v2.json"));
        LibraryData result = MigrationV2ToV3.apply(source);
        assertEquals(3, result.schema_version);
        assertEquals("", result.books[0].note);
        assertEquals(4.5, result.books[0].rating);
        assertNull(source.books[0].note);
    }

    // цепочка 1 → 2 → 3 даёт те же данные, что и два отдельных шага
    @Test void chainMatchesSeparateSteps() throws Exception {
        LibraryData source = new JsonBookSerializer().load(fixture("books-v1.json"));
        LibraryData result = Migration.toCurrent(source);
        LibraryData steps = MigrationV2ToV3.apply(MigrationV1ToV2.apply(source));
        assertEquals(3, result.schema_version);
        assertEquals(source.books.length, result.books.length);
        assertEquals(steps.books[0].rating, result.books[0].rating);
        assertEquals(steps.books[0].note, result.books[0].note);
    }

    // настоящий файл третьей лабы читается с прежним serialVersionUID
    @Test void readsActualLab3BinaryAndMigratesIt() throws Exception {
        LibraryData old = new BinaryBookSerializer().load(fixture("books-v1.bin"));
        assertEquals(1, old.schema_version);
        LibraryData result = Migration.toCurrent(old);
        assertEquals(4, result.books.length);
        assertEquals(0.0, result.books[2].rating);
        assertEquals("", result.books[2].note);
    }

    // текущие файлы не теряют данные при повторном преобразовании
    @Test void currentVersionIsCopiedWithoutLoss() throws Exception {
        LibraryData source = new JsonBookSerializer().load(fixture("books-v3.json"));
        LibraryData result = Migration.toCurrent(source);
        assertNotSame(source, result);
        assertNotSame(source.books[0], result.books[0]);
        assertEquals(source.books[0].note, result.books[0].note);
    }

    // каждый формат сохраняет и читает все три поддерживаемые версии
    @Test void bothFormatsRoundtripEveryVersion() throws Exception {
        for (Serializer<LibraryData> serializer : formats()) {
            for (int version = 1; version <= 3; version++) {
                LibraryData source = new JsonBookSerializer().load(fixture("books-v" + version + ".json"));
                Path file = directory.resolve("v" + version + "." + serializer.format());
                serializer.save(source, file);
                LibraryData loaded = serializer.load(file);
                assertEquals(version, loaded.schema_version);
                assertEquals(source.books[0].rating, loaded.books[0].rating);
                assertEquals(source.books[0].note, loaded.books[0].note);
                assertEquals(source.books.length, loaded.books.length);
            }
        }
    }

    // при экспорте в первую версию новые поля теряются только в копии
    @Test void downgradeToOneDropsNewFieldsOnlyInCopy() throws Exception {
        LibraryData source = new JsonBookSerializer().load(fixture("books-v3.json"));
        LibraryData old = Migration.forVersion(source, 1);
        assertEquals(1, old.schema_version);
        assertNull(old.books[0].rating);
        assertNull(old.books[0].note);
        assertEquals(4.5, source.books[0].rating);
        assertNotNull(source.books[0].note);
    }

    // экспорт во вторую версию сохраняет рейтинг, но убирает заметку
    @Test void downgradeToTwoKeepsRating() throws Exception {
        LibraryData source = new JsonBookSerializer().load(fixture("books-v3.json"));
        LibraryData old = Migration.forVersion(source, 2);
        assertEquals(2, old.schema_version);
        assertEquals(4.5, old.books[0].rating);
        assertNull(old.books[0].note);
    }

    // json старых версий не содержит названий недоступных новых полей
    @Test void oldJsonContainsOnlyItsSchemaFields() throws Exception {
        LibraryData source = new JsonBookSerializer().load(fixture("books-v3.json"));
        Path file = directory.resolve("old.json");
        new JsonBookSerializer().save(Migration.forVersion(source, 1), file);
        String text = Files.readString(file);
        assertFalse(text.contains("\"rating\""));
        assertFalse(text.contains("\"note\""));
    }

    // после миграции остаются все типы, дубликаты и форма дерева
    @Test void migrationPreservesTypesDuplicatesAndTreeShape() throws Exception {
        LibraryData old = new JsonBookSerializer().load(fixture("books-v1.json"));
        BstStore<String, Book> first = old.toTree(WorkMonitor.NONE);
        BstStore<String, Book> second = Migration.toCurrent(old).toTree(WorkMonitor.NONE);
        assertEquals(4, second.size());
        assertEquals(2, second.findAll("Мартин Иден").size());
        assertInstanceOf(Textbook.class, second.find("Программирование"));
        assertInstanceOf(AntiquarianBook.class, second.find("Евгений Онегин"));
        assertArrayEquals(first.snapshot().keys, second.snapshot().keys);
        assertArrayEquals(first.snapshot().left, second.snapshot().left);
    }

    // данные модели после импорта содержат новые значения
    @Test void modelReceivesRatingAndNote() throws Exception {
        LibraryData data = new JsonBookSerializer().load(fixture("books-v3.json"));
        Book book = data.toTree(WorkMonitor.NONE).find("Программирование");
        assertEquals(4.5, book.getRating());
        assertEquals("проверить наличие в библиотеке", book.getNote());
    }

    // пропущенный рейтинг нельзя незаметно заменить нулём в файле второй версии
    @Test void rejectsMissingRatingInVersionTwo() throws Exception {
        LibraryData data = new JsonBookSerializer().load(fixture("books-v2.json"));
        data.books[0].rating = null;
        assertThrows(FormatException.class, () -> Migration.toCurrent(data));
    }

    // рейтинг должен быть конечным числом в диапазоне от нуля до пяти
    @Test void rejectsInvalidRatings() throws Exception {
        for (double value : new double[]{-1, 6, Double.NaN, Double.POSITIVE_INFINITY}) {
            LibraryData data = new JsonBookSerializer().load(fixture("books-v3.json"));
            data.books[0].rating = value;
            assertThrows(FormatException.class, data::validate);
        }
    }

    // текущая версия требует заметку, хотя её текст может быть пустым
    @Test void rejectsMissingNoteInCurrentVersion() throws Exception {
        LibraryData data = new JsonBookSerializer().load(fixture("books-v3.json"));
        data.books[0].note = null;
        assertThrows(FormatException.class, () -> Migration.toCurrent(data));
    }

    // будущее содержимое нельзя мигрировать или экспортировать как известную версию
    @Test void rejectsFutureAndMissingVersions() throws Exception {
        LibraryData data = new JsonBookSerializer().load(fixture("books-v3.json"));
        data.schema_version = 4;
        assertEquals(FormatError.UNSUPPORTED_VERSION, assertThrows(FormatException.class, () -> Migration.toCurrent(data)).getCode());
        data.schema_version = null;
        assertEquals(FormatError.BAD_HEADER, assertThrows(FormatException.class, data::validate).getCode());
    }

    // нельзя вызвать шаг миграции для неподходящей исходной версии
    @Test void rejectsWrongStepAndExportVersion() throws Exception {
        LibraryData data = new JsonBookSerializer().load(fixture("books-v3.json"));
        assertThrows(FormatException.class, () -> MigrationV1ToV2.apply(data));
        assertThrows(FormatException.class, () -> MigrationV2ToV3.apply(data));
        assertThrows(FormatException.class, () -> Migration.forVersion(data, 0));
        assertThrows(FormatException.class, () -> Migration.forVersion(data, 4));
    }

    // повреждённый объектный поток и посторонний класс отклоняются
    @Test void rejectsBrokenBinaryAndUnrelatedObject() throws Exception {
        Path file = directory.resolve("bad.bin"); Files.write(file, new byte[]{1,2,3});
        assertThrows(FormatException.class, () -> new BinaryBookSerializer().load(file));
        try (ObjectOutputStream out = new ObjectOutputStream(Files.newOutputStream(file))) { out.writeObject(new java.util.ArrayList<>()); }
        assertThrows(FormatException.class, () -> new BinaryBookSerializer().load(file));
    }

    // при переходе туда и обратно утраченные поля получают значения по умолчанию
    @Test void downgradeAndUpgradeFillDefaults() throws Exception {
        LibraryData source = new JsonBookSerializer().load(fixture("books-v3.json"));
        LibraryData restored = Migration.toCurrent(Migration.forVersion(source, 1));
        assertEquals(0.0, restored.books[0].rating);
        assertEquals("", restored.books[0].note);
        assertEquals(source.books[0].title, restored.books[0].title);
    }
    // заголовок с будущей версией отклоняется в обоих форматах
    @Test void rejectsFutureFilesInBothFormats() throws Exception {
        LibraryData data = new JsonBookSerializer().load(fixture("books-v3.json"));
        data.schema_version = 4;
        Path json = directory.resolve("future.json");
        Files.writeString(json, "{\"schema_version\":4,\"books\":[]}");
        assertEquals(FormatError.UNSUPPORTED_VERSION,
            assertThrows(FormatException.class, () -> new JsonBookSerializer().load(json)).getCode());
        Path bin = directory.resolve("future.bin");
        try (ObjectOutputStream out = new ObjectOutputStream(Files.newOutputStream(bin))) { out.writeObject(data); }
        assertEquals(FormatError.UNSUPPORTED_VERSION,
            assertThrows(FormatException.class, () -> new BinaryBookSerializer().load(bin)).getCode());
    }

    // номер в дополнительном блоке обязан совпадать с полем schema_version
    @Test void rejectsMismatchedBinaryVersionAndTruncatedHeader() throws Exception {
        LibraryData data = new JsonBookSerializer().load(fixture("books-v3.json"));
        Path file = directory.resolve("version.bin"); new BinaryBookSerializer().save(data, file);
        byte[] bytes = Files.readAllBytes(file);
        assertEquals(3, bytes[bytes.length - 2]);
        byte[] changed = bytes.clone(); changed[changed.length - 2] = 2;
        Files.write(file, changed);
        assertEquals(FormatError.BAD_HEADER,
            assertThrows(FormatException.class, () -> new BinaryBookSerializer().load(file)).getCode());
        Files.write(file, java.util.Arrays.copyOf(bytes, bytes.length - 3));
        assertThrows(FormatException.class, () -> new BinaryBookSerializer().load(file));
    }

    // второй объект после библиотеки не считается частью допустимого файла
    @Test void rejectsTrailingSerializedObject() throws Exception {
        Path file = directory.resolve("two.bin");
        LibraryData data = new JsonBookSerializer().load(fixture("books-v3.json"));
        try (ObjectOutputStream out = new ObjectOutputStream(Files.newOutputStream(file))) {
            out.writeObject(data); out.writeObject("лишний объект");
        }
        assertThrows(FormatException.class, () -> new BinaryBookSerializer().load(file));
    }

    // неподходящие для версии поля не должны молча исчезать при миграции
    @Test void rejectsFieldsOutsideTheirSchemaVersion() throws Exception {
        LibraryData one = new JsonBookSerializer().load(fixture("books-v1.json"));
        one.books[0].rating = 4.0;
        assertThrows(FormatException.class, () -> Migration.toCurrent(one));
        LibraryData two = new JsonBookSerializer().load(fixture("books-v2.json"));
        two.books[0].note = "заметка третьей версии";
        assertThrows(FormatException.class, () -> Migration.toCurrent(two));
    }

    // подготовленные двоичные файлы всех версий читаются до миграции без потери версии
    @Test void readsPreparedBinaryFixturesForEveryVersion() throws Exception {
        for (int version = 1; version <= 3; version++) {
            LibraryData loaded = new BinaryBookSerializer().load(fixture("books-v" + version + ".bin"));
            assertEquals(version, loaded.schema_version);
            LibraryData current = Migration.toCurrent(loaded);
            assertEquals(3, current.schema_version);
            assertEquals(4, current.books.length);
        }
    }

}
