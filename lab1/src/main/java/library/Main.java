package library;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javafx.application.Application;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

// наследование от application даёт жизненный цикл приложения javafx
public class Main extends Application {
    // наблюдаемый список сообщает таблице о добавлении, удалении и замене элементов
    private final ObservableList<Book> books = FXCollections.observableArrayList();
    private final TableView<Book> table = new TableView<>(books);
    private final CsvFile csv = new CsvFile();
    private final Button loadButton = new Button("Загрузить CSV");
    private final Button saveButton = new Button("Сохранить CSV");
    private final Button addButton = new Button("Добавить");
    private final Button editButton = new Button("Изменить");
    private final Label status = new Label("Загрузите CSV или добавьте книгу");
    private Stage window;
    // флаг показывает, что сейчас выполняется загрузка или сохранение
    private boolean busy;

    @Override
    public void start(Stage stage) {
        // javafx вызывает start в потоке интерфейса; stage — главное окно
        window = stage;
        stage.setTitle("Электронная библиотека — вариант 1");
        setupTable();

        Label title = new Label("Электронная библиотека");
        title.setStyle("-fx-font-size: 22px; -fx-font-weight: bold;");
        Label hint = new Label("Обычные книги и учебники можно изменять. Антикварные книги — только для чтения.");
        HBox buttons = new HBox(10, loadButton, saveButton, addButton, editButton);
        VBox top = new VBox(12, title, hint, buttons);
        top.setPadding(new Insets(18, 18, 14, 18));
        // контейнер разделяет окно на верхнюю панель, таблицу в центре и строку состояния
        BorderPane root = new BorderPane();
        root.setTop(top);
        root.setCenter(table);
        root.setBottom(status);
        BorderPane.setMargin(table, new Insets(0, 18, 0, 18));
        BorderPane.setMargin(status, new Insets(12, 18, 16, 18));

        // обработчики выполняются при нажатии; стрелка задаёт короткую функцию
        loadButton.setOnAction(event -> load());
        saveButton.setOnAction(event -> save());
        addButton.setOnAction(event -> addBook());
        editButton.setOnAction(event -> editBook());
        // при выборе другой строки заново проверяем возможность редактирования
        table.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, newValue) -> updateButtons());
        updateButtons();
        // сцена содержит элементы интерфейса, а окно показывает эту сцену на экране
        stage.setScene(new Scene(root, 1180, 620));
        stage.setMinWidth(900);
        stage.setMinHeight(400);
        stage.show();
    }

    private void setupTable() {
        table.setPlaceholder(new Label("Список книг пуст"));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.getColumns().add(column("Тип", "typeName", 150));
        table.getColumns().add(column("ISBN", "isbn", 130));
        table.getColumns().add(column("Название", "title", 240));
        table.getColumns().add(column("Авторы", "authors", 160));
        table.getColumns().add(column("Год", "year", 70));
        table.getColumns().add(column("Жанр", "genre", 140));

        // для логического поля показываем понятные пользователю слова вместо true и false
        TableColumn<Book, String> loan = new TableColumn<>("На руках");
        loan.setCellValueFactory(data -> new ReadOnlyStringWrapper(data.getValue().isOnLoan() ? "Да" : "Нет"));
        loan.setPrefWidth(80);
        table.getColumns().add(loan);

        // числовой тип нужен для сортировки по числам: 20 должно идти раньше 100
        TableColumn<Book, Integer> course = new TableColumn<>("Курс");
        course.setCellValueFactory(data -> {
            if (data.getValue() instanceof Textbook textbook) {
                return new ReadOnlyObjectWrapper<>(textbook.getCourse());
            }
            // у других типов книги этого поля нет, поэтому ячейка остаётся пустой
            return new ReadOnlyObjectWrapper<>(null);
        });
        course.setPrefWidth(60);
        table.getColumns().add(course);

        TableColumn<Book, Integer> printRun = new TableColumn<>("Тираж");
        printRun.setCellValueFactory(data -> {
            if (data.getValue() instanceof Textbook textbook) {
                return new ReadOnlyObjectWrapper<>(textbook.getPrintRun());
            }
            return new ReadOnlyObjectWrapper<>(null);
        });
        printRun.setPrefWidth(80);
        table.getColumns().add(printRun);
    }

    // общий метод создаёт столбец и задаёт, из какого геттера брать значение
    private TableColumn<Book, Object> column(String name, String property, double width) {
        TableColumn<Book, Object> column = new TableColumn<>(name);
        // по имени свойства фабрика найдёт соответствующий геттер книги
        // поиск метода по имени называется рефлексией
        column.setCellValueFactory(new PropertyValueFactory<>(property));
        column.setPrefWidth(width);
        return column;
    }

    private void updateButtons() {
        // на время работы с файлом блокируем новые операции и изменения списка
        loadButton.setDisable(busy);
        saveButton.setDisable(busy);
        addButton.setDisable(busy);
        Book selected = table.getSelectionModel().getSelectedItem();
        // instanceof вернёт false и для null: без выбора кнопка тоже будет отключена
        editButton.setDisable(busy || !(selected instanceof Editable));
    }

    private void addBook() {
        // обработка результата выполняется только при сохранении формы; отмена ничего не добавит
        new BookDialog().show(window, null).ifPresent(book -> {
            books.add(book);
            table.getSelectionModel().select(book);
            status.setText("Книга добавлена. Всего книг: " + books.size());
        });
    }

    private void editBook() {
        Book selected = table.getSelectionModel().getSelectedItem();
        if (!(selected instanceof Editable)) {
            return;
        }
        new BookDialog().show(window, selected).ifPresent(book -> {
            // ищем выбранный объект в списке, а не запоминаем номер строки таблицы
            // это позволяет заменить именно нужную книгу после сортировки
            int index = books.indexOf(selected);
            // поля книги final: вместо изменения старого объекта кладём новый
            books.set(index, book);
            table.getSelectionModel().select(book);
            status.setText("Изменения сохранены в списке. Для записи в файл нажмите «Сохранить CSV».");
        });
    }

    private FileChooser fileChooser(String title) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        // фильтр помогает выбрать csv, но содержимое файла всё равно проверяет загрузчик
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV (*.csv)", "*.csv"));
        File examples = new File("examples");
        if (examples.isDirectory()) {
            chooser.setInitialDirectory(examples);
        }
        return chooser;
    }

    private void load() {
        File file = fileChooser("Загрузить книги из CSV").showOpenDialog(window);
        // закрытие окна выбора без файла возвращает null
        if (file == null) {
            return;
        }
        busy = true;
        updateButtons();
        status.setText("Загрузка: " + file.getName());
        // task выполняет чтение в отдельном потоке, чтобы окно не зависало
        // параметр типа задаёт результат задачи, который получим при успехе
        Task<LoadResult> task = new Task<>() {
            @Override
            protected LoadResult call() throws CsvLoadException {
                // здесь только работа с файлом; элементы интерфейса из этого потока не меняем
                return csv.load(file.toPath());
            }
        };
        // обработчики результата task вызываются уже в потоке интерфейса
        task.setOnSucceeded(event -> {
            busy = false;
            LoadResult result = task.getValue();
            // текущий список заменяем только после успешного чтения файла
            books.setAll(result.getBooks());
            updateButtons();
            status.setText("Загружено: " + books.size() + ". Пропущено строк: " + result.getErrors().size());
            // ошибки отдельных строк не делают задачу неуспешной: книги уже загружены
            if (!result.getErrors().isEmpty()) {
                StringBuilder details = new StringBuilder();
                for (CsvLoadException error : result.getErrors()) {
                    // при добавлении исключение преобразуется в текст с кодом, строкой и пояснением
                    details.append(error).append("\n");
                }
                showMessage(Alert.AlertType.WARNING, "Некоторые строки пропущены",
                    "Загружено книг: " + books.size() + ". Ошибок: " + result.getErrors().size(), details.toString());
            }
        });
        // сюда попадают ошибки всего файла, например неверный заголовок или отсутствие доступа
        task.setOnFailed(event -> {
            busy = false;
            updateButtons();
            status.setText("Загрузка не выполнена. Текущий список сохранён.");
            showMessage(Alert.AlertType.ERROR, "Ошибка загрузки", "Не удалось загрузить CSV", task.getException().toString());
        });
        startTask(task);
    }

    private void save() {
        FileChooser chooser = fileChooser("Сохранить книги в CSV");
        chooser.setInitialFileName("library.csv");
        File file = chooser.showSaveDialog(window);
        if (file == null) {
            return;
        }
        Path path = file.toPath();
        // создаём отдельный список для фонового потока, не передаём ему наблюдаемый список
        // копируются ссылки на книги; этого достаточно, потому что их поля не меняются
        List<Book> snapshot = new ArrayList<>(books);
        busy = true;
        updateButtons();
        status.setText("Сохранение: " + file.getName());
        // задача сохранения не возвращает данные, поэтому её тип результата void
        Task<Void> task = new Task<>() {
            @Override
            protected Void call() throws Exception {
                csv.save(path, snapshot);
                // null обозначает отсутствие результата, а не ошибку
                return null;
            }
        };
        task.setOnSucceeded(event -> {
            busy = false;
            updateButtons();
            status.setText("Сохранено книг: " + snapshot.size() + ". Файл: " + file.getName());
        });
        task.setOnFailed(event -> {
            busy = false;
            updateButtons();
            status.setText("Сохранение не выполнено");
            showMessage(Alert.AlertType.ERROR, "Ошибка сохранения", "Не удалось сохранить CSV", task.getException().getMessage());
        });
        startTask(task);
    }

    private void startTask(Task<?> task) {
        // знак вопроса позволяет запускать задачи с любым типом результата
        Thread thread = new Thread(task);
        // обычный поток удержит процесс до завершения записи даже после закрытия окна
        thread.setDaemon(false);
        thread.start();
    }

    private void showMessage(Alert.AlertType type, String title, String header, String details) {
        // общий диалог для предупреждений и ошибок; длинный текст можно прокручивать
        Alert alert = new Alert(type);
        alert.initOwner(window);
        alert.setTitle(title);
        alert.setHeaderText(header);
        TextArea text = new TextArea(details);
        text.setEditable(false);
        text.setWrapText(true);
        text.setPrefRowCount(8);
        text.setPrefColumnCount(60);
        alert.getDialogPane().setContent(text);
        alert.setResizable(true);
        alert.showAndWait();
    }

    public static void main(String[] args) {
        // launch запускает javafx, который затем вызовет start главного окна
        launch(args);
    }
}
