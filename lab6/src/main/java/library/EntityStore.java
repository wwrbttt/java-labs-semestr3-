package library;

// k — сравнимый ключ, t — тип хранимого объекта
public interface EntityStore<K extends Comparable<K>, T> {
    void add(K key, T value);
    T find(K key);
    ResultArray<T> findAll(K key);
    boolean remove(K key, T value);
    int removeKey(K key);
    boolean replace(K oldKey, T oldValue, K newKey, T newValue);
    int size();
    ResultArray<T> all();
    ResultArray<T> range(K from, K to);
    ResultArray<T> last(int count);
}
