package library;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import javafx.application.Application;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import library.experiments.BenchmarkRunner;
import library.experiments.ExperimentResult;
import library.experiments.RaceRunner;

public class Main extends Application {
    // дерево хранит библиотеку; наблюдаемый список — только текущее представление таблицы
    private BstStore<String, Book> store = new BstStore<>();
    private ObservableList<Book> rows = FXCollections.observableArrayList();
    private TableView<Book> table = new TableView<>(rows);
    private CsvFile csv = new CsvFile();
    private TreeCanvas drawing = new TreeCanvas();
    private Button loadButton = new Button("Загрузить CSV");
    private Button saveButton = new Button("Сохранить CSV");
    private Button addButton = new Button("Добавить");
    private Button editButton = new Button("Изменить");
    private Button deleteButton = new Button("Удалить");
    private Button generateButton = new Button("Генерировать");
    private Button searchButton = new Button("Найти");
    private Button allButton = new Button("Показать все");
    private Button rangeButton = new Button("Диапазон");
    private Button lastButton = new Button("Последние K");
    private Button benchmarkButton = new Button("Замеры 10 000 / 100 000");
    private Button raceButton = new Button("Запись из 4 потоков");
    private Button exportButton = new Button("Сохранить результаты CSV");
    private Button cancelButton = new Button("Отменить операцию");
    private TextField search = new TextField();
    private TextField from = new TextField();
    private TextField to = new TextField();
    private TextField k = new TextField("5");
    private ProgressBar progress = new ProgressBar(0);
    private Label status = new Label("Загрузите CSV или добавьте книги");
    private TextArea experimentText = new TextArea("Запустите замеры или эксперимент с потоками. Они используют отдельные данные.");
    private ExperimentResult experimentResult;
    private Stage window;
    private Task<?> activeTask;
    private boolean busy;
    private boolean cancellable;

    private interface TaskHandler<T> { void done(T value); }

    private static class LibraryUpdate {
        BstStore<String, Book> store;
        ViewData view;
        ResultArray<CsvLoadException> errors;
        LibraryUpdate(BstStore<String, Book> store, ResultArray<CsvLoadException> errors) {
            this.store = store; this.errors = errors; view = ViewData.capture(store);
        }
    }

