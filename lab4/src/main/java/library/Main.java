package library;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import javafx.application.Application;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import library.experiments.BenchmarkRunner;
import library.experiments.ExperimentResult;
import library.experiments.RaceRunner;
import library.experiments.FormatBenchmark;
import library.experiments.FormatComparison;
import library.serialization.*;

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
    // элементы вкладки сохранения, загрузки и сравнения форматов
    private Button importButton = new Button("Импортировать");
    private Button serializeButton = new Button("Экспортировать всю библиотеку");
    private Button compareButton = new Button("Сравнить на 10 000 книгах");
    private Button saveComparisonButton = new Button("Сохранить таблицу CSV");
    private ComboBox<Integer> versionBox = new ComboBox<>();
    private ComboBox<String> formatBox = new ComboBox<>();
    private Label fileStatus = new Label("Выберите формат и откройте файл или сохраните текущую библиотеку.");
    private Label comparisonStatus = new Label("Замер включает прогрев и пять повторов для каждого формата.");
    private TextArea jsonPreview = new TextArea();
    private TextArea binaryPreview = new TextArea();
    private TableView<Integer> comparisonTable = new TableView<>();
    private FormatComparison comparison;
    private TabPane tabs;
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
        stage.setTitle("Электронная библиотека — лабораторная 4, вариант 1");
        setupTable();
        search.setPromptText("Точное название"); search.setPrefWidth(260);
        from.setPromptText("От названия"); from.setPrefWidth(220);
        to.setPromptText("До названия"); to.setPrefWidth(220);
        k.setPrefWidth(60);
        FlowPane actions = new FlowPane(8, 8, loadButton, saveButton, addButton, editButton, deleteButton, generateButton);
        HBox searchRow = new HBox(8, search, searchButton, allButton);
        FlowPane rangeRow = new FlowPane(8, 8, from, to, rangeButton, new Label("K:"), k, lastButton);
        Label hint = new Label("Название — ключ дерева. Регистр учитывается. Антикварные книги нельзя редактировать.");
        hint.setWrapText(true);
        VBox controls = new VBox(8,
            new Label("Электронная библиотека · версии файлов и миграции"),
            actions, searchRow, rangeRow, hint);
        controls.setPadding(new Insets(12));
        SplitPane split = new SplitPane(table, drawing);
        split.setOrientation(Orientation.VERTICAL); split.setDividerPositions(0.52);
        BorderPane library = new BorderPane(split); library.setTop(controls);
        experimentText.setEditable(false); experimentText.getStyleClass().add("code-area");
        FlowPane experimentActions = new FlowPane(8, 8, benchmarkButton, raceButton, exportButton);
        VBox experiments = new VBox(10, experimentActions, experimentText);
        experiments.setPadding(new Insets(12)); VBox.setVgrow(experimentText, Priority.ALWAYS);
        Tab libraryTab = new Tab("Библиотека и дерево", library);
        Tab filesTab = new Tab("JSON и BIN", filePanel());
        Tab experimentsTab = new Tab("Эксперименты", experiments);
        tabs = new TabPane(libraryTab, filesTab, experimentsTab);
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        progress.setPrefWidth(200); progress.setMaxWidth(200);
        status.setWrapText(true); HBox.setHgrow(status, Priority.ALWAYS);
        HBox bottom = new HBox(10, progress, cancelButton, status);
        bottom.setAlignment(Pos.CENTER_LEFT); bottom.setPadding(new Insets(10));
        BorderPane root = new BorderPane(tabs); root.setBottom(bottom);
        loadButton.setOnAction(e -> load()); saveButton.setOnAction(e -> save());
        addButton.setOnAction(e -> addBook()); editButton.setOnAction(e -> editBook());
        deleteButton.setOnAction(e -> deleteBook()); generateButton.setOnAction(e -> generate());
        searchButton.setOnAction(e -> find()); search.setOnAction(e -> find());
        allButton.setOnAction(e -> showAll()); rangeButton.setOnAction(e -> range());
        lastButton.setOnAction(e -> last()); benchmarkButton.setOnAction(e -> benchmark());
        raceButton.setOnAction(e -> race()); exportButton.setOnAction(e -> exportExperiment());
        importButton.setOnAction(e -> importSerialized());
        serializeButton.setOnAction(e -> exportSerialized());
        compareButton.setOnAction(e -> compareFormats());
        saveComparisonButton.setOnAction(e -> saveComparison());
        cancelButton.setOnAction(e -> { if (activeTask != null) activeTask.cancel(true); });
        table.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> updateButtons());
        stage.setOnCloseRequest(e -> { if (cancellable && activeTask != null) activeTask.cancel(true); });
        updateButtons();
        Scene scene = new Scene(root, 1320, 820);
        scene.getStylesheets().add(getClass().getResource("/library/style.css").toExternalForm());
        stage.setScene(scene);
        stage.setMinWidth(1050); stage.setMinHeight(650); stage.show();
    }


    // создаём вкладку json и bin: действия с файлами, сравнение и фрагменты
    private ScrollPane filePanel() {
        formatBox.getItems().addAll("JSON", "BIN"); formatBox.setValue("JSON"); formatBox.setPrefWidth(110);
        Label title = new Label("Сохранение и восстановление библиотеки"); title.getStyleClass().add("section-title");
        Label explanation = new Label("Текущая версия — 3. В v2 добавлен рейтинг, в v3 — заметка. Старые файлы можно мигрировать. "
            + "При импорте текущая библиотека заменяется только после успешной проверки файла.");
        explanation.setWrapText(true); explanation.setMinWidth(0); explanation.setMaxWidth(Double.MAX_VALUE);
        explanation.getStyleClass().add("muted");
        versionBox.getItems().addAll(1, 2, 3); versionBox.setValue(3); versionBox.setPrefWidth(70);
        FlowPane actions = new FlowPane(8, 8, new Label("Формат:"), formatBox, new Label("Версия экспорта:"), versionBox, importButton, serializeButton);
        fileStatus.setWrapText(true);
        VBox files = new VBox(12, title, explanation, actions, fileStatus); files.setMinWidth(0); files.getStyleClass().add("card");
        explanation.prefWidthProperty().bind(files.widthProperty().subtract(32));
        explanation.setMinHeight(Region.USE_PREF_SIZE); fileStatus.setMinHeight(Region.USE_PREF_SIZE);
        Label compareTitle = new Label("Сравнение форматов"); compareTitle.getStyleClass().add("section-title");
        FlowPane compareActions = new FlowPane(8, 8, compareButton, saveComparisonButton);
        comparisonStatus.setWrapText(true); comparisonStatus.getStyleClass().add("muted");
        comparisonTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        comparisonTable.setPlaceholder(new Label("Запустите сравнение, чтобы увидеть размер файлов и время операций"));
        String[] names = {"Формат", "Размер, байт", "Сохранение, мс", "Загрузка, мс"};
        for (int i = 0; i < names.length; i++) {
            int columnIndex = i;
            TableColumn<Integer, String> column = new TableColumn<>(names[i]);
            column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(comparisonValue(cell.getValue(), columnIndex)));
            column.setSortable(false); comparisonTable.getColumns().add(column);
        }
        comparisonTable.setPrefHeight(118); comparisonTable.setMinHeight(118); comparisonTable.setMaxHeight(118);
        jsonPreview.setPromptText("Здесь появится фрагмент JSON-файла");
        binaryPreview.setPromptText("Здесь появятся первые байты BIN-файла");
        for (TextArea area : new TextArea[]{jsonPreview, binaryPreview}) {
            area.setEditable(false); area.getStyleClass().add("code-area");
        }
        TabPane previews = new TabPane(new Tab("Фрагмент JSON", jsonPreview), new Tab("Фрагмент BIN", binaryPreview));
        previews.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE); previews.setMinHeight(140);
        VBox.setVgrow(previews, Priority.ALWAYS);
        VBox panel = new VBox(14, files, compareTitle, compareActions, comparisonStatus, comparisonTable, previews);
        panel.setPadding(new Insets(16)); panel.setMinWidth(0); panel.setMinHeight(680);
        // при маленьком окне появляется прокрутка, а фрагмент файла не сжимается в одну строку
        ScrollPane scroll = new ScrollPane(panel);
        scroll.setFitToWidth(true); scroll.setFitToHeight(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        return scroll;
    }

    // возвращает значение для нужной строки и столбца таблицы сравнения
    private String comparisonValue(int row, int column) {
        if (comparison == null) return "";
        if (column == 0) return comparison.formats[row];
        if (column == 1) return String.format(Locale.ROOT, "%,d", comparison.bytes[row]).replace(',', ' ');
        return String.format(Locale.ROOT, "%.3f", column == 2 ? comparison.saveMs[row] : comparison.loadMs[row]);
    }

    // оба варианта имеют общий интерфейс, поэтому дальше окно вызывает одинаковые методы
    private Serializer<LibraryData> selectedSerializer() {
        return "BIN".equals(formatBox.getValue()) ? new BinaryBookSerializer() : new JsonBookSerializer();
    }

    // отдельный метод выбора файла позволяет проверить обработчики без ручного диалога в тестах
    File chooseSerializedFile(boolean saving, Serializer<LibraryData> serializer) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(saving ? "Экспорт всей библиотеки" : "Импорт библиотеки");
        String extension = serializer.format();
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(extension.toUpperCase() + " (*." + extension + ")", "*." + extension));
        File examples = new File("examples"); if (examples.isDirectory()) chooser.setInitialDirectory(examples);
        if (!saving) return chooser.showOpenDialog(window);
        chooser.setInitialFileName("library." + extension);
        File file = chooser.showSaveDialog(window);
        if (file == null || file.getName().toLowerCase(Locale.ROOT).endsWith("." + extension)) return file;
        File completed = new File(file.getPath() + "." + extension);
        if (completed.exists()) {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION, "Заменить файл «" + completed.getName() + "»?", ButtonType.YES, ButtonType.NO);
            confirm.initOwner(window);
            if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return null;
        }
        return completed;
    }

    // если файл не выбран или другая задача работает, загрузку не запускаем
    private void importSerialized() {
        if (busy) return;
        Serializer<LibraryData> serializer = selectedSerializer();
        File file = chooseSerializedFile(false, serializer);
        if (file != null) loadSerialized(file.toPath(), serializer);
    }

    // читает файл в фоне и после успеха обновляет библиотеку
    private void loadSerialized(Path file, Serializer<LibraryData> serializer) {
        status.setText("Чтение " + file.getFileName());
        runTask(new BackgroundTask<LibraryData>() {
            protected LibraryData call() throws Exception { return serializer.load(file); }
        }, true, data -> {
            int sourceVersion = data.schema_version;
            if (sourceVersion < LibraryData.VERSION && !confirmMigration(sourceVersion)) {
                status.setText("Миграция отменена. Текущая библиотека сохранена.");
                return;
            }
            // решение принимает пользователь в fx-потоке, построение дерева идёт в фоне
            runTask(new BackgroundTask<LibraryUpdate>() {
                protected LibraryUpdate call() throws Exception {
                    LibraryData current = Migration.toCurrent(data);
                    check();
                    return new LibraryUpdate(current.toTree(this), new ResultArray<>());
                }
            }, true, result -> {
                publish(result);
                fileStatus.setText("Импортирован " + file.getFileName() + ". Версия " + sourceVersion + " → 3. Книг: " + result.store.size());
                tabs.getSelectionModel().select(0);
            });
        });
    }

    // старые данные заменяются только после согласия на миграцию
    boolean confirmMigration(int version) {
        return confirm("Миграция данных", "Файл версии " + version + ". Мигрировать до 3?",
            "v1 → v2: рейтинг 0.0. v2 → v3: пустая заметка. Существующие поля сохраняются.");
    }

    // предупреждаем, какие поля выбранная старая схема не поддерживает
    boolean confirmDowngrade(int version) {
        String loss = version == 1 ? "Рейтинг и заметка не попадут в файл." : "Заметка не попадёт в файл.";
        return confirm("Экспорт в старую версию", "Сохранить в схему v" + version + " с потерей новых полей?", loss + " Текущая библиотека в окне сохранится полностью.");
    }

    // общий диалог подтверждения для миграции и экспорта с потерей полей
    private boolean confirm(String title, String header, String text) {
        ButtonType yes = new ButtonType("Да", ButtonBar.ButtonData.YES);
        ButtonType no = new ButtonType("Нет", ButtonBar.ButtonData.NO);
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, text, yes, no);
        alert.initOwner(window); alert.setTitle(title); alert.setHeaderText(header);
        return alert.showAndWait().orElse(no) == yes;
    }

    // сохраняем все книги выбранным сериализатором в фоновом потоке
    private void exportSerialized() {
        if (busy) return;
        int version = versionBox.getValue();
        if (version < LibraryData.VERSION && !confirmDowngrade(version)) return;
        Serializer<LibraryData> serializer = selectedSerializer();
        File file = chooseSerializedFile(true, serializer);
        if (file == null) return;
        runTask(new BackgroundTask<Integer>() {
            protected Integer call() throws Exception {
                LibraryData data = LibraryData.fromTree(store, this);
                LibraryData exported = Migration.forVersion(data, version);
                serializer.save(exported, file.toPath());
                return exported.books.length;
            }
        }, false, count -> {
            String message = "Сохранён " + file.getName() + ". Книг: " + count + ". Версия: " + version;
            fileStatus.setText(message); status.setText(message);
        });
    }

    // замер выполняется в фоне; готовый результат показываем в таблице и фрагментах
    private void compareFormats() {
        status.setText("Сравнение JSON и BIN: 10 000 книг, прогрев и 5 повторов");
        runTask(new BackgroundTask<FormatComparison>() {
            protected FormatComparison call() throws Exception { return FormatBenchmark.run(10000, 5, this); }
        }, true, result -> {
            comparison = result;
            comparisonTable.getItems().setAll(0, 1);
            jsonPreview.setText(result.jsonPreview); binaryPreview.setText(result.binaryPreview);
            jsonPreview.positionCaret(0); binaryPreview.positionCaret(0);
            comparisonStatus.setText("10 000 книг · 5 повторов · среднее время полного файла. Восстановление дерева не входит в замер.");
            status.setText("Сравнение завершено. Результаты можно сохранить в CSV."); updateButtons();
        });
    }

    // отдельно сохраняем таблицу результатов сравнения в csv
    private void saveComparison() {
        FileChooser chooser = fileChooser("Сохранить сравнение форматов");
        chooser.setInitialFileName("formats.csv");
        File file = chooser.showSaveDialog(window); if (file == null) return;
        String content = comparison.csv();
        runTask(new BackgroundTask<Void>() {
            protected Void call() throws Exception { Files.writeString(file.toPath(), content, StandardCharsets.UTF_8); return null; }
        }, false, result -> status.setText("Таблица сравнения сохранена: " + file.getName()));
    }

    private void setupTable() {
        table.setPlaceholder(new Label("Нет книг в текущей выборке"));
        table.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        table.getColumns().add(column("Тип", "typeName", 130));
        table.getColumns().add(column("ISBN", "isbn", 110));
        table.getColumns().add(column("Название", "title", 210));
        table.getColumns().add(column("Подзаголовок", "subtitle", 160));
        table.getColumns().add(column("Рейтинг", "rating", 75));
        table.getColumns().add(column("Заметка", "note", 140));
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
            allButton, rangeButton, lastButton, benchmarkButton, raceButton, importButton, serializeButton, compareButton};
        for (Button button : buttons) button.setDisable(busy);
        Book selected = table.getSelectionModel().getSelectedItem();
        editButton.setDisable(busy || !(selected instanceof Editable));
        deleteButton.setDisable(busy || selected == null);
        exportButton.setDisable(busy || experimentResult == null);
        saveComparisonButton.setDisable(busy || comparison == null);
        formatBox.setDisable(busy); versionBox.setDisable(busy);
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
