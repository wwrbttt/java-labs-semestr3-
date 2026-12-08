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
import library.experiments.FormatComparison;
import library.serialization.*;
import library.api.*;
import library.client.*;
import javafx.application.Platform;

public class Main extends Application {
    // дерево принадлежит сервису; в окне находятся только строки и снимок для рисунка
    private ApiClient access;
    private TextField serverAddress = new TextField(System.getProperty("library.server", "http://127.0.0.1:8080"));
    private Button connectButton = new Button("Подключиться");
    private final Runnable changeListener = () -> Platform.runLater(this::refreshOnChange);
    private boolean refreshPending;
    private boolean modalInput;
    private long displayedRevision = -1;
    private int selectionMode;
    private BookFilter currentFilter = new BookFilter();
    private String currentTitle, currentFrom, currentTo;
    private int currentK;
    private Button refreshButton = new Button("Обновить");
    private Button filterButton = new Button("Применить фильтры");
    private TextField authorFilter = new TextField();
    private TextField genreFilter = new TextField();
    private TextField yearFilter = new TextField();
    private ComboBox<String> typeFilter = new ComboBox<>();
    private ComboBox<String> loanFilter = new ComboBox<>();
    private Label connectionStatus = new Label();
    private ObservableList<Book> rows = FXCollections.observableArrayList();
    private TableView<Book> table = new TableView<>(rows);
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
    private ExperimentData experimentResult;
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

    @Override
    public void init() {
        // клиент не поднимает spring и не создаёт рабочее дерево: только сетевое подключение
        connectAccess(new HttpApiClient(System.getProperty("library.server", "http://127.0.0.1:8080")));
    }

    // замена подключения также используется изолированными тестами окна
    void connectAccess(ApiClient value) {
        if (access != null) access.removeChangeListener(changeListener);
        access = value;
        displayedRevision = -1;
        access.addChangeListener(changeListener);
    }

    @Override
    public void stop() {
        if (access != null) access.removeChangeListener(changeListener);
    }

