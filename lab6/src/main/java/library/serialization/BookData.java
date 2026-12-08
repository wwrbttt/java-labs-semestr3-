package library.serialization;

import java.io.Serializable;
import com.fasterxml.jackson.annotation.JsonInclude;

import library.*;

// отдельная запись файла: jackson заполняет поля, а модель книги остаётся прежней
public class BookData implements Serializable {
    private static final long serialVersionUID = 1L;
    public String type;
    public String isbn;
    public String title;
    public String authors;
    public Integer year;
    public String genre;
    public Boolean onLoan;
    public Integer course;
    public Integer printRun;
    public String subtitle;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public Double rating;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public String note;

    // переносим поля книги в запись для файла и сохраняем её тип
    public static BookData fromBook(Book book) {
        BookData data = new BookData();
        data.type = "BOOK";
        if (book instanceof AntiquarianBook) data.type = "ANTIQUARIAN";
        // у учебника есть дополнительные поля, которых нет у других книг
        if (book instanceof Textbook textbook) {
            data.type = "TEXTBOOK";
            data.course = textbook.getCourse();
            data.printRun = textbook.getPrintRun();
        }
        data.isbn = book.getIsbn(); data.title = book.getTitle();
        data.authors = book.getAuthors(); data.year = book.getYear();
        data.genre = book.getGenre(); data.onLoan = book.isOnLoan();
        data.subtitle = book.getSubtitle();
        data.rating = book.getRating(); data.note = book.getNote();
        return data;
    }

    // проверяем обязательные поля и ограничения для каждого типа книги
    public void validate(int row) throws FormatException {
        validate(row, LibraryData.VERSION);
    }

    // у каждой версии свой набор полей; пропущенные новые значения считаются ошибкой
    public void validate(int row, int version) throws FormatException {
        text(type, "тип", row, false); text(isbn, "ISBN", row, false);
        text(title, "название", row, false); text(authors, "авторы", row, false);
        text(genre, "жанр", row, false); text(subtitle, "подзаголовок", row, true);
        if (version == 1 && (rating != null || note != null)) invalid(row, "версия 1 не содержит рейтинг и заметку");
        if (version == 2 && note != null) invalid(row, "версия 2 не содержит заметку");
        if (version >= 2 && (rating == null || !Double.isFinite(rating) || rating < 0 || rating > 5)) {
            invalid(row, "рейтинг должен быть числом от 0 до 5");
        }
        if (version >= 3) text(note, "заметка", row, true);
        if (year == null || year < 1) invalid(row, "год должен быть положительным целым числом");
        if (onLoan == null) invalid(row, "не указан признак «на руках»");
        if (!type.equals("BOOK") && !type.equals("ANTIQUARIAN") && !type.equals("TEXTBOOK")) {
            invalid(row, "неизвестный тип книги: " + type);
        }
        if (type.equals("TEXTBOOK")) {
            if (course == null || course < 1 || printRun == null || printRun < 1) {
                invalid(row, "у учебника курс и тираж должны быть положительными");
            }
        } else if (course != null || printRun != null) {
            invalid(row, "курс и тираж могут быть только у учебника");
        }
    }

    // проверяет заполнение, длину и корректность текста
    private void text(String value, String field, int row, boolean emptyAllowed) throws FormatException {
        if (value == null || (!emptyAllowed && value.isBlank())) invalid(row, "не заполнено поле «" + field + "»");
        if (value.length() > 100000) invalid(row, "слишком длинное поле «" + field + "»");
        // символы вне основной таблицы unicode записываются парой char
        // неполную пару нельзя без потерь перевести в utf-8
        for (int i = 0; i < value.length(); i++) {
            char letter = value.charAt(i);
            if (Character.isHighSurrogate(letter)) {
                if (i + 1 >= value.length() || !Character.isLowSurrogate(value.charAt(i + 1))) {
                    invalid(row, "повреждён unicode в поле «" + field + "»");
                }
                i++;
            } else if (Character.isLowSurrogate(letter)) {
                invalid(row, "повреждён unicode в поле «" + field + "»");
            }
        }
    }

    // создаёт ошибку данных с номером книги
    private void invalid(int row, String message) throws FormatException {
        throw new FormatException(FormatError.INVALID_DATA, "Книга " + row + ": " + message);
    }

    // по сохранённой метке создаём объект нужного класса
    public Book toBook() {
        if (type.equals("TEXTBOOK")) {
            return new Textbook(isbn, title, authors, year, genre, onLoan, course, printRun, subtitle, rating, note);
        }
        if (type.equals("ANTIQUARIAN")) {
            return new AntiquarianBook(isbn, title, authors, year, genre, onLoan, subtitle, rating, note);
        }
        return new RegularBook(isbn, title, authors, year, genre, onLoan, subtitle, rating, note);
    }
}
