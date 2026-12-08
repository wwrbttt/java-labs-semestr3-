package library;

// наследование даёт обычной книге общие поля и геттеры родителя
// интерфейс отмечает, что приложение разрешает редактировать эту книгу
public class RegularBook extends Book implements Editable {
    public RegularBook(String isbn, String title, String authors, int year, String genre, boolean onLoan, String subtitle) {
        // передаём общие поля конструктору родительского класса
        super(isbn, title, authors, year, genre, onLoan, subtitle);
    }

    // конструктор текущей версии с рейтингом и заметкой
    public RegularBook(String isbn, String title, String authors, int year, String genre,
                    boolean onLoan, String subtitle, double rating, String note) {
        super(isbn, title, authors, year, genre, onLoan, subtitle, rating, note);
    }
}
