package library.serialization;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;

// java сериализует объекты данных; дерево и элементы окна в файл не попадают
public class BinaryBookSerializer implements Serializer<LibraryData> {
    @Override
    // возвращает расширение двоичного формата
    public String format() { return "bin"; }

    @Override
    // проверяет данные и записывает объект стандартным потоком java
    public void save(LibraryData data, Path file) throws IOException {
        data.validate();
        try {
            FileAccess.write(file, temporary -> {
                try (ObjectOutputStream out = new ObjectOutputStream(new BufferedOutputStream(Files.newOutputStream(temporary)))) {
                    out.writeObject(data);
                }
            });
        } catch (FormatException e) { throw e; }
        catch (IOException e) { throw new FormatException(FormatError.IO_ERROR, "Не удалось сохранить BIN: " + e.getMessage(), e); }
    }

    @Override
    // читает только разрешённые классы и проверяет содержимое восстановленного объекта
    public LibraryData load(Path file) throws IOException {
        try {
            FileAccess.checkSize(file);
            ByteArrayInputStream source = new ByteArrayInputStream(Files.readAllBytes(file));
            try (ObjectInputStream in = new ObjectInputStream(source)) {
                in.setObjectInputFilter(this::filter);
                Object value = in.readObject();
                if (!(value instanceof LibraryData data)) throw damaged("В файле нет данных библиотеки");
                if (source.available() != 0) throw damaged("После объекта есть лишние данные");
                data.validate();
                return data;
            }
        } catch (FormatException e) { throw e; }
        catch (ObjectStreamException | EOFException | ClassNotFoundException e) {
            throw damaged("Неверный или повреждённый BIN: " + (e.getMessage() == null ? "файл обрезан" : e.getMessage()));
        } catch (IOException e) {
            throw new FormatException(FormatError.IO_ERROR, "Не удалось прочитать BIN: " + e.getMessage(), e);
        }
    }

    // при чтении разрешаем только данные библиотеки и необходимые стандартные типы
    private ObjectInputFilter.Status filter(ObjectInputFilter.FilterInfo info) {
        if (info.depth() > 32 || info.references() > 3000000 || info.streamBytes() > FileAccess.MAX_BYTES
                || info.arrayLength() > LibraryData.MAX_BOOKS) return ObjectInputFilter.Status.REJECTED;
        Class<?> type = info.serialClass();
        if (type == null) return ObjectInputFilter.Status.UNDECIDED;
        if (type == LibraryData.class || type == BookData.class || type == BookData[].class
                || type == String.class || type == Integer.class || type == Boolean.class || type == Number.class) {
            return ObjectInputFilter.Status.ALLOWED;
        }
        return ObjectInputFilter.Status.REJECTED;
    }

    // создаёт понятную ошибку неподходящего или повреждённого файла
    private FormatException damaged(String message) { return new FormatException(FormatError.MALFORMED_FILE, message); }
}
