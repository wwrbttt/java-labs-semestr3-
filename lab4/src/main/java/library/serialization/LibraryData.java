package library.serialization;

import java.io.*;
import library.*;

// данные файла отделены от узлов дерева и элементов окна
public class LibraryData implements Serializable {
    private static final long serialVersionUID = 1L;
    // в старых потоках третьей лабы этого поля нет, поэтому при чтении оно равно false
    private boolean versionedStream = true;
    public static final int VERSION = 3;
    public static final int MAX_BOOKS = 100000;
    public Integer schema_version;
    public BookData[] books;

    // проверяем поля по правилам версии, указанной в файле
    public void validate() throws FormatException {
        if (schema_version == null) throw new FormatException(FormatError.BAD_HEADER, "Не указана версия формата");
        if (schema_version < 1 || schema_version > VERSION) {
            throw new FormatException(FormatError.UNSUPPORTED_VERSION,
                "Версия файла: " + schema_version + ". Поддерживаются версии 1–" + VERSION);
        }
        if (books == null) throw new FormatException(FormatError.INVALID_DATA, "Отсутствует массив books");
        if (books.length > MAX_BOOKS) throw new FormatException(FormatError.TOO_LARGE, "Допускается не более " + MAX_BOOKS + " книг");
        for (int i = 0; i < books.length; i++) {
            if (books[i] == null) throw new FormatException(FormatError.INVALID_DATA, "Книга " + (i + 1) + " равна null");
            books[i].validate(i + 1, schema_version);
        }
    }

    // прямой обход сохраняет порядок вставки и форму дерева
    public static LibraryData fromTree(BstStore<String, Book> tree, WorkMonitor monitor) throws FormatException {
        LibraryData data = new LibraryData();
        data.schema_version = VERSION;
        ResultArray<Book> rows = tree.preOrder();
        data.books = new BookData[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            monitor.check();
            data.books[i] = BookData.fromBook(rows.get(i));
            monitor.report(i + 1, rows.size());
        }
        data.validate();
        return data;
    }

    // создаём отдельное дерево, не затрагивая текущее содержимое окна
    public BstStore<String, Book> toTree(WorkMonitor monitor) throws FormatException {
        LibraryData current = Migration.toCurrent(this);
        BstStore<String, Book> result = new BstStore<>();
        for (int i = 0; i < current.books.length; i++) {
            monitor.check();
            Book book = current.books[i].toBook();
            result.add(book.getTitle(), book);
            monitor.report(i + 1, current.books.length);
        }
        monitor.check();
        return result;
    }

    // сохраняем обычные поля и отдельный номер версии для двоичного потока
    private void writeObject(ObjectOutputStream out) throws IOException {
        versionedStream = true;
        out.defaultWriteObject();
        out.writeInt(schema_version == null ? 0 : schema_version);
    }

    // старый файл третьей лабы ещё не содержит дополнительного блока версии
    private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
        in.defaultReadObject();
        if (versionedStream) {
            int version = in.readInt();
            if (schema_version == null || version != schema_version) {
                throw new FormatException(FormatError.BAD_HEADER, "Не совпадают версии в двоичном файле");
            }
        }
    }
}
