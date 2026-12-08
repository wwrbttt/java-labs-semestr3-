package library;

// обычное двоичное дерево: меньшие ключи слева, большие справа
public class BstStore<K extends Comparable<K>, T> implements EntityStore<K, T> {
    private static class Entry<T> {
        T value;
        Entry<T> next;
        Entry(T value) { this.value = value; }
    }

    private static class Node<K, T> {
        K key;
        Entry<T> first;
        Node<K, T> left, right, parent;
        int count = 1;
        int index;
        long mark;
        Node(K key, T value, Node<K, T> parent) {
            this.key = key; first = new Entry<>(value); this.parent = parent;
        }
    }

    private Node<K, T> root;
    private int size;
    private int nodes;
    private long operation;
    private boolean protectedWrites;

    public BstStore() { this(true); }

    // false используется только в отдельном эксперименте с гонкой
    public BstStore(boolean protectedWrites) { this.protectedWrites = protectedWrites; }

    @Override
    public void add(K key, T value) {
        check(key, value);
        if (protectedWrites) {
            synchronized (this) { insert(key, value); }
        } else {
            insert(key, value);
        }
    }

    private void check(K key, T value) {
        if (key == null || value == null) throw new IllegalArgumentException("Ключ и значение не должны быть null");
    }

    private void insert(K key, T value) {
        operation++;
        if (root == null) {
            root = new Node<>(key, value, null);
            root.mark = operation; size++; nodes++;
            return;
        }
        Node<K, T> current = root;
        while (true) {
            current.mark = operation;
            int comparison = key.compareTo(current.key);
            if (comparison == 0) {
                // совпадающее название не заменяет книгу: добавляем своё связанное вхождение
                Entry<T> entry = current.first;
                while (entry.next != null) entry = entry.next;
                entry.next = new Entry<>(value);
                current.count++; size++;
                return;
            }
            Node<K, T> next = comparison < 0 ? current.left : current.right;
            if (next == null) {
                Node<K, T> created = new Node<>(key, value, current);
                created.mark = operation;
                if (comparison < 0) current.left = created;
                else current.right = created;
                size++; nodes++;
                return;
            }
            current = next;
        }
    }

    private Node<K, T> locate(K key) {
        if (key == null) throw new IllegalArgumentException("Ключ не должен быть null");
        Node<K, T> current = root;
        while (current != null) {
            current.mark = operation;
            int comparison = key.compareTo(current.key);
            if (comparison == 0) return current;
            current = comparison < 0 ? current.left : current.right;
        }
        return null;
    }

    @Override
    public synchronized T find(K key) {
        operation++;
        Node<K, T> node = locate(key);
        return node == null ? null : node.first.value;
    }

    @Override
    public synchronized ResultArray<T> findAll(K key) {
        operation++;
        ResultArray<T> result = new ResultArray<>();
        append(result, locate(key), Integer.MAX_VALUE);
        return result;
    }

    private void append(ResultArray<T> result, Node<K, T> node, int limit) {
        if (node == null) return;
        for (Entry<T> entry = node.first; entry != null && result.size() < limit; entry = entry.next) {
            result.add(entry.value);
        }
    }

    @Override
    public synchronized boolean remove(K key, T value) {
        operation++;
        Node<K, T> node = locate(key);
        if (node == null) return false;
        Entry<T> previous = null;
        Entry<T> entry = node.first;
        while (entry != null && !entry.value.equals(value)) { previous = entry; entry = entry.next; }
        if (entry == null) return false;
        if (node.count == 1) unlink(node);
        else {
            if (previous == null) node.first = entry.next;
            else previous.next = entry.next;
            node.count--;
        }
        size--;
        return true;
    }

    @Override
    public synchronized int removeKey(K key) {
        operation++;
        Node<K, T> node = locate(key);
        if (node == null) return 0;
        int removed = node.count;
        unlink(node); size -= removed;
        return removed;
    }

    private void unlink(Node<K, T> node) {
        if (node.left != null && node.right != null) {
            // берём наименьший ключ справа; переносим весь набор совпадающих книг
            Node<K, T> successor = node.right;
            while (successor.left != null) { successor.mark = operation; successor = successor.left; }
            successor.mark = operation;
            node.key = successor.key; node.first = successor.first; node.count = successor.count;
            node = successor;
        }
        // теперь у удаляемого узла не больше одного потомка
        Node<K, T> child = node.left != null ? node.left : node.right;
        if (child != null) child.parent = node.parent;
        if (node.parent == null) root = child;
        else if (node.parent.left == node) node.parent.left = child;
        else node.parent.right = child;
        nodes--;
    }

    @Override
    public synchronized boolean replace(K oldKey, T oldValue, K newKey, T newValue) {
        check(newKey, newValue);
        if (!remove(oldKey, oldValue)) return false;
        insert(newKey, newValue);
        return true;
    }

    @Override
    public synchronized int size() { return size; }

