package library.serialization;

import java.io.IOException;
import java.nio.file.*;

class FileAccess {
    static final long MAX_BYTES = 128L * 1024 * 1024;

    // записывает временный файл и затем заменяет целевой
    interface Writer { void write(Path temporary) throws IOException; }

    // ограничиваем размер файла до чтения в память
    static void checkSize(Path file) throws IOException {
        long size = Files.size(file);
        if (size == 0) throw new FormatException(FormatError.MALFORMED_FILE, "Файл пуст");
        if (size > MAX_BYTES) throw new FormatException(FormatError.TOO_LARGE, "Размер файла превышает 128 МБ");
    }

    // записывает временный файл и затем заменяет целевой
    static void write(Path file, Writer writer) throws IOException {
        Path target = file.toAbsolutePath();
        Path temporary = Files.createTempFile(target.getParent(), ".library-", ".tmp");
        try {
            // целевой файл заменяется только после полной записи и закрытия временного
            writer.write(temporary);
            checkSize(temporary);
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            // если файловая система не поддерживает атомарное перемещение, используем обычное
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        // временный файл удаляется и при успехе, и при ошибке
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
