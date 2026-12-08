package library;

public class BookGenerator {
    public static Book create(int index) {
        String number = String.format("%06d", index + 1);
        String isbn = "gen-" + number;
        String title = "Книга " + number;
        String author = "Автор " + (index % 50 + 1);
        String subtitle = "издание " + (index + 1);
        if (index % 3 == 0) return new AntiquarianBook(isbn, title, author, 1830 + index % 90, "классика", false, subtitle);
        if (index % 3 == 1) return new Textbook(isbn, title, author, 2000 + index % 25, "учебник", false, index % 6 + 1, 1000 + index % 5000, subtitle);
        return new RegularBook(isbn, title, author, 1950 + index % 75, "роман", index % 2 == 0, subtitle);
    }

    public static int[] shuffledOrder(int count) {
        int[] order = new int[count];
        for (int i = 0; i < count; i++) order[i] = i;
        // перемешивание фишера — йетса не использует готовую коллекцию
        for (int i = count - 1; i > 0; i--) {
            int j = (int) (Math.random() * (i + 1));
            int temporary = order[i]; order[i] = order[j]; order[j] = temporary;
        }
        return order;
    }

    public static BstStore<String, Book> generate(int count, WorkMonitor monitor) {
        if (count < 0) throw new IllegalArgumentException("Число книг не должно быть отрицательным");
        monitor.check();
        int[] order = shuffledOrder(count);
        BstStore<String, Book> tree = new BstStore<>();
        monitor.report(0, count);
        for (int i = 0; i < count; i++) {
            monitor.check();
            Book book = create(order[i]);
            tree.add(book.getTitle(), book);
            monitor.report(i + 1, count);
        }
        return tree;
    }
}
