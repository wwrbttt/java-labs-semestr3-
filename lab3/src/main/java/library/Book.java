package library;

// общий родитель хранит поля, которые есть у каждого типа книги
// разрешение на редактирование задаётся отдельно, через интерфейс
public class Book {
    // поля закрыты от прямого доступа
    // при редактировании в списке заменяется целый объект, поэтому сеттеры не нужны
    private final String isbn;
    private final String title;
    private String subtitle;
    private final String authors;
    private final int year;
    private final String genre;
    private final boolean onLoan;

    public Book(String isbn, String title, String authors, int year, String genre, boolean onLoan, String subtitle) {
        // this указывает на поле объекта, а справа находится параметр конструктора
        this.isbn = isbn;
        this.subtitle = subtitle;
        this.title = title;
        this.authors = authors;
        this.year = year;
        this.genre = genre;
        this.onLoan = onLoan;
    }

    // геттеры позволяют таблице, форме и записи в файл читать закрытые поля
    public String getIsbn() {
        return isbn;
    }

    public String getSubtitle() {
        return subtitle;
    }

    public String getTitle() {
        return title;
    }

    public String getAuthors() {
        return authors;
    }

    public int getYear() {
        return year;
    }

    public String getGenre() {
        return genre;
    }

    // true означает, что книга выдана читателю, false — что она в библиотеке
    public boolean isOnLoan() {
        return onLoan;
    }

    // производные классы могут переопределить подпись типа для таблицы
    public String getTypeName() {
        return "Обычная книга";
    }
}