    @Override
    public void start(Stage stage) {
        window = stage;
        stage.setTitle("Электронная библиотека — лабораторная 6, вариант 1");
        setupTable();
        search.setPromptText("Точное название"); search.setPrefWidth(260);
        from.setPromptText("От названия"); from.setPrefWidth(220);
        to.setPromptText("До названия"); to.setPrefWidth(220);
        k.setPrefWidth(60);
        FlowPane actions = new FlowPane(8, 8, loadButton, saveButton, addButton, editButton, deleteButton, generateButton, refreshButton);
        HBox searchRow = new HBox(8, search, searchButton, allButton);
        FlowPane rangeRow = new FlowPane(8, 8, from, to, rangeButton, new Label("K:"), k, lastButton);
        Label hint = new Label("Название — ключ дерева. Регистр учитывается. Антикварные книги нельзя редактировать.");
        hint.setWrapText(true);
        VBox controls = new VBox(8,
            new Label("Электронная библиотека · отдельный REST-клиент"),
            actions, searchRow, rangeRow, filterRow(), hint, connectionRow(), connectionStatus);
        controls.setPadding(new Insets(12));
        SplitPane split = new SplitPane(table, drawing);
        split.setOrientation(Orientation.VERTICAL); split.setDividerPositions(0.38);
        BorderPane library = new BorderPane(split); library.setTop(controls);
        experimentText.setEditable(false); experimentText.getStyleClass().add("code-area");
        FlowPane experimentActions = new FlowPane(8, 8, benchmarkButton, raceButton, exportButton);
        VBox experiments = new VBox(10, experimentActions, experimentText);
        experiments.setPadding(new Insets(12)); VBox.setVgrow(experimentText, Priority.ALWAYS);
        Tab libraryTab = new Tab("Библиотека и дерево", library);
        Tab filesTab = new Tab("JSON и BIN", filePanel());
        Tab experimentsTab = new Tab("Эксперименты", experiments);
        tabs = new TabPane(libraryTab, filesTab, experimentsTab, new Tab("REST API", apiPanel()));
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
        refreshButton.setOnAction(e -> refresh()); filterButton.setOnAction(e -> filter());
        connectButton.setOnAction(e -> reconnect()); serverAddress.setOnAction(e -> reconnect());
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
        stage.setMinWidth(1050); stage.setMinHeight(700); stage.show();
        connectionStatus.setText("Все операции выполняются на сервере. Последний полученный снимок остаётся виден при потере связи.");
        refresh();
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
        if (!saving) return modal(() -> chooser.showOpenDialog(window));
        chooser.setInitialFileName("library." + extension);
        File file = modal(() -> chooser.showSaveDialog(window));
        if (file == null || file.getName().toLowerCase(Locale.ROOT).endsWith("." + extension)) return file;
        File completed = new File(file.getPath() + "." + extension);
        if (completed.exists()) {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION, "Заменить файл «" + completed.getName() + "»?", ButtonType.YES, ButtonType.NO);
            confirm.initOwner(window);
            if (modal(confirm::showAndWait).orElse(ButtonType.NO) != ButtonType.YES) return null;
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
        String format = serializer.format();
        runTask(new BackgroundTask<ImportPackage>() {
            protected ImportPackage call() throws Exception {
                byte[] bytes = Files.readAllBytes(file);
                return new ImportPackage(bytes, access.preview(format, bytes));
            }
        }, true, input -> {
            if (input.info.schema_version < LibraryData.VERSION && !confirmMigration(input.info.schema_version)) {
                status.setText("Импорт отменён до изменения библиотеки.");
                return;
            }
            runTask(new BackgroundTask<ImportInfo>() {
                protected ImportInfo call() throws Exception { return access.importFile(format, input.bytes, true); }
            }, false, result -> {
                fileStatus.setText("Импортирован " + file.getFileName() + ". Версия " + result.schema_version + " → 3. Книг: " + result.count);
                selectionMode = 0; currentFilter = new BookFilter();
                tabs.getSelectionModel().select(0); refresh();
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
        return modal(alert::showAndWait).orElse(no) == yes;
    }

    // сохраняем все книги выбранным сериализатором в фоновом потоке
    private void exportSerialized() {
        if (busy) return;
        int version = versionBox.getValue();
        if (version < LibraryData.VERSION && !confirmDowngrade(version)) return;
        Serializer<LibraryData> serializer = selectedSerializer();
        File file = chooseSerializedFile(true, serializer);
        if (file == null) return;
        runTask(new BackgroundTask<Void>() {
            protected Void call() throws Exception {
                byte[] bytes = access.exportFile(serializer.format(), version);
                Files.write(file.toPath(), bytes);
                return null;
            }
        }, false, ignored -> { fileStatus.setText("Сохранён " + file.getName() + ". Версия: " + version); status.setText(fileStatus.getText()); });
    }

    // замер выполняется в фоне; готовый результат показываем в таблице и фрагментах
    private void compareFormats() {
        status.setText("Сравнение JSON и BIN на сервере: 10 000 книг, прогрев и 5 повторов");
        runTask(new BackgroundTask<FormatComparison>() {
            protected FormatComparison call() throws Exception { return access.compareFormats(); }
        }, false, result -> {
            comparison = result;
            comparisonTable.getItems().setAll(0, 1);
            jsonPreview.setText(result.jsonPreview); binaryPreview.setText(result.binaryPreview);
            jsonPreview.positionCaret(0); binaryPreview.positionCaret(0);
            comparisonStatus.setText("10 000 книг · прогрев и 5 повторов · среднее время на сервере. Передача по сети и восстановление дерева не входят в замер.");
            status.setText("Сравнение завершено. Результаты можно сохранить в CSV."); updateButtons();
        });
    }

    // отдельно сохраняем таблицу результатов сравнения в csv
    private void saveComparison() {
        FileChooser chooser = fileChooser("Сохранить сравнение форматов");
        chooser.setInitialFileName("formats.csv");
        File file = modal(() -> chooser.showSaveDialog(window)); if (file == null) return;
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
            allButton, rangeButton, lastButton, benchmarkButton, raceButton, importButton, serializeButton, compareButton, refreshButton, filterButton};
        for (Button button : buttons) button.setDisable(busy);
        Book selected = table.getSelectionModel().getSelectedItem();
        editButton.setDisable(busy || !(selected instanceof Editable));
        deleteButton.setDisable(busy || selected == null);
        exportButton.setDisable(busy || experimentResult == null);
        saveComparisonButton.setDisable(busy || comparison == null);
        formatBox.setDisable(busy); versionBox.setDisable(busy);
        cancelButton.setDisable(!busy || !cancellable);
        search.setDisable(busy); from.setDisable(busy); to.setDisable(busy); k.setDisable(busy);
        serverAddress.setDisable(busy); connectButton.setDisable(busy);
        authorFilter.setDisable(busy); genreFilter.setDisable(busy); yearFilter.setDisable(busy);
        typeFilter.setDisable(busy); loanFilter.setDisable(busy);
    }

    private void applyView(ViewData data, String focus) {
        rows.setAll(data.books);
        drawing.setData(data.tree);
        if (focus != null) drawing.focus(focus);
        status.setText("Показано: " + data.books.length + ". Всего книг: " + data.tree.size + ". Высота: " + data.tree.height);
        updateButtons();
    }

    private void addBook() {
        modal(() -> new BookDialog().show(window, null)).ifPresent(book -> {
            runTask(new BackgroundTask<BookData>() {
                protected BookData call() throws Exception { return access.create(BookData.fromBook(book)); }
            }, false, result -> refresh());
        });
    }

    private void editBook() {
        Book selected = table.getSelectionModel().getSelectedItem();
        if (!(selected instanceof Editable)) return;
        modal(() -> new BookDialog().show(window, selected)).ifPresent(book -> {
            runTask(new BackgroundTask<BookData>() {
                protected BookData call() throws Exception { return access.update(selected.getIsbn(), BookData.fromBook(book)); }
            }, false, result -> refresh());
        });
    }

    private void deleteBook() {
        Book selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) return;
        if (!confirm("Удаление книги", "Удалить «" + selected.getTitle() + "»?", "Будет удалена одна запись с ISBN " + selected.getIsbn())) return;
        runTask(new BackgroundTask<Void>() {
            protected Void call() throws Exception { access.delete(selected.getIsbn()); return null; }
        }, false, result -> refresh());
    }

    private void find() {
        if (search.getText().isBlank()) { error("Введите точное название"); return; }
        currentTitle = search.getText(); selectionMode = 1; refresh();
    }

    private void showAll() {
        selectionMode = 0; currentFilter = new BookFilter();
        authorFilter.clear(); genreFilter.clear(); yearFilter.clear(); typeFilter.setValue("Все типы"); loanFilter.setValue("Любая выдача");
        refresh();
    }

    private void range() {
        if (from.getText().isBlank() || to.getText().isBlank()) { error("Заполните обе границы диапазона"); return; }
        currentFrom = from.getText(); currentTo = to.getText(); selectionMode = 2; refresh();
    }

    private void last() {
        try { currentK = number(k.getText(), 0, LibraryData.MAX_BOOKS); }
        catch (IllegalArgumentException e) { error(e.getMessage()); return; }
        selectionMode = 3; refresh();
    }

    private void generate() {
        TextInputDialog dialog = new TextInputDialog("30"); dialog.initOwner(window);
        dialog.setTitle("Генерация книг"); dialog.setHeaderText("Новая библиотека заменит текущую после завершения.");
        dialog.setContentText("Количество книг (1–100 000):");
        modal(dialog::showAndWait).ifPresent(text -> {
            int count;
            try { count = number(text, 1, LibraryData.MAX_BOOKS); }
            catch (IllegalArgumentException e) { error(e.getMessage()); return; }
            runTask(new BackgroundTask<Void>() {
                protected Void call() throws Exception { access.generate(count); return null; }
            }, false, result -> { selectionMode = 0; currentFilter = new BookFilter(); refresh(); });
        });
    }

    private void load() {
        File file = modal(() -> fileChooser("Загрузить CSV").showOpenDialog(window));
        if (file == null) return;
        runTask(new BackgroundTask<ImportInfo>() {
            protected ImportInfo call() throws Exception { return access.importFile("csv", Files.readAllBytes(file.toPath()), true); }
        }, false, result -> {
            selectionMode = 0; currentFilter = new BookFilter(); refresh();
            if (result.warnings.length > 0) showMessage(Alert.AlertType.WARNING, "CSV загружен с предупреждениями", "Некоторые строки пропущены", String.join("\n", result.warnings));
        });
    }

    private void publish(LibraryView result) {
        // после перезапуска сервера ревизия начинается заново; задачи окна выполняются по очереди
        displayedRevision = result.revision;
        connectionStatus.setText("Связь установлена · ревизия " + result.revision + " · таблица и дерево получены с сервера");
        String isbn = table.getSelectionModel().getSelectedItem() == null ? null : table.getSelectionModel().getSelectedItem().getIsbn();
        applyView(result.toViewData(), selectionMode == 1 ? currentTitle : null);
        if (isbn != null) for (Book book : rows) if (isbn.equals(book.getIsbn())) { table.getSelectionModel().select(book); break; }
    }

    private void save() {
        FileChooser chooser = fileChooser("Сохранить всю библиотеку"); chooser.setInitialFileName("library.csv");
        File file = modal(() -> chooser.showSaveDialog(window)); if (file == null) return;
        runTask(new BackgroundTask<Void>() {
            protected Void call() throws Exception { Files.write(file.toPath(), access.exportFile("csv", 3)); return null; }
        }, false, result -> status.setText("Сохранена вся библиотека: " + file.getName()));
    }

    private void benchmark() {
        status.setText("Замеры на сервере: прогрев и пять повторов");
        runTask(new BackgroundTask<ExperimentData>() {
            protected ExperimentData call() throws Exception { return access.benchmark(); }
        }, false, this::showExperiment);
    }

    private void race() {
        status.setText("Эксперимент записи из четырёх потоков на сервере");
        runTask(new BackgroundTask<ExperimentData>() {
            protected ExperimentData call() throws Exception { return access.race(); }
        }, false, this::showExperiment);
    }

    private void showExperiment(ExperimentData result) {
        experimentResult = result; experimentText.setText(result.text);
        status.setText("Эксперимент завершён. Результаты можно сохранить в CSV."); updateButtons();
    }

    private void exportExperiment() {
        FileChooser chooser = fileChooser("Сохранить результаты эксперимента"); chooser.setInitialFileName("measurements.csv");
        File file = modal(() -> chooser.showSaveDialog(window)); if (file == null) return;
        String content = experimentResult.csv;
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
        task.setOnSucceeded(e -> { if (finishTask(task)) { handler.done(task.getValue()); runPendingRefresh(); } });
        task.setOnFailed(e -> {
            if (!finishTask(task)) return;
            status.setText("Запрос не завершён. После восстановления связи нажмите «Обновить».");
            connectionStatus.setText("Ответ не получен или сервер отклонил запрос. Последний снимок сохранён в окне.");
            showMessage(Alert.AlertType.ERROR, "Ошибка", "Не удалось выполнить операцию", task.getException().getMessage());
            runPendingRefresh();
        });
        task.setOnCancelled(e -> { if (finishTask(task)) { status.setText("Ожидание прервано. При необходимости обновите данные."); runPendingRefresh(); } });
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
        alert.getDialogPane().setContent(text); alert.setResizable(true); modal(alert::showAndWait);
    }


    private static class ImportPackage {
        byte[] bytes;
        ImportInfo info;
        ImportPackage(byte[] bytes, ImportInfo info) { this.bytes = bytes; this.info = info; }
    }

    private FlowPane filterRow() {
        authorFilter.setPromptText("Автор содержит"); authorFilter.setPrefWidth(160);
        genreFilter.setPromptText("Жанр содержит"); genreFilter.setPrefWidth(140);
        yearFilter.setPromptText("Год"); yearFilter.setPrefWidth(80);
        typeFilter.getItems().addAll("Все типы", "Обычная книга", "Антикварная книга", "Учебник"); typeFilter.setValue("Все типы");
        loanFilter.getItems().addAll("Любая выдача", "В библиотеке", "На руках"); loanFilter.setValue("Любая выдача");
        return new FlowPane(8, 8, authorFilter, genreFilter, yearFilter, typeFilter, loanFilter, filterButton);
    }

    private void filter() {
        BookFilter filter = new BookFilter();
        filter.author = authorFilter.getText(); filter.genre = genreFilter.getText();
        if (!yearFilter.getText().isBlank()) {
            try { filter.year = number(yearFilter.getText(), 1, Integer.MAX_VALUE); }
            catch (IllegalArgumentException e) { error(e.getMessage()); return; }
        }
        int type = typeFilter.getSelectionModel().getSelectedIndex();
        filter.type = type <= 0 ? null : new String[]{"BOOK", "ANTIQUARIAN", "TEXTBOOK"}[type - 1];
        int loan = loanFilter.getSelectionModel().getSelectedIndex();
        filter.onLoan = loan <= 0 ? null : loan == 2;
        selectionMode = 0; currentFilter = filter; refresh();
    }

    private void refresh() {
        if (busy || modalInput) { refreshPending = true; return; }
        refreshPending = false;
        status.setText("Обновление данных…");
        runTask(new BackgroundTask<LibraryView>() {
            protected LibraryView call() throws Exception {
                if (selectionMode == 1) return access.search(currentTitle);
                if (selectionMode == 2) return access.range(currentFrom, currentTo);
                if (selectionMode == 3) return access.last(currentK);
                return access.view(currentFilter);
            }
        }, true, this::publish);
    }

    private void refreshOnChange() {
        // повторное обновление откладывается, пока окно ожидает текущий запрос
        if (busy || modalInput) refreshPending = true;
        else refresh();
    }

    private void runPendingRefresh() {
        if (refreshPending && !busy && !modalInput) Platform.runLater(this::refresh);
    }

    private HBox connectionRow() {
        serverAddress.setPrefWidth(330); serverAddress.setPromptText("http://127.0.0.1:8080");
        return new HBox(8, new Label("Адрес сервера:"), serverAddress, connectButton);
    }

    private void reconnect() {
        if (busy) return;
        try {
            ApiClient next = new HttpApiClient(serverAddress.getText());
            connectAccess(next);
            connectionStatus.setText("Подключение к " + serverAddress.getText() + "…");
            refresh();
        } catch (IllegalArgumentException e) { error(e.getMessage()); }
    }

    private <T> T modal(java.util.function.Supplier<T> dialog) {
        // listener не запускает обновление поверх незавершённого ввода в модальном окне
        boolean previous = modalInput;
        modalInput = true;
        try { return dialog.get(); }
        finally { modalInput = previous; runPendingRefresh(); }
    }

    private VBox apiPanel() {
        Label heading = new Label("Проверка REST API"); heading.getStyleClass().add("section-title");
        Label info = new Label("Окно и сервер работают в отдельных процессах. Все действия с библиотекой передаются по HTTP; кнопка «Обновить» запрашивает актуальный снимок.");
        info.setWrapText(true);
        TextArea help = new TextArea("GET /api/books — список и фильтры\nGET /api/books/{isbn} — одна книга\nPOST /api/books — добавить (201 + Location)\nPUT /api/books/{isbn} — изменить Editable\nDELETE /api/books/{isbn} — удалить\nGET /api/books/range?from=А&to=Я\nGET /api/books/last?k=5\nGET /api/view — таблица и точный снимок дерева\nPOST /api/import?format=json&migrate=true — тело файла\nPOST /api/export?format=json&version=3 — получить файл\n\nISBN уникален и не меняется при редактировании. Название — ключ BST; совпадающие названия допустимы.");
        help.setEditable(false); help.setWrapText(true); help.getStyleClass().add("code-area");
        VBox panel = new VBox(12, heading, info, help); panel.setPadding(new Insets(16)); VBox.setVgrow(help, Priority.ALWAYS);
        return panel;
    }

    public static void main(String[] args) { launch(args); }
}
