package library.api;

import library.*;
import library.serialization.BookData;

// сервер отдаёт выбранные строки и настоящий снимок своего дерева
public class LibraryView {
    public BookData[] books;
    public TreeSnapshot tree;
    public long revision;

    public ViewData toViewData() {
        ViewData view = new ViewData();
        view.books = new Book[books.length];
        for (int i = 0; i < books.length; i++) view.books[i] = books[i].toBook();
        view.tree = tree;
        return view;
    }
}
