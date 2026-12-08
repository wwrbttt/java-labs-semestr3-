package library;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class CsvFile {
    // у всех типов один формат из десяти полей; ненужные поля остаются пустыми
    public static final String HEADER = "type;isbn;title;authors;year;genre;onLoan;course;printRun;subtitle";
    private static final int FIELD_COUNT = 10;
    private static final String EXTENDED_HEADER = HEADER + ";rating;note";

    public LoadResult load(Path path) throws CsvLoadException {
        return load(path, WorkMonitor.NONE);
    }

    public LoadResult load(Path path, WorkMonitor monitor) throws CsvLoadException {
        BstStore<String, Book> store = new BstStore<>();
        ResultArray<CsvLoadException> errors = new ResultArray<>();
        monitor.check();

        // try с ресурсом закроет reader и при успехе, и при исключении
        // читаем построчно в utf-8, чтобы русские буквы не зависели от настроек системы
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            long total = Files.size(path);
            long done = 0;
            monitor.report(0, total);
            String header = reader.readLine();
            // некоторые редакторы добавляют в начало файла невидимый символ bom
            if (header != null && header.startsWith("\uFEFF")) {
                header = header.substring(1);
            }
            // без правильного заголовка нельзя надёжно определить порядок полей
            if (!HEADER.equals(header) && !EXTENDED_HEADER.equals(header)) {
                throw new CsvLoadException(ErrorCode.INVALID_HEADER, 1,
                    "Ожидается заголовок: " + HEADER);
            }

            done = Math.min(total, header.getBytes(StandardCharsets.UTF_8).length + 1);
            monitor.report(done, total);
            String line;
            // заголовок занимает первую строку, первая книга находится во второй
            int lineNumber = 1;
            while ((line = reader.readLine()) != null) {
                monitor.check();
                lineNumber++;
                done = Math.min(total, done + line.getBytes(StandardCharsets.UTF_8).length + 1);
                monitor.report(done, total);
                // пустая строка не содержит книги, но её номер всё равно учитывается
                if (line.isBlank()) {
                    continue;
                }
                try {
                    int expected = EXTENDED_HEADER.equals(header) ? 12 : 10;
                    if (splitLine(line, lineNumber).size() != expected) {
                        throw new CsvLoadException(ErrorCode.WRONG_FIELD_COUNT, lineNumber, "Число полей не соответствует заголовку");
                    }
                    Book book = parseLine(line, lineNumber);
                    store.add(book.getTitle(), book);
                } catch (CsvLoadException e) {
                    // ошибка одной записи сохраняется; цикл переходит к следующей строке
                    errors.add(e);
                }
            }
            monitor.check();
            monitor.report(total, total);
        } catch (IOException e) {
            // ошибка чтения всего файла прерывает загрузку и передаётся в окно приложения
            throw new CsvLoadException(ErrorCode.IO_ERROR, 0,
                "Не удалось прочитать файл: " + e.getMessage());
        }
        return new LoadResult(store, errors);
    }

    public Book parseLine(String line, int lineNumber) throws CsvLoadException {
        // сначала отделяем поля, потом проверяем значения и выбираем класс книги
        ResultArray<String> fields = splitLine(line, lineNumber);
        if (fields.size() != FIELD_COUNT && fields.size() != FIELD_COUNT + 2) {
            throw new CsvLoadException(ErrorCode.WRONG_FIELD_COUNT, lineNumber,
                "Нужно 10 или 12 полей, получено " + fields.size());
        }

        String type = fields.get(0);
        String isbn = fields.get(1);
        String title = fields.get(2);
        String authors = fields.get(3);
        String subtitle = fields.get(9);
        if (isbn.isBlank() || title.isBlank() || authors.isBlank() || fields.get(5).isBlank()) {
            throw new CsvLoadException(ErrorCode.EMPTY_FIELD, lineNumber,
                "ISBN, название, авторы и жанр не должны быть пустыми");
        }
        int year = readNumber(fields.get(4), "год", lineNumber);
        String genre = fields.get(5);
        String loan = fields.get(6);
        // преобразование в boolean вернуло бы false даже для опечатки, поэтому сначала проверяем текст
        if (!loan.equals("true") && !loan.equals("false")) {
            throw new CsvLoadException(ErrorCode.BAD_BOOLEAN, lineNumber,
                "Признак «на руках» должен быть true или false");
        }
        boolean onLoan = Boolean.parseBoolean(loan);

        // общий список хранит ссылки на родителя, но объекты остаются разных классов
        if (type.equals("TEXTBOOK")) {
            int course = readNumber(fields.get(7), "курс", lineNumber);
            int printRun = readNumber(fields.get(8), "тираж", lineNumber);
            return details(new Textbook(isbn, title, authors, year, genre, onLoan, course, printRun, subtitle), fields, lineNumber);
        }
        if (!type.equals("BOOK") && !type.equals("ANTIQUARIAN")) {
            throw new CsvLoadException(ErrorCode.UNKNOWN_TYPE, lineNumber,
                "Неизвестный тип книги: " + type);
        }
        // обычная и антикварная книги не имеют курса и тиража
        if (!fields.get(7).isEmpty() || !fields.get(8).isEmpty()) {
            throw new CsvLoadException(ErrorCode.WRONG_FIELD_COUNT, lineNumber,
                "Курс и тираж заполняются только у учебника");
        }
        if (type.equals("ANTIQUARIAN")) {
            return details(new AntiquarianBook(isbn, title, authors, year, genre, onLoan, subtitle), fields, lineNumber);
        }
        return details(new RegularBook(isbn, title, authors, year, genre, onLoan, subtitle), fields, lineNumber);
    }

    // старые csv получают значения по умолчанию, новые сохраняют рейтинг и заметку
    private Book details(Book book, ResultArray<String> fields, int row) throws CsvLoadException {
        if (fields.size() == FIELD_COUNT) return book;
        try { return Book.withDetails(book, Double.parseDouble(fields.get(10)), fields.get(11)); }
        catch (IllegalArgumentException e) { throw new CsvLoadException(ErrorCode.BAD_NUMBER, row, e.getMessage()); }
    }

    private int readNumber(String value, String name, int lineNumber) throws CsvLoadException {
        // одним методом проверяем год, курс и тираж; название поля попадает в сообщение
        try {
            int number = Integer.parseInt(value);
            if (number < 1) {
                throw new NumberFormatException();
            }
            return number;
        } catch (NumberFormatException e) {
            // сюда попадут буквы, слишком большое число и числа меньше единицы
            throw new CsvLoadException(ErrorCode.BAD_NUMBER, lineNumber,
                "Поле «" + name + "» должно быть положительным целым числом: " + value);
        }
    }

    private ResultArray<String> splitLine(String line, int lineNumber) throws CsvLoadException {
        // простой split по точке с запятой сломал бы название, содержащее такой символ
        ResultArray<String> fields = new ResultArray<>();
        StringBuilder field = new StringBuilder();
        // эти флаги хранят состояние разбора текущего поля
        boolean inQuotes = false;
        boolean quoteClosed = false;

        // разделитель внутри кавычек относится к значению поля
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    // две кавычки внутри поля означают одну кавычку в самом значении
                    field.append('"');
                    // вторую кавычку уже обработали, поэтому пропускаем её
                    i++;
                } else if (inQuotes) {
                    // одиночная кавычка завершает поле, заключённое в кавычки
                    inQuotes = false;
                    quoteClosed = true;
                } else if (field.isEmpty() && !quoteClosed) {
                    // открывающая кавычка допустима только в начале нового поля
                    inQuotes = true;
                } else {
                    throw new CsvLoadException(ErrorCode.MALFORMED_CSV, lineNumber,
                        "Кавычка находится внутри поля без кавычек");
                }
            } else if (c == ';' && !inQuotes) {
                // завершённое поле переносим в список, буфер используем для следующего
                fields.add(field.toString());
                field.setLength(0);
                quoteClosed = false;
            } else if (quoteClosed) {
                // после закрытой кавычки нельзя дописывать обычные символы
                throw new CsvLoadException(ErrorCode.MALFORMED_CSV, lineNumber,
                    "После закрывающей кавычки должен быть разделитель или конец строки");
            } else {
                field.append(c);
            }
        }
        if (inQuotes) {
            throw new CsvLoadException(ErrorCode.MALFORMED_CSV, lineNumber,
                "Кавычка не закрыта");
        }
        // последнее поле добавляем отдельно: после него нет разделителя
        // если строка заканчивается разделителем, это сохранит последнее пустое поле
        fields.add(field.toString());
        return fields;
    }

    public void save(Path path, ResultArray<Book> books) throws IOException {
        // формируем все строки в памяти до открытия файла для записи
        boolean extended = false;
        for (int i = 0; i < books.size(); i++) {
            if (books.get(i).getRating() != 0 || !books.get(i).getNote().isEmpty()) extended = true;
        }
        StringBuilder content = new StringBuilder(extended ? EXTENDED_HEADER : HEADER).append(System.lineSeparator());
        for (int row = 0; row < books.size(); row++) {
            Book book = books.get(row);
            String type = "BOOK";
            String course = "";
            String printRun = "";
            // instanceof определяет реальный класс объекта по ссылке типа родителя
            if (book instanceof AntiquarianBook) {
                type = "ANTIQUARIAN";
            } else if (book instanceof Textbook textbook) {
                // переменная textbook уже имеет нужный тип, отдельное приведение не требуется
                type = "TEXTBOOK";
                course = String.valueOf(textbook.getCourse());
                printRun = String.valueOf(textbook.getPrintRun());
            }
            String[] fields = {type, book.getIsbn(), book.getTitle(), book.getAuthors(),
                String.valueOf(book.getYear()), book.getGenre(),
                String.valueOf(book.isOnLoan()), course, printRun, book.getSubtitle()};
            if (extended) {
                String[] all = new String[12];
                System.arraycopy(fields, 0, all, 0, fields.length);
                all[10] = String.valueOf(book.getRating()); all[11] = book.getNote(); fields = all;
            }
            for (int i = 0; i < fields.length; i++) {
                fields[i] = escape(fields[i]);
            }
            content.append(String.join(";", fields)).append(System.lineSeparator());
        }
        // если проверка значения выше завершится ошибкой, существующий файл ещё не затронут
        // ошибка во время самой записи всё ещё возможна, например при нехватке места
        Files.writeString(path, content.toString(), StandardCharsets.UTF_8);
    }

    private String escape(String value) throws IOException {
        // формат рассчитан на одну книгу в одной строке файла
        if (value.contains("\n") || value.contains("\r")) {
            throw new IOException("Перевод строки внутри поля CSV не поддерживается");
        }
        // поля с разделителем или кавычкой заключаем в кавычки, внутренние кавычки удваиваем
        if (value.contains(";") || value.contains("\"")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
