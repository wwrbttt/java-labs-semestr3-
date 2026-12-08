package library.api;

import library.experiments.FormatComparison;
import library.serialization.BookData;

// окно работает с одним договором: локальный сервис в лабе 5 и http-клиент в лабе 6
public interface LibraryAccess {
    LibraryView view(BookFilter filter) throws Exception;
    LibraryView search(String title) throws Exception;
    LibraryView range(String from, String to) throws Exception;
    LibraryView last(int count) throws Exception;
    BookData one(String isbn) throws Exception;
    BookData create(BookData book) throws Exception;
    BookData update(String isbn, BookData book) throws Exception;
    void delete(String isbn) throws Exception;
    ImportInfo preview(String format, byte[] bytes) throws Exception;
    ImportInfo importFile(String format, byte[] bytes, boolean migrate) throws Exception;
    byte[] exportFile(String format, int version) throws Exception;
    void generate(int count) throws Exception;
    ExperimentData benchmark() throws Exception;
    ExperimentData race() throws Exception;
    FormatComparison compareFormats() throws Exception;
    default void addChangeListener(Runnable listener) { }
    default void removeChangeListener(Runnable listener) { }
}
