package library.serialization;

public class MigrationV2ToV3 {
    // в версии 3 появляется заметка; у старых книг она пустая, но не null
    public static LibraryData apply(LibraryData source) throws FormatException {
        source.validate();
        if (source.schema_version != 2) throw new FormatException(FormatError.UNSUPPORTED_VERSION, "Шаг 2 → 3 требует версию 2");
        LibraryData result = Migration.copy(source);
        for (BookData book : result.books) book.note = "";
        result.schema_version = 3;
        result.validate();
        return result;
    }
}
