package library;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

// проверяем создание и валидацию книги отдельно от элементов окна
class BookDialogTest {
    @Test
    void createsOrdinaryBookFromForm() {
        Book book = BookDialog.createBook("Обычная книга", " 978-5 ", " Книга ", " Автор ",
            "2020", " роман ", false, "", "", " история писателя ");
        assertInstanceOf(RegularBook.class, book);
        assertEquals("978-5", book.getIsbn());
        assertEquals("Книга", book.getTitle());
        assertEquals("история писателя", book.getSubtitle());
    }

    @Test
    void createsTextbookFromForm() {
        Textbook book = (Textbook) BookDialog.createBook("Учебник", "1", "Java", "Автор",
            "2021", "учебник", true, "2", "1000", "");
        assertEquals(2, book.getCourse());
        assertEquals(1000, book.getPrintRun());
        assertEquals("", book.getSubtitle());
    }

    // один тест запускается для каждого значения, включая число за пределами int
    @ParameterizedTest
    @ValueSource(strings = {"", " ", "abc", "0", "-1", "2147483648"})
    void rejectsIncorrectYear(String year) {
        assertThrows(IllegalArgumentException.class, () ->
            BookDialog.createBook("Обычная книга", "1", "Книга", "Автор", year, "роман", false, "", "", ""));
    }

    @Test
    void rejectsEmptyTitle() {
        assertThrows(IllegalArgumentException.class, () ->
            BookDialog.createBook("Обычная книга", "1", " ", "Автор", "2020", "роман", false, "", "", ""));
    }

    @Test
    void rejectsIncorrectTextbookCourse() {
        assertThrows(IllegalArgumentException.class, () ->
            BookDialog.createBook("Учебник", "1", "Java", "Автор", "2020", "учебник", false, "0", "1000", ""));
    }

    @Test
    void doesNotCreateAntiquarianBookThroughForm() {
        assertThrows(IllegalArgumentException.class, () ->
            BookDialog.createBook("Антикварная книга", "1", "Книга", "Автор", "2020", "роман", false, "", "", ""));
    }
}
