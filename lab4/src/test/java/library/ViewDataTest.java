package library;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ViewDataTest {
    private Book book(String title) {
        return new RegularBook("1", title, "Автор", 2020, "роман", false, "подзаголовок");
    }

    @Test
    void capturesFullTreeWhileTableShowsOnlySearchResults() {
        BstStore<String, Book> store = new BstStore<>();
        Book first = book("А"), second = book("Б");
        store.add(first.getTitle(), first); store.add(second.getTitle(), second);
        ViewData view = ViewData.capture(store, store.findAll("Б"));
        assertEquals(1, view.books.length);
        assertSame(second, view.books[0]);
        assertEquals(2, view.tree.size);
        assertEquals(2, store.size());
    }

    @Test
    void laterStoreWritesDoNotChangePublishedView() {
        BstStore<String, Book> store = new BstStore<>();
        Book first = book("А"); store.add("А", first);
        ViewData view = ViewData.capture(store);
        store.add("Б", book("Б"));
        assertEquals(1, view.books.length);
        assertEquals(1, view.tree.keys.length);
        assertEquals("подзаголовок", view.books[0].getSubtitle());
    }
}
