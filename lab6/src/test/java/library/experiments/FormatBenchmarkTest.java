package library.experiments;

import library.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FormatBenchmarkTest {
    @Test
    // проверяет реальные файлы, результаты сравнения и фрагменты
    void comparesRealFilesAndProducesCsvAndPreviews() throws Exception {
        FormatComparison result = FormatBenchmark.run(30, 2, WorkMonitor.NONE);
        assertEquals(30, result.books);
        assertEquals(2, result.repeats);
        assertTrue(result.bytes[0] > 0 && result.bytes[1] > 0);
        assertTrue(result.saveMs[0] >= 0 && result.loadMs[1] >= 0);
        assertTrue(result.jsonPreview.contains("schema_version"));
        assertTrue(result.binaryPreview.contains("AC ED 00 05"));
        assertEquals(3, result.csv().lines().count());
        assertTrue(result.text().contains("восстановление BST"));
    }

    @Test
    // проверяет отказ при неверных параметрах и отмену замера
    void cancellationAndInvalidArgumentsStopBenchmark() {
        assertThrows(IllegalArgumentException.class, () -> FormatBenchmark.run(0, 5, WorkMonitor.NONE));
        WorkMonitor stop = new WorkMonitor() {
            public void report(long done, long total) {}
            public boolean shouldStop() { return true; }
        };
        assertThrows(OperationCancelledException.class, () -> FormatBenchmark.run(10000, 5, stop));
    }
}