    @Override
    public void start(Stage stage) {
        window = stage;
        stage.setTitle("Электронная библиотека — лабораторная 2, вариант 1");
        setupTable();
        search.setPromptText("Точное название"); search.setPrefWidth(260);
        from.setPromptText("От названия"); from.setPrefWidth(220);
        to.setPromptText("До названия"); to.setPrefWidth(220);
        k.setPrefWidth(60);
        VBox controls = new VBox(8,
            new Label("Электронная библиотека · собственное дерево поиска"),
            new HBox(8, loadButton, saveButton, addButton, editButton, deleteButton, generateButton),
            new HBox(8, search, searchButton, allButton),
            new HBox(8, from, to, rangeButton, new Label("K:"), k, lastButton),
            new Label("Название — ключ дерева. Регистр учитывается. Антикварные книги нельзя редактировать."));
        controls.setPadding(new Insets(12));
        SplitPane split = new SplitPane(table, drawing);
        split.setOrientation(Orientation.VERTICAL); split.setDividerPositions(0.52);
        BorderPane library = new BorderPane(split); library.setTop(controls);
        experimentText.setEditable(false); experimentText.setStyle("-fx-font-family: monospace;");
        VBox experiments = new VBox(10, new HBox(10, benchmarkButton, raceButton, exportButton), experimentText);
        experiments.setPadding(new Insets(12));
        VBox.setVgrow(experimentText, javafx.scene.layout.Priority.ALWAYS);
        Tab libraryTab = new Tab("Библиотека и дерево", library);
        Tab experimentsTab = new Tab("Эксперименты", experiments);
        libraryTab.setClosable(false); experimentsTab.setClosable(false);
        TabPane tabs = new TabPane(libraryTab, experimentsTab);
        progress.setPrefWidth(200);
        HBox bottom = new HBox(10, progress, cancelButton, status); bottom.setPadding(new Insets(10));
        BorderPane root = new BorderPane(tabs); root.setBottom(bottom);
        loadButton.setOnAction(e -> load()); saveButton.setOnAction(e -> save());
        addButton.setOnAction(e -> addBook()); editButton.setOnAction(e -> editBook());
        deleteButton.setOnAction(e -> deleteBook()); generateButton.setOnAction(e -> generate());
        searchButton.setOnAction(e -> find()); search.setOnAction(e -> find());
        allButton.setOnAction(e -> showAll()); rangeButton.setOnAction(e -> range());
        lastButton.setOnAction(e -> last()); benchmarkButton.setOnAction(e -> benchmark());
        raceButton.setOnAction(e -> race()); exportButton.setOnAction(e -> exportExperiment());
        cancelButton.setOnAction(e -> { if (activeTask != null) activeTask.cancel(true); });
        table.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> updateButtons());
        stage.setOnCloseRequest(e -> { if (cancellable && activeTask != null) activeTask.cancel(true); });
        updateButtons();
        stage.setScene(new Scene(root, 1320, 820));
        stage.setMinWidth(1050); stage.setMinHeight(650); stage.show();
    }

    private void setupTable() {
        table.setPlaceholder(new Label("Нет книг в текущей выборке"));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.getColumns().add(column("Тип", "typeName", 130));
        table.getColumns().add(column("ISBN", "isbn", 110));
        table.getColumns().add(column("Название", "title", 210));
        table.getColumns().add(column("Подзаголовок", "subtitle", 160));
        table.getColumns().add(column("Авторы", "authors", 140));
        table.getColumns().add(column("Год", "year", 65));
        table.getColumns().add(column("Жанр", "genre", 110));
        TableColumn<Book, String> loan = new TableColumn<>("На руках");
        loan.setCellValueFactory(data -> new ReadOnlyStringWrapper(data.getValue().isOnLoan() ? "Да" : "Нет"));
        table.getColumns().add(loan);
        TableColumn<Book, Integer> course = new TableColumn<>("Курс");
        course.setCellValueFactory(data -> new ReadOnlyObjectWrapper<>(data.getValue() instanceof Textbook textbook ? textbook.getCourse() : null));
        table.getColumns().add(course);
        TableColumn<Book, Integer> printRun = new TableColumn<>("Тираж");
        printRun.setCellValueFactory(data -> new ReadOnlyObjectWrapper<>(data.getValue() instanceof Textbook textbook ? textbook.getPrintRun() : null));
        table.getColumns().add(printRun);
    }

    private TableColumn<Book, Object> column(String name, String property, double width) {
        TableColumn<Book, Object> column = new TableColumn<>(name);
        column.setCellValueFactory(new PropertyValueFactory<>(property)); column.setPrefWidth(width);
        return column;
    }

    private void updateButtons() {
        Button[] buttons = {loadButton, saveButton, addButton, generateButton, searchButton,
            allButton, rangeButton, lastButton, benchmarkButton, raceButton};
        for (Button button : buttons) button.setDisable(busy);
        Book selected = table.getSelectionModel().getSelectedItem();
        editButton.setDisable(busy || !(selected instanceof Editable));
        deleteButton.setDisable(busy || selected == null);
        exportButton.setDisable(busy || experimentResult == null);
        cancelButton.setDisable(!busy || !cancellable);
        search.setDisable(busy); from.setDisable(busy); to.setDisable(busy); k.setDisable(busy);
    }

    private void applyView(ViewData data, String focus) {
        rows.setAll(data.books);
        drawing.setData(data.tree);
        if (focus != null) drawing.focus(focus);
        status.setText("Показано: " + data.books.length + ". Всего книг: " + data.tree.size + ". Высота: " + data.tree.height);
        updateButtons();
    }

    private void addBook() {
        new BookDialog().show(window, null).ifPresent(book -> {
            status.setText("Добавление книги");
            runTask(new BackgroundTask<ViewData>() {
                protected ViewData call() { store.add(book.getTitle(), book); return ViewData.capture(store); }
            }, false, data -> { applyView(data, book.getTitle()); table.getSelectionModel().select(book); });
        });
    }

    private void editBook() {
        Book selected = table.getSelectionModel().getSelectedItem();
        if (!(selected instanceof Editable)) return;
        new BookDialog().show(window, selected).ifPresent(book -> {
            status.setText("Изменение книги");
            runTask(new BackgroundTask<ViewData>() {
                protected ViewData call() {
                    // изменение названия меняет ключ: удаляем старое вхождение и вставляем новое
                    if (!store.replace(selected.getTitle(), selected, book.getTitle(), book)) throw new IllegalStateException("Книга не найдена");
                    return ViewData.capture(store);
                }
            }, false, data -> { applyView(data, book.getTitle()); table.getSelectionModel().select(book); });
        });
    }

    private void deleteBook() {
        Book selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) return;
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION, "Удалить книгу «" + selected.getTitle() + "»?", ButtonType.YES, ButtonType.NO);
        confirm.initOwner(window);
        if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
        status.setText("Удаление книги");
        runTask(new BackgroundTask<ViewData>() {
            protected ViewData call() { store.remove(selected.getTitle(), selected); return ViewData.capture(store); }
        }, false, data -> applyView(data, null));
    }

    private void find() {
        if (busy) return;
        String title = search.getText();
        if (title.isBlank()) { error("Введите точное название"); return; }
        status.setText("Поиск: " + title);
        runTask(new BackgroundTask<ViewData>() {
            protected ViewData call() { return ViewData.capture(store, store.findAll(title)); }
        }, false, data -> applyView(data, title));
    }

    private void showAll() {
        runTask(new BackgroundTask<ViewData>() {
            protected ViewData call() { return ViewData.capture(store); }
        }, false, data -> applyView(data, null));
    }

    private void range() {
        String beginning = from.getText(), ending = to.getText();
        if (beginning.isBlank() || ending.isBlank()) { error("Заполните обе границы диапазона"); return; }
        runTask(new BackgroundTask<ViewData>() {
            protected ViewData call() { return ViewData.capture(store, store.range(beginning, ending)); }
        }, false, data -> applyView(data, beginning));
    }

    private void last() {
        int count;
        try { count = number(k.getText(), 0, Integer.MAX_VALUE); }
        catch (IllegalArgumentException e) { error(e.getMessage()); return; }
        runTask(new BackgroundTask<ViewData>() {
            protected ViewData call() { return ViewData.capture(store, store.last(count)); }
        }, false, data -> applyView(data, data.books.length == 0 ? null : data.books[0].getTitle()));
    }

    private void generate() {
        TextInputDialog dialog = new TextInputDialog("30"); dialog.initOwner(window);
        dialog.setTitle("Генерация книг"); dialog.setHeaderText("Новая библиотека заменит текущую только после завершения.");
        dialog.setContentText("Количество книг (1–100 000):");
        dialog.showAndWait().ifPresent(text -> {
            int count;
            try { count = number(text, 1, 100000); }
            catch (IllegalArgumentException e) { error(e.getMessage()); return; }
            status.setText("Генерация " + count + " книг");
            runTask(new BackgroundTask<LibraryUpdate>() {
                protected LibraryUpdate call() {
                    BstStore<String, Book> created = BookGenerator.generate(count, this);
                    check(); return new LibraryUpdate(created, new ResultArray<>());
                }
            }, true, this::publish);
        });
    }

    private void load() {
        File file = fileChooser("Загрузить CSV").showOpenDialog(window);
        if (file == null) return;
        status.setText("Загрузка: " + file.getName());
        runTask(new BackgroundTask<LibraryUpdate>() {
            protected LibraryUpdate call() throws CsvLoadException {
                LoadResult result = csv.load(file.toPath(), this);
                check(); return new LibraryUpdate(result.getStore(), result.getErrors());
            }
        }, true, this::publish);
    }

    private void publish(LibraryUpdate result) {
        // этот обработчик запускается только после успеха, в потоке интерфейса
        store = result.store; applyView(result.view, null);
        if (!result.errors.isEmpty()) {
            StringBuilder details = new StringBuilder();
            int shown = Math.min(200, result.errors.size());
            for (int i = 0; i < shown; i++) details.append(result.errors.get(i)).append('\n');
            if (shown < result.errors.size()) details.append("Показаны первые 200 ошибок.");
            showMessage(Alert.AlertType.WARNING, "Некоторые строки пропущены", "Ошибок: " + result.errors.size(), details.toString());
        }
    }

    private void save() {
        FileChooser chooser = fileChooser("Сохранить всю библиотеку"); chooser.setInitialFileName("library.csv");
        File file = chooser.showSaveDialog(window); if (file == null) return;
        status.setText("Сохранение: " + file.getName());
        runTask(new BackgroundTask<Integer>() {
            protected Integer call() throws Exception {
                // прямой обход сохраняет порядок, подходящий для восстановления формы bst
                ResultArray<Book> snapshot = store.preOrder();
                csv.save(file.toPath(), snapshot); return snapshot.size();
            }
        }, false, count -> status.setText("Сохранена вся библиотека: " + count + " книг"));
    }

    private void benchmark() {
        status.setText("Замеры времени: прогрев и 5 повторов");
        runTask(new BackgroundTask<ExperimentResult>() {
            protected ExperimentResult call() { return BenchmarkRunner.run(new int[]{10000, 100000}, 5, this); }
        }, true, this::showExperiment);
    }

    private void race() {
        status.setText("Эксперимент: запись из четырёх потоков");
        runTask(new BackgroundTask<ExperimentResult>() {
            protected ExperimentResult call() { return RaceRunner.run(10000, 4, this); }
        }, true, this::showExperiment);
    }

    private void showExperiment(ExperimentResult result) {
        experimentResult = result; experimentText.setText(result.text());
        status.setText("Эксперимент завершён. Результаты можно сохранить в CSV."); updateButtons();
    }

    private void exportExperiment() {
        FileChooser chooser = fileChooser("Сохранить результаты эксперимента"); chooser.setInitialFileName("measurements.csv");
        File file = chooser.showSaveDialog(window); if (file == null) return;
        String content = experimentResult.csv();
        runTask(new BackgroundTask<Void>() {
            protected Void call() throws Exception { Files.writeString(file.toPath(), content, StandardCharsets.UTF_8); return null; }
        }, false, value -> status.setText("Результаты сохранены: " + file.getName()));
    }

    private int number(String text, int min, int max) {
        try {
            int value = Integer.parseInt(text.trim());
            if (value < min || value > max) throw new NumberFormatException();
            return value;
        } catch (NumberFormatException e) { throw new IllegalArgumentException("Введите целое число от " + min + " до " + max); }
    }

    private FileChooser fileChooser(String title) {
        FileChooser chooser = new FileChooser(); chooser.setTitle(title);
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV (*.csv)", "*.csv"));
        File examples = new File("examples"); if (examples.isDirectory()) chooser.setInitialDirectory(examples);
        return chooser;
    }

    private <T> void runTask(Task<T> task, boolean canCancel, TaskHandler<T> handler) {
        // единая защита работает и для клавиатуры, и для кнопок
        if (busy) return;
        busy = true; cancellable = canCancel; activeTask = task; updateButtons();
        progress.progressProperty().bind(task.progressProperty());
        task.setOnSucceeded(e -> { if (finishTask(task)) handler.done(task.getValue()); });
        task.setOnFailed(e -> {
            if (!finishTask(task)) return;
            status.setText("Операция не выполнена");
            showMessage(Alert.AlertType.ERROR, "Ошибка", "Не удалось выполнить операцию", task.getException().toString());
        });
        task.setOnCancelled(e -> { if (finishTask(task)) status.setText("Операция отменена. Библиотека сохранена."); });
        startTask(task);
    }

    private boolean finishTask(Task<?> task) {
        if (activeTask != task) return false;
        progress.progressProperty().unbind(); progress.setProgress(0);
        activeTask = null; busy = false; cancellable = false; updateButtons();
        return true;
    }

    private void startTask(Task<?> task) {
        Thread thread = new Thread(task); thread.setDaemon(false); thread.start();
    }

    private void error(String message) { showMessage(Alert.AlertType.ERROR, "Ошибка ввода", "Проверьте данные", message); }

    private void showMessage(Alert.AlertType type, String title, String header, String details) {
        Alert alert = new Alert(type); alert.initOwner(window); alert.setTitle(title); alert.setHeaderText(header);
        TextArea text = new TextArea(details); text.setEditable(false); text.setWrapText(true);
        alert.getDialogPane().setContent(text); alert.setResizable(true); alert.showAndWait();
    }

    public static void main(String[] args) { launch(args); }
}
