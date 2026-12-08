package library;

// наследуемся от общего родителя, чтобы не получить интерфейс редактирования
// final запрещает создавать наследников этого класса
public final class AntiquarianBook extends Book {
    public AntiquarianBook(String isbn, String title, String authors, int year, String genre, boolean onLoan, String subtitle) {
        super(isbn, title, authors, year, genre, onLoan, subtitle);
    }

    // переопределение: у объекта этого типа таблица получит свою подпись
    @Override
    public String getTypeName() {
        return "Антикварная книга";
    }

    // конструктор текущей версии с рейтингом и заметкой
    public AntiquarianBook(String isbn, String title, String authors, int year, String genre,
                    boolean onLoan, String subtitle, double rating, String note) {
        super(isbn, title, authors, year, genre, onLoan, subtitle, rating, note);
    }
}
