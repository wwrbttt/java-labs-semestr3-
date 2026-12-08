package library;

// результат загрузки уже содержит собственное дерево, а не основное хранилище-список
public class LoadResult {
    private BstStore<String, Book> store;
    private ResultArray<CsvLoadException> errors;

    public LoadResult(BstStore<String, Book> store, ResultArray<CsvLoadException> errors) {
        this.store = store; this.errors = errors;
    }

    public BstStore<String, Book> getStore() { return store; }
    public ResultArray<Book> getBooks() { return store.all(); }
    public ResultArray<CsvLoadException> getErrors() { return errors; }
}
