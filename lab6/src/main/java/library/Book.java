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

    private final double rating;
    private final String note;

    public Book(String isbn, String title, String authors, int year, String genre, boolean onLoan, String subtitle) {
        this(isbn, title, authors, year, genre, onLoan, subtitle, 0.0, "");
    }

    // новые поля добавлены в v2 и v3; старые конструкторы сохраняют значения по умолчанию
    public Book(String isbn, String title, String authors, int year, String genre, boolean onLoan,
                String subtitle, double rating, String note) {
        if (!Double.isFinite(rating) || rating < 0 || rating > 5) throw new IllegalArgumentException("Рейтинг должен быть от 0 до 5");
        if (note == null || note.length() > 100000) throw new IllegalArgumentException("Неверная заметка");
        this.rating = rating;
        this.note = note;
        // this указывает на поле объекта, а справа находится параметр конструктора
        this.isbn = isbn;
        this.subtitle = subtitle;
        this.title = title;
        this.authors = authors;
        this.year = year;
        this.genre = genre;
        this.onLoan = onLoan;
    }

    // читаем дополнительные поля без изменения объекта
    public double getRating() { return rating; }
    public String getNote() { return note; }

    // создаём замену того же типа с новыми полями, исходная книга не меняется
    public static Book withDetails(Book book, double rating, String note) {
        if (book instanceof Textbook t) return new Textbook(book.getIsbn(), book.getTitle(), book.getAuthors(), book.getYear(), book.getGenre(), book.isOnLoan(), t.getCourse(), t.getPrintRun(), book.getSubtitle(), rating, note);
        if (book instanceof AntiquarianBook) return new AntiquarianBook(book.getIsbn(), book.getTitle(), book.getAuthors(), book.getYear(), book.getGenre(), book.isOnLoan(), book.getSubtitle(), rating, note);
        return new RegularBook(book.getIsbn(), book.getTitle(), book.getAuthors(), book.getYear(), book.getGenre(), book.isOnLoan(), book.getSubtitle(), rating, note);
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
