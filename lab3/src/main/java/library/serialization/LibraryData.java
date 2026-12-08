package library.serialization;

import java.io.Serializable;

import library.*;

public class LibraryData implements Serializable {
    // постоянный идентификатор совместимой версии java-класса
    private static final long serialVersionUID = 1L;
    public static final int VERSION = 1;
    public static final int MAX_BOOKS = 100000;
    // версия из файла и записи книг; integer позволяет заметить отсутствие версии
    public Integer schema_version;
    public BookData[] books;

    // сначала проверяем общие данные файла, затем каждую книгу
    public void validate() throws FormatException {
        if (schema_version == null) throw new FormatException(FormatError.BAD_HEADER, "Не указана версия формата");
        if (schema_version != VERSION) {
            throw new FormatException(FormatError.UNSUPPORTED_VERSION,
                "Версия файла: " + schema_version + ". Поддерживается версия " + VERSION);
        }
        if (books == null) throw new FormatException(FormatError.INVALID_DATA, "Отсутствует массив books");
        if (books.length > MAX_BOOKS) throw new FormatException(FormatError.TOO_LARGE, "Допускается не более " + MAX_BOOKS + " книг");
        for (int i = 0; i < books.length; i++) {
            if (books[i] == null) throw new FormatException(FormatError.INVALID_DATA, "Книга " + (i + 1) + " равна null");
            books[i].validate(i + 1);
        }
    }

    // подготавливает данные для файла из текущего дерева
    public static LibraryData fromTree(BstStore<String, Book> tree, WorkMonitor monitor) throws FormatException {
        LibraryData data = new LibraryData();
        data.schema_version = VERSION;
        // прямой обход позволяет восстановить форму дерева, а не получить цепочку
        ResultArray<Book> rows = tree.preOrder();
        data.books = new BookData[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            // проверяем отмену перед обработкой очередной книги
            monitor.check();
            data.books[i] = BookData.fromBook(rows.get(i));
            monitor.report(i + 1, rows.size());
        }
        data.validate();
        return data;
    }

    // проверяет записи и строит по ним новое дерево
    public BstStore<String, Book> toTree(WorkMonitor monitor) throws FormatException {
        validate();
        // строим отдельное дерево: текущее заменится только после успешной загрузки
        BstStore<String, Book> result = new BstStore<>();
        for (int i = 0; i < books.length; i++) {
            monitor.check();
            Book book = books[i].toBook();
            result.add(book.getTitle(), book);
            monitor.report(i + 1, books.length);
        }
        monitor.check();
        return result;
    }
}
