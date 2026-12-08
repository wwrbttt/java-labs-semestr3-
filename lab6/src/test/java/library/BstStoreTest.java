package library;

import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BstStoreTest {
    @Test
    void findsValuesByComparedKey() {
        BstStore<Integer, String> tree = new BstStore<>();
        tree.add(5, "пять");
        tree.add(2, "два");
        tree.add(8, "восемь");
        assertEquals("два", tree.find(2));
        assertNull(tree.find(7));
        assertEquals(3, tree.size());
        assertTrue(tree.validate());
    }

    @Test
    void keepsDifferentValuesWithSameKey() {
        BstStore<String, String> tree = new BstStore<>();
        tree.add("название", "первое издание");
        tree.add("название", "второе издание");
        assertArrayEquals(new Object[]{"первое издание", "второе издание"}, tree.findAll("название").toArray());
        assertTrue(tree.remove("название", "второе издание"));
        assertEquals("первое издание", tree.find("название"));
        assertEquals(1, tree.size());
        assertFalse(tree.remove("название", "нет такого издания"));
        assertTrue(tree.validate());
    }

    @Test
    void removesRootWithTwoChildrenWithoutLosingSuccessorValues() {
        BstStore<Integer, String> tree = new BstStore<>();
        tree.add(5, "корень");
        tree.add(2, "слева");
        tree.add(8, "справа");
        tree.add(6, "преемник");
        tree.add(6, "второй преемник");
        tree.add(7, "потомок преемника");
        assertEquals(1, tree.removeKey(5));
        assertArrayEquals(new Object[]{"слева", "преемник", "второй преемник", "потомок преемника", "справа"}, tree.all().toArray());
        assertEquals(5, tree.size());
        assertTrue(tree.validate());
    }

    @Test
    void removesLeafSingleChildAndLastRoot() {
        BstStore<Integer, Integer> tree = new BstStore<>();
        tree.add(3, 3); tree.add(1, 1); tree.add(2, 2); tree.add(4, 4);
        assertEquals(1, tree.removeKey(4));
        assertEquals(1, tree.removeKey(1));
        assertEquals(1, tree.removeKey(3));
        assertEquals(2, tree.find(2));
        assertEquals(1, tree.removeKey(2));
        assertEquals(0, tree.size());
        assertEquals(-1, tree.snapshot().root);
        assertTrue(tree.validate());
    }

    @Test
    void includesRangeBoundariesAndDuplicateValues() {
        BstStore<Integer, Integer> tree = new BstStore<>();
        for (int i = 0; i < 6; i++) tree.add(i, i);
        tree.add(3, 30);
        assertArrayEquals(new Object[]{2, 3, 30, 4}, tree.range(2, 4).toArray());
        assertTrue(tree.range(9, 10).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> tree.range(4, 2));
    }

    @Test
    void returnsLastKInDescendingKeyOrder() {
        BstStore<Integer, Integer> tree = new BstStore<>();
        for (int i = 0; i < 5; i++) tree.add(i, i);
        assertArrayEquals(new Object[]{4, 3}, tree.last(2).toArray());
        assertEquals(5, tree.last(20).size());
        assertTrue(tree.last(0).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> tree.last(-1));
    }

    @Test
    void movesEditedValueToNewKey() {
        BstStore<String, String> tree = new BstStore<>();
        tree.add("старое", "книга");
        assertTrue(tree.replace("старое", "книга", "новое", "исправленная книга"));
        assertNull(tree.find("старое"));
        assertEquals("исправленная книга", tree.find("новое"));
        assertEquals(1, tree.size());
        assertFalse(tree.replace("нет", "нет", "другое", "значение"));
        assertTrue(tree.validate());
    }

    @Test
    void marksActualSearchPathInIndependentSnapshot() {
        BstStore<Integer, Integer> tree = new BstStore<>();
        tree.add(5, 5); tree.add(2, 2); tree.add(8, 8); tree.add(1, 1);
        tree.find(1);
        TreeSnapshot snapshot = tree.snapshot();
        assertArrayEquals(new Object[]{1, 2, 5, 8}, snapshot.keys);
        assertArrayEquals(new boolean[]{true, true, true, false}, snapshot.visited);
        assertEquals(2, snapshot.root);
        assertEquals(3, snapshot.height);
        tree.add(9, 9);
        assertEquals(4, snapshot.keys.length);
    }

    @Test
    void traversesDeepTreeWithoutRecursiveStackOverflow() {
        BstStore<Integer, Integer> tree = new BstStore<>();
        for (int i = 0; i < 6000; i++) tree.add(i, i);
        assertEquals(6000, tree.all().size());
        assertEquals(6000, tree.snapshot().height);
        assertTrue(tree.validate());
        assertEquals(1, tree.removeKey(0));
    }

    @Test
    void matchesReferenceAfterMixedOperations() {
        BstStore<Integer, Integer> tree = new BstStore<>();
        TreeMap<Integer, Integer> reference = new TreeMap<>();
        Random random = new Random(21);
        for (int i = 0; i < 2000; i++) {
            int key = random.nextInt(300);
            if (random.nextBoolean()) {
                tree.removeKey(key); reference.remove(key);
                tree.add(key, key); reference.put(key, key);
            } else {
                assertEquals(reference.remove(key) == null ? 0 : 1, tree.removeKey(key));
            }
            assertTrue(tree.validate());
        }
        assertArrayEquals(reference.values().toArray(), tree.all().toArray());
    }

    @Test
    void synchronizesParallelWritesAndSnapshots() throws Exception {
        BstStore<Integer, Integer> tree = new BstStore<>();
        CountDownLatch start = new CountDownLatch(1);
        Thread[] threads = new Thread[4];
        for (int t = 0; t < threads.length; t++) {
            int worker = t;
            threads[t] = new Thread(() -> {
                try { start.await(); } catch (InterruptedException e) { throw new RuntimeException(e); }
                for (int i = 0; i < 1000; i++) tree.add(i * 4 + worker, i * 4 + worker);
            });
            threads[t].start();
        }
        start.countDown();
        while (threads[0].isAlive()) {
            TreeSnapshot snapshot = tree.snapshot();
            assertEquals(snapshot.keys.length, snapshot.size);
        }
        for (Thread thread : threads) thread.join();
        assertEquals(4000, tree.size());
        assertTrue(tree.validate());
    }

    @Test
    void rejectsNullKeysAndValuesBeforeChangingStore() {
        BstStore<String, String> tree = new BstStore<>();
        assertThrows(IllegalArgumentException.class, () -> tree.add(null, "книга"));
        assertThrows(IllegalArgumentException.class, () -> tree.add("книга", null));
        assertEquals(0, tree.size());
    }
}
