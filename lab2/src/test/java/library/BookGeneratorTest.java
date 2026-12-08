package library;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BookGeneratorTest {
    @Test
    void generatesAllTypesWithUniqueKeysAndSubtitles() {
        BstStore<String, Book> tree = BookGenerator.generate(120, WorkMonitor.NONE);
        assertEquals(120, tree.size());
        assertTrue(tree.validate());
        boolean regular = false, antique = false, textbook = false;
        ResultArray<Book> books = tree.all();
        for (int i = 0; i < books.size(); i++) {
            Book book = books.get(i);
            assertFalse(book.getSubtitle().isBlank());
            assertEquals(1, tree.findAll(book.getTitle()).size());
            if (book instanceof Textbook) textbook = true;
            else if (book instanceof AntiquarianBook) antique = true;
            else regular = true;
        }
        assertTrue(regular && antique && textbook);
    }

    @Test
    void reportsProgressAndStopsOnCancellation() {
        long[] done = {0};
        WorkMonitor monitor = new WorkMonitor() {
            public void report(long completed, long total) { done[0] = completed; }
            public boolean shouldStop() { return done[0] >= 30; }
        };
        assertThrows(OperationCancelledException.class, () -> BookGenerator.generate(100, monitor));
        assertTrue(done[0] < 100);
        assertThrows(IllegalArgumentException.class, () -> BookGenerator.generate(-1, WorkMonitor.NONE));
    }
}
