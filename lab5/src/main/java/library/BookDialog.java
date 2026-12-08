package library;

import java.util.Optional;
import javafx.event.ActionEvent;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

public class BookDialog {
    // null означает добавление, существующая книга — редактирование
    // optional содержит новую книгу при сохранении и пуст при отмене
    public Optional<Book> show(Window owner, Book existing) {
        // повторная проверка защищает запрет даже при вызове формы без кнопки таблицы
        if (existing != null && !(existing instanceof Editable)) {
            throw new IllegalArgumentException("Эту книгу нельзя изменять");
        }

        // параметр типа означает, что результатом диалога будет объект книги
        Dialog<Book> dialog = new Dialog<>();
        // привязываем диалог к главному окну приложения
        dialog.initOwner(owner);
        dialog.setTitle(existing == null ? "Добавить книгу" : "Изменить книгу");
        dialog.setHeaderText(existing == null ? "Новая книга" : existing.getTitle());
        dialog.setResizable(true);

        ComboBox<String> type = new ComboBox<>();
        // антикварные книги по условию появляются только из файла
        type.getItems().addAll("Обычная книга", "Учебник");
        type.setValue(existing instanceof Textbook ? "Учебник" : "Обычная книга");
        // при редактировании меняются поля, но сохраняется исходный тип книги
        type.setDisable(existing != null);
        type.setMaxWidth(Double.MAX_VALUE);

        TextField isbn = new TextField();
        // isbn служит адресом записи в api и после создания не меняется
        isbn.setDisable(existing != null);
        TextField title = new TextField();
        TextField subtitle = new TextField();
        TextField authors = new TextField();
        TextField year = new TextField();
        TextField genre = new TextField();
        CheckBox onLoan = new CheckBox("Книга на руках");
        TextField course = new TextField();
        TextField printRun = new TextField();
        TextField rating = new TextField("0.0");
        TextField note = new TextField();
        Label error = new Label();
        error.setStyle("-fx-text-fill: #b3261e;");
        error.setWrapText(true);
        error.setMaxWidth(370);

        // для редактирования переносим значения выбранной книги в поля формы
        if (existing != null) {
            rating.setText(String.valueOf(existing.getRating()));
            note.setText(existing.getNote());
            isbn.setText(existing.getIsbn());
            subtitle.setText(existing.getSubtitle());
            title.setText(existing.getTitle());
            authors.setText(existing.getAuthors());
            year.setText(String.valueOf(existing.getYear()));
            genre.setText(existing.getGenre());
            onLoan.setSelected(existing.isOnLoan());
            if (existing instanceof Textbook textbook) {
                course.setText(String.valueOf(textbook.getCourse()));
                printRun.setText(String.valueOf(textbook.getPrintRun()));
            }
        }

        course.setDisable(!type.getValue().equals("Учебник"));
        printRun.setDisable(!type.getValue().equals("Учебник"));
        // слушатель вызывается при смене типа и включает дополнительные поля учебника
        // параметры перед стрелкой — изменившееся свойство, старое и новое значения
        type.valueProperty().addListener((observable, oldValue, newValue) -> {
            course.setDisable(!newValue.equals("Учебник"));
            printRun.setDisable(!newValue.equals("Учебник"));
        });

        // сетка размещает подписи в первом столбце, поля ввода — во втором
        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        grid.setPrefWidth(460);
        addField(grid, 0, "Тип", type);
        addField(grid, 1, "ISBN", isbn);
        addField(grid, 2, "Название", title);
        addField(grid, 3, "Авторы", authors);
        addField(grid, 4, "Год", year);
        addField(grid, 5, "Жанр", genre);
        grid.add(onLoan, 1, 6);
        addField(grid, 7, "Курс", course);
        addField(grid, 8, "Тираж", printRun);
        addField(grid, 9, "Подзаголовок", subtitle);
        addField(grid, 10, "Рейтинг от 0 до 5", rating);
        addField(grid, 11, "Заметка", note);
        grid.add(error, 0, 12, 2, 1);
        dialog.getDialogPane().setContent(grid);

        ButtonType save = new ButtonType("Сохранить", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType("Отмена", ButtonBar.ButtonData.CANCEL_CLOSE);
        dialog.getDialogPane().getButtonTypes().addAll(save, cancel);
        // получаем настоящую кнопку диалога по её описанию
        Node saveButton = dialog.getDialogPane().lookupButton(save);
        // фильтр проверяет данные раньше стандартного закрытия окна по кнопке
        saveButton.addEventFilter(ActionEvent.ACTION, event -> {
            try {
                // пробуем создать книгу для проверки; результат пока не добавляется в список
                createBook(type.getValue(), isbn.getText(), title.getText(), authors.getText(),
                    year.getText(), genre.getText(), onLoan.isSelected(), course.getText(),
                    printRun.getText(), subtitle.getText(), rating.getText(), note.getText());
            } catch (IllegalArgumentException e) {
                error.setText(e.getMessage());
                // поглощаем событие, чтобы форма осталась открытой для исправления данных
                event.consume();
            }
        });
        // после успешной проверки превращаем нажатую кнопку в результат диалога
        dialog.setResultConverter(button -> {
            if (button != save) {
                // отмена не создаёт книгу и не меняет исходный объект
                return null;
            }
            return createBook(type.getValue(), isbn.getText(), title.getText(), authors.getText(),
                year.getText(), genre.getText(), onLoan.isSelected(), course.getText(),
                printRun.getText(), subtitle.getText(), rating.getText(), note.getText());
        });
        // ожидаем закрытия диалога; его элементы при этом продолжают реагировать на ввод
        return dialog.showAndWait();
    }

    private void addField(GridPane grid, int row, String name, Node field) {
        // маленький общий метод убирает повторение кода для каждой пары подпись-поле
        Label label = new Label(name);
        label.setLabelFor(field);
        grid.add(label, 0, row);
        grid.add(field, 1, row);
    }

    // здесь только проверка и создание объекта, поэтому метод можно тестировать без окна
    // доступ в пределах пакета позволяет тестам вызывать его напрямую
    static Book createBook(String type, String isbn, String title, String authors, String year,
                           String genre, boolean onLoan, String course, String printRun, String subtitle) {
        if (!"Обычная книга".equals(type) && !"Учебник".equals(type)) {
            throw new IllegalArgumentException("Через форму можно создать только обычную книгу или учебник");
        }
        // проверка считает пустой и строку из одних пробельных символов
        if (isbn.isBlank() || title.isBlank() || authors.isBlank() || genre.isBlank()) {
            throw new IllegalArgumentException("Заполните ISBN, название, авторов и жанр");
        }
        // trim удаляет случайные пробелы по краям введённых значений
        int bookYear = positiveNumber(year, "год");
        if (type.equals("Учебник")) {
            return new Textbook(isbn.trim(), title.trim(), authors.trim(), bookYear, genre.trim(),
                onLoan, positiveNumber(course, "курс"), positiveNumber(printRun, "тираж"), subtitle.trim());
        }
        return new RegularBook(isbn.trim(), title.trim(), authors.trim(), bookYear, genre.trim(), onLoan, subtitle.trim());
    }

    // проверяем новые поля формы и создаём объект того же типа
    static Book createBook(String type, String isbn, String title, String authors, String year,
                           String genre, boolean onLoan, String course, String printRun, String subtitle,
                           String rating, String note) {
        double value;
        try { value = Double.parseDouble(rating.trim().replace(',', '.')); }
        catch (NumberFormatException e) { throw new IllegalArgumentException("Рейтинг должен быть числом от 0 до 5"); }
        Book book = createBook(type, isbn, title, authors, year, genre, onLoan, course, printRun, subtitle);
        return Book.withDetails(book, value, note);
    }

    private static int positiveNumber(String value, String name) {
        // преобразование текста в int может завершиться ошибкой, которую поясняем в форме
        try {
            int number = Integer.parseInt(value.trim());
            if (number < 1) {
                throw new NumberFormatException();
            }
            return number;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Поле «" + name + "» должно быть положительным целым числом");
        }
    }
}
