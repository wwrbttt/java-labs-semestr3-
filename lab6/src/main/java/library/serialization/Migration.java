package library.serialization;

// каждый шаг работает с копией: исходные данные не теряются при ошибке или отмене
public class Migration {
    // последовательно выполняем все необходимые шаги до текущей версии
    public static LibraryData toCurrent(LibraryData source) throws FormatException {
        source.validate();
        LibraryData result = copy(source);
        while (result.schema_version < LibraryData.VERSION) {
            if (result.schema_version == 1) result = MigrationV1ToV2.apply(result);
            else if (result.schema_version == 2) result = MigrationV2ToV3.apply(result);
        }
        result.validate();
        return result;
    }

    // готовим отдельную копию для старой версии, не меняя книги в приложении
    public static LibraryData forVersion(LibraryData source, int version) throws FormatException {
        if (version < 1 || version > LibraryData.VERSION) {
            throw new FormatException(FormatError.UNSUPPORTED_VERSION, "Нельзя сохранить версию " + version);
        }
        LibraryData result = toCurrent(source);
        for (BookData book : result.books) {
            if (version < 3) book.note = null;
            if (version < 2) book.rating = null;
        }
        result.schema_version = version;
        result.validate();
        return result;
    }

    // копируем массив и каждую запись, а строки и обёртки неизменяемы
    static LibraryData copy(LibraryData source) {
        LibraryData result = new LibraryData(); result.schema_version = source.schema_version;
        result.books = new BookData[source.books.length];
        for (int i = 0; i < source.books.length; i++) {
            BookData a = source.books[i], b = new BookData();
            b.type = a.type; b.isbn = a.isbn; b.title = a.title; b.authors = a.authors;
            b.year = a.year; b.genre = a.genre; b.onLoan = a.onLoan;
            b.course = a.course; b.printRun = a.printRun; b.subtitle = a.subtitle;
            b.rating = a.rating; b.note = a.note;
            result.books[i] = b;
        }
        return result;
    }
}
