package library;

import java.util.List;

// загрузка возвращает и правильные книги, и ошибки отдельных строк
// так повреждённая запись не мешает показать остальные книги
public class LoadResult {
    private final List<Book> books;
    private final List<CsvLoadException> errors;

    public LoadResult(List<Book> books, List<CsvLoadException> errors) {
        this.books = books;
        this.errors = errors;
    }

    public List<Book> getBooks() {
        return books;
    }

    public List<CsvLoadException> getErrors() {
        return errors;
    }
}
