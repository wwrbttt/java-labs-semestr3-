package library;

// таблица и рисунок получают данные одного согласованного состояния
public class ViewData {
    public Book[] books;
    public TreeSnapshot tree;

    public static ViewData capture(BstStore<String, Book> store) {
        synchronized (store) { return capture(store, store.all()); }
    }

    public static ViewData capture(BstStore<String, Book> store, ResultArray<Book> rows) {
        synchronized (store) {
            ViewData data = new ViewData();
            data.books = new Book[rows.size()];
            for (int i = 0; i < rows.size(); i++) data.books[i] = rows.get(i);
            data.tree = store.snapshot();
            return data;
        }
    }
}
