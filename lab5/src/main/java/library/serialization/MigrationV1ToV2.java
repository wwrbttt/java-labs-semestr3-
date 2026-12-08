package library.serialization;

public class MigrationV1ToV2 {
    // в версии 2 появляется рейтинг; у старых книг он равен нулю
    public static LibraryData apply(LibraryData source) throws FormatException {
        source.validate();
        if (source.schema_version != 1) throw new FormatException(FormatError.UNSUPPORTED_VERSION, "Шаг 1 → 2 требует версию 1");
        LibraryData result = Migration.copy(source);
        for (BookData book : result.books) book.rating = 0.0;
        result.schema_version = 2;
        result.validate();
        return result;
    }
}
