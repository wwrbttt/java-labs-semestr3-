package library.experiments;

import library.OperationCancelledException;
import library.WorkMonitor;
import library.BstStore;
import java.lang.reflect.Field;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExperimentsTest {
    @Test
    void comparesSameFiveOperationsOnBothStores() {
        ExperimentResult result = BenchmarkRunner.run(new int[]{40, 100}, 2, WorkMonitor.NONE);
        assertEquals(21, result.csv().lines().count());
        assertTrue(result.csv().contains("BST"));
        assertTrue(result.csv().contains("TreeMap"));
        assertTrue(result.text().contains("Диапазон"));
    }

    @Test
    void parallelProtectedStoreKeepsEveryRecord() {
        ExperimentResult result = RaceRunner.run(600, 4, WorkMonitor.NONE);
        assertTrue(result.text().contains("Защищённая: 600 из 600, структура корректна: да"));
        assertTrue(result.csv().contains("protected;600;600;true"));
    }

    @Test
    void countsReachableRecordsWhenBookkeepingCounterIsDamaged() throws Exception {
        BstStore<Integer, Integer> tree = new BstStore<>();
        tree.add(1, 1); tree.add(2, 2);
        Field counter = BstStore.class.getDeclaredField("size");
        counter.setAccessible(true); counter.setInt(tree, 99);
        assertEquals(2, RaceRunner.actualCount(tree));
    }

    @Test
    void cancelsExperimentsBeforeStartingWorkers() {
        WorkMonitor monitor = new WorkMonitor() {
            public void report(long done, long total) { }
            public boolean shouldStop() { return true; }
        };
        assertThrows(OperationCancelledException.class, () -> RaceRunner.run(600, 4, monitor));
        assertThrows(OperationCancelledException.class, () -> BenchmarkRunner.run(new int[]{40}, 1, monitor));
    }
}
