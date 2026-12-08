package library;

// временный массив для результатов операций; основное хранилище — дерево
public class ResultArray<T> {
    private Object[] data = new Object[8];
    private int size;

    public void add(T value) {
        if (size == data.length) {
            Object[] bigger = new Object[data.length * 2];
            System.arraycopy(data, 0, bigger, 0, size);
            data = bigger;
        }
        data[size++] = value;
    }

    @SuppressWarnings("unchecked")
    public T get(int index) {
        if (index < 0 || index >= size) throw new IndexOutOfBoundsException(index);
        // массив содержит только значения типа t, добавленные через add
        return (T) data[index];
    }

    public T pop() {
        T value = get(size - 1);
        data[--size] = null;
        return value;
    }

    public int size() { return size; }
    public boolean isEmpty() { return size == 0; }
    public T getFirst() { return get(0); }

    public Object[] toArray() {
        Object[] copy = new Object[size];
        System.arraycopy(data, 0, copy, 0, size);
        return copy;
    }

    @SafeVarargs
    public static <T> ResultArray<T> of(T... values) {
        ResultArray<T> result = new ResultArray<>();
        for (T value : values) result.add(value);
        return result;
    }
}