    private Node<K, T> firstNode() {
        Node<K, T> node = root;
        while (node != null && node.left != null) node = node.left;
        return node;
    }

    private Node<K, T> nextNode(Node<K, T> node, boolean mark) {
        if (node.right != null) {
            node = node.right;
            if (mark) node.mark = operation;
            while (node.left != null) {
                node = node.left;
                if (mark) node.mark = operation;
            }
            return node;
        }
        while (node.parent != null && node == node.parent.right) {
            node = node.parent;
            if (mark) node.mark = operation;
        }
        if (mark && node.parent != null) node.parent.mark = operation;
        return node.parent;
    }

    @Override
    public synchronized ResultArray<T> all() {
        ResultArray<T> result = new ResultArray<>();
        for (Node<K, T> node = firstNode(); node != null; node = nextNode(node, false)) {
            append(result, node, Integer.MAX_VALUE);
        }
        return result;
    }

    public synchronized ResultArray<T> preOrder() {
        ResultArray<T> result = new ResultArray<>();
        ResultArray<Node<K, T>> stack = new ResultArray<>();
        if (root != null) stack.add(root);
        while (!stack.isEmpty()) {
            Node<K, T> node = stack.pop();
            append(result, node, Integer.MAX_VALUE);
            if (node.right != null) stack.add(node.right);
            if (node.left != null) stack.add(node.left);
        }
        return result;
    }

    @Override
    public synchronized ResultArray<T> range(K from, K to) {
        if (from == null || to == null || from.compareTo(to) > 0) {
            throw new IllegalArgumentException("Начало диапазона должно быть не больше конца");
        }
        operation++;
        Node<K, T> node = root;
        Node<K, T> lower = null;
        while (node != null) {
            node.mark = operation;
            if (node.key.compareTo(from) >= 0) { lower = node; node = node.left; }
            else node = node.right;
        }
        ResultArray<T> result = new ResultArray<>();
        while (lower != null && lower.key.compareTo(to) <= 0) {
            lower.mark = operation;
            append(result, lower, Integer.MAX_VALUE);
            lower = nextNode(lower, true);
        }
        return result;
    }

    @Override
    public synchronized ResultArray<T> last(int count) {
        if (count < 0) throw new IllegalArgumentException("K не должно быть отрицательным");
        operation++;
        ResultArray<T> result = new ResultArray<>();
        if (count == 0) return result;
        Node<K, T> node = root;
        while (node != null && node.right != null) { node.mark = operation; node = node.right; }
        while (node != null && result.size() < count) {
            node.mark = operation;
            append(result, node, count);
            if (result.size() == count) break;
            if (node.left != null) {
                node = node.left;
                while (node.right != null) { node.mark = operation; node = node.right; }
            } else {
                while (node.parent != null && node == node.parent.left) { node = node.parent; node.mark = operation; }
                node = node.parent;
            }
        }
        return result;
    }

    public synchronized TreeSnapshot snapshot() {
        int actualNodes = 0;
        for (Node<K, T> node = firstNode(); node != null; node = nextNode(node, false)) node.index = actualNodes++;
        TreeSnapshot result = new TreeSnapshot(actualNodes);
        if (root == null) return result;
        result.root = root.index;
        ResultArray<Node<K, T>> queue = new ResultArray<>();
        queue.add(root);
        // обход по уровням вычисляет глубины за o(n), без рекурсии и подъёмов от каждого узла
        for (int i = 0; i < queue.size(); i++) {
            Node<K, T> node = queue.get(i);
            int index = node.index;
            result.keys[index] = node.key; result.counts[index] = node.count;
            result.left[index] = node.left == null ? -1 : node.left.index;
            result.right[index] = node.right == null ? -1 : node.right.index;
            result.parent[index] = node.parent == null ? -1 : node.parent.index;
            result.depth[index] = node.parent == null ? 0 : result.depth[node.parent.index] + 1;
            result.visited[index] = node.mark == operation;
            result.height = Math.max(result.height, result.depth[index] + 1);
            result.size += node.count;
            if (node.left != null) queue.add(node.left);
            if (node.right != null) queue.add(node.right);
        }
        return result;
    }

    public synchronized boolean validate() {
        int foundNodes = 0, foundValues = 0;
        Node<K, T> previous = null;
        if (root != null && root.parent != null) return false;
        for (Node<K, T> node = firstNode(); node != null; node = nextNode(node, false)) {
            if (previous != null && previous.key.compareTo(node.key) >= 0) return false;
            if (node.left != null && node.left.parent != node) return false;
            if (node.right != null && node.right.parent != node) return false;
            int entries = 0;
            for (Entry<T> entry = node.first; entry != null; entry = entry.next) entries++;
            if (entries != node.count) return false;
            foundValues += entries; foundNodes++; previous = node;
        }
        return foundValues == size && foundNodes == nodes;
    }
}
