package library;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

// проверяем не подписи типов, а наличие интерфейса, по которому работает запрет редактирования
class BookTest {
    @Test
    void regularBookCanBeEdited() {
        Book book = new RegularBook("978-5-17", "Мартин Иден", "Джек Лондон", 1909, "роман", false, "");
        assertInstanceOf(Editable.class, book);
    }

    @Test
    void antiquarianBookCannotBeEdited() {
        Book book = new AntiquarianBook("old-001", "Евгений Онегин", "А. С. Пушкин", 1833, "поэзия", false, "");
        assertFalse(book instanceof Editable);
    }

    @Test
    void textbookCanBeEdited() {
        Book book = new Textbook("978-5-4461", "Java", "Герберт Шилдт", 2021, "учебная литература", true, 2, 1000, "");
        assertInstanceOf(Editable.class, book);
    }
}
