package library.serialization;

import java.io.IOException;
import java.nio.file.Path;

// окно и тесты используют один контракт для разных форматов
public interface Serializer<T> {
    // один интерфейс позволяет окну одинаково работать с json и bin
    String format();
    // сохраняет данные по указанному пути
    void save(T data, Path file) throws IOException;
    // читает файл и возвращает данные библиотеки
    T load(Path file) throws IOException;
}
