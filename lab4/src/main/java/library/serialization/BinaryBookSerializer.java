package library.serialization;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;

// jdk сериализует объекты; librarydata явно записывает версию через writeObject
public class BinaryBookSerializer implements Serializer<LibraryData> {
    // расширение используется в диалоге выбора файла
    @Override public String format() { return "bin"; }

    // сначала проверяем данные, затем записываем объект во временный файл
    @Override public void save(LibraryData data, Path file) throws IOException {
        data.validate();
        try {
            FileAccess.write(file, temporary -> {
                try (ObjectOutputStream out = new ObjectOutputStream(Files.newOutputStream(temporary))) {
                    out.writeObject(data);
                }
            });
        } catch (FormatException e) { throw e; }
        catch (IOException e) { throw new FormatException(FormatError.IO_ERROR, "Не удалось сохранить BIN: " + e.getMessage(), e); }
    }

    // сохраняем исходную версию: решение о миграции принимает окно после чтения
    @Override public LibraryData load(Path file) throws IOException {
        try {
            FileAccess.checkSize(file);
            ByteArrayInputStream source = new ByteArrayInputStream(Files.readAllBytes(file));
            try (ObjectInputStream in = new ObjectInputStream(source)) {
                in.setObjectInputFilter(this::filter);
                Object value = in.readObject();
                if (!(value instanceof LibraryData data)) throw damaged("В файле нет библиотеки");
                if (source.available() != 0) throw damaged("После библиотеки есть лишние данные");
                data.validate();
                return data;
            }
        } catch (FormatException e) { throw e; }
        catch (InvalidClassException e) { throw damaged("Несовместимый или запрещённый класс в BIN"); }
        catch (ObjectStreamException | EOFException | ClassNotFoundException e) { throw damaged("Повреждён файл BIN: " + (e.getMessage() == null ? "файл обрезан" : e.getMessage())); }
        catch (IOException e) { throw new FormatException(FormatError.IO_ERROR, "Не удалось прочитать BIN: " + e.getMessage(), e); }
    }

    // разрешаем только классы данных библиотеки и ограничиваем размер графа объектов
    private ObjectInputFilter.Status filter(ObjectInputFilter.FilterInfo info) {
        if (info.depth() > 30 || info.references() > 2_000_000 || info.streamBytes() > FileAccess.MAX_BYTES
                || info.arrayLength() > LibraryData.MAX_BOOKS) return ObjectInputFilter.Status.REJECTED;
        Class<?> type = info.serialClass();
        if (type == null) return ObjectInputFilter.Status.UNDECIDED;
        if (type == LibraryData.class || type == BookData.class || type == BookData[].class
                || type == String.class || type == Integer.class || type == Boolean.class
                || type == Double.class || type == Number.class) return ObjectInputFilter.Status.ALLOWED;
        return ObjectInputFilter.Status.REJECTED;
    }

    // ошибка формата отличается от отсутствующего файла или ошибки доступа
    private FormatException damaged(String text) {
        return new FormatException(FormatError.MALFORMED_FILE, text);
    }
}
