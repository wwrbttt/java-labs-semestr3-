package library;

// учебник наследует общие поля и разрешение на редактирование обычной книги
// курс и тираж существуют только у учебника
public class Textbook extends RegularBook {
    private final int course;
    private final int printRun;

    public Textbook(String isbn, String title, String authors, int year, String genre,
                    boolean onLoan, int course, int printRun, String subtitle) {
        // сначала создаём общую часть книги, затем заполняем дополнительные поля
        super(isbn, title, authors, year, genre, onLoan, subtitle);
        this.course = course;
        this.printRun = printRun;
    }

    public int getCourse() {
        return course;
    }

    public int getPrintRun() {
        return printRun;
    }

    // одна и та же операция возвращает разные подписи у разных типов книг
    @Override
    public String getTypeName() {
        return "Учебник";
    }
}
