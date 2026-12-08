package library;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class DetailsTest {
    @TempDir Path directory;

    // новая форма принимает рейтинг и заметку, сохраняя остальные поля
    @Test void formCreatesNewFields() {
        Book book = BookDialog.createBook("Обычная книга", "1", "Книга", "Автор", "2020", "роман", false, "", "", "", "4,5", "моя заметка");
        assertEquals(4.5, book.getRating());
        assertEquals("моя заметка", book.getNote());
    }

    // неверные рейтинги не попадают в модель
    @Test void invalidRatingsAreRejected() {
        for (double value : new double[]{-1, 6, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> Book.withDetails(new RegularBook("1", "К", "А", 2020, "ж", false, ""), value, ""));
        }
    }

    // экспорт csv не теряет новые поля и сохраняет антикварный тип
    @Test void csvPreservesDetailsAndType() throws Exception {
        ResultArray<Book> rows = new ResultArray<>();
        rows.add(new AntiquarianBook("1", "Книга", "Автор", 1833, "поэзия", false, "", 4.5, "заметка; с кавычкой \""));
        Path file = directory.resolve("new.csv");
        new CsvFile().save(file, rows);
        Book restored = new CsvFile().load(file).getStore().find("Книга");
        assertEquals(4.5, restored.getRating());
        assertEquals(rows.get(0).getNote(), restored.getNote());
        assertInstanceOf(AntiquarianBook.class, restored);
    }
}
