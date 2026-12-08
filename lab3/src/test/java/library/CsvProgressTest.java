package library;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class CsvProgressTest {
    @TempDir Path folder;

    @Test
    void loadsIntoTreeAndReportsCompleteProgress() throws Exception {
        Path file = folder.resolve("books.csv");
        Files.writeString(file, CsvFile.HEADER + "\nBOOK;1;Книга;Автор;2020;роман;false;;;подзаголовок\n");
        long[] progress = {0, 0};
        WorkMonitor monitor = new WorkMonitor() {
            public void report(long done, long total) {
                assertTrue(done >= progress[0]); progress[0] = done; progress[1] = total;
            }
            public boolean shouldStop() { return false; }
        };
        LoadResult result = new CsvFile().load(file, monitor);
        assertEquals("подзаголовок", result.getStore().find("Книга").getSubtitle());
        assertEquals(progress[1], progress[0]);
        assertTrue(progress[1] > 0);
    }

    @Test
    void cancelsWithoutPublishingPartialResult() throws Exception {
        Path file = folder.resolve("books.csv");
        Files.writeString(file, CsvFile.HEADER + "\nBOOK;1;Книга;Автор;2020;роман;false;;;\n");
        WorkMonitor monitor = new WorkMonitor() {
            public void report(long done, long total) { }
            public boolean shouldStop() { return true; }
        };
        assertThrows(OperationCancelledException.class, () -> new CsvFile().load(file, monitor));
    }
}
