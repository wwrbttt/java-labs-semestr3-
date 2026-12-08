package library.api;

// пустые поля не ограничивают выборку
public class BookFilter {
    public String title;
    public String author;
    public String genre;
    public String type;
    public Integer year;
    public Boolean onLoan;
}
