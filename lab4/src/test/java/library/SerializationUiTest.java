package library;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.concurrent.*;
import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.stage.Stage;
import javafx.stage.Window;
import library.serialization.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class SerializationUiTest {
    @TempDir Path directory;

    // подменяем только системный выбор пути, остальные обработчики настоящие
    static class TestWindow extends Main {
        File selectedFile;
        @Override boolean confirmMigration(int version) { return true; }
        // подставляет выбранный путь без открытия системного диалога
        @Override File chooseSerializedFile(boolean saving, Serializer<LibraryData> serializer) { return selectedFile; }
    }

    // запускает javafx перед проверками окна
    @BeforeAll static void start() throws Exception {
        CountDownLatch ready = new CountDownLatch(1);
        Platform.startup(() -> { Platform.setImplicitExit(false); ready.countDown(); });
        assertTrue(ready.await(10, TimeUnit.SECONDS));
    }

    // останавливает javafx после проверок
    @AfterAll static void stop() { Platform.exit(); }

    @Test
    // проверяет кнопки импорта и полного экспорта при фильтре таблицы
    void realButtonsExportEntireFilteredLibraryAndImportBothFormats() throws Exception {
        TestWindow main = fx(TestWindow::new); Stage stage = fx(Stage::new);
        try {
            BstStore<String, Book> initial = new CsvFile().load(Path.of("examples/books.csv")).getStore();
            fx(() -> { main.start(stage); install(main, initial); return null; });
            for (String format : new String[]{"JSON", "BIN"}) {
                fx(() -> {
                    ((TextField) field(main, "search")).setText("Мартин Иден"); button(main, "searchButton").fire(); return null;
                });
                idle(main);
                assertEquals(1, fx(() -> table(main).getItems().size()));
                Path file = directory.resolve("all." + format.toLowerCase());
                fx(() -> {
                    main.selectedFile = file.toFile();
                    ((ComboBox<String>) field(main, "formatBox")).setValue(format);
                    button(main, "serializeButton").fire(); return null;
                });
                idle(main);
                Serializer<LibraryData> serializer = format.equals("JSON") ? new JsonBookSerializer() : new BinaryBookSerializer();
                assertEquals(5, serializer.load(file).books.length);
                fx(() -> { install(main, new BstStore<>()); button(main, "importButton").fire(); return null; });
                idle(main);
                assertEquals(5, fx(() -> table(main).getItems().size()));
                BstStore<String, Book> restored = (BstStore<String, Book>) fx(() -> field(main, "store"));
                assertTrue(restored.validate());
                assertArrayEquals(initial.snapshot().counts, restored.snapshot().counts);
                assertArrayEquals(initial.snapshot().left, restored.snapshot().left);
                assertInstanceOf(AntiquarianBook.class, restored.find("Евгений Онегин"));
            }
        } finally { fx(() -> { stage.close(); return null; }); }
    }

    @Test
    // проверяем сообщение об ошибке и сохранность текущей библиотеки
    void brokenImportShowsErrorAndPreservesTableAndTree() throws Exception {
        TestWindow main = fx(TestWindow::new); Stage stage = fx(Stage::new);
        BstStore<String, Book> initial = new CsvFile().load(Path.of("examples/books.csv")).getStore();
        try {
            fx(() -> {
                main.start(stage); install(main, initial);
                main.selectedFile = Path.of(getClass().getResource("/serialization/broken.json").toURI()).toFile();
                button(main, "importButton").fire(); return null;
            });
            idle(main);
            assertSame(initial, fx(() -> field(main, "store")));
            assertEquals(5, fx(() -> table(main).getItems().size()));
            assertTrue(fx(() -> {
                boolean error = false;
                for (Window window : Window.getWindows().toArray(Window[]::new)) {
                    if (window.isShowing() && window.getScene().getRoot() instanceof DialogPane pane) {
                        error = pane.getContent() instanceof TextArea area && area.getText().contains("MALFORMED_FILE");
                        ((Button) pane.lookupButton(ButtonType.OK)).fire();
                    }
                }
                return error;
            }));
            assertFalse(fx(() -> button(main, "importButton").isDisabled()));
        } finally { fx(() -> { stage.close(); return null; }); }
    }

    @Test
    // проверяет, что отменённый импорт не заменяет библиотеку
    void cancelledImportKeepsExistingLibrary() throws Exception {
        TestWindow main = fx(TestWindow::new); Stage stage = fx(Stage::new);
        CountDownLatch loading = new CountDownLatch(1);
        BstStore<String, Book> initial = new CsvFile().load(Path.of("examples/books.csv")).getStore();
        Serializer<LibraryData> slow = new Serializer<>() {
            public String format() { return "json"; }
            public void save(LibraryData data, Path path) {}
            public LibraryData load(Path path) throws java.io.IOException {
                loading.countDown();
                try { new CountDownLatch(1).await(); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new java.io.IOException("отмена", e); }
                throw new java.io.IOException("не ожидалось");
            }
        };
        try {
            fx(() -> {
                main.start(stage); install(main, initial);
                Method load = Main.class.getDeclaredMethod("loadSerialized", Path.class, Serializer.class);
                load.setAccessible(true); load.invoke(main, directory.resolve("slow.json"), slow); return null;
            });
            assertTrue(loading.await(5, TimeUnit.SECONDS));
            fx(() -> { button(main, "cancelButton").fire(); return null; });
            idle(main);
            assertSame(initial, fx(() -> field(main, "store")));
            assertEquals(5, fx(() -> table(main).getItems().size()));
        } finally { fx(() -> { stage.close(); return null; }); }
    }

    @Test
    // проверяет прокрутку и читаемость фрагмента в маленьком окне
    void smallWindowKeepsFilePreviewReadableAndAllowsScrolling() throws Exception {
        TestWindow main = fx(TestWindow::new); Stage stage = fx(Stage::new);
        try {
            fx(() -> {
                main.start(stage);
                stage.setWidth(1050); stage.setHeight(720);
                TabPane tabs = (TabPane) field(main, "tabs"); tabs.getSelectionModel().select(1);
                ScrollPane scroll = (ScrollPane) tabs.getTabs().get(1).getContent();
                scroll.resize(1000, 480); scroll.applyCss(); scroll.layout();
                assertTrue(scroll.getContent().getBoundsInLocal().getHeight() > scroll.getViewportBounds().getHeight());
                TextArea preview = (TextArea) field(main, "jsonPreview");
                assertTrue(preview.getHeight() >= 80, "фрагмент файла должен оставаться читаемым");
                assertTrue(scroll.isFitToWidth());
                return null;
            });
        } finally { fx(() -> { stage.close(); return null; }); }
    }

    // получает поле окна для проверки его состояния
    private static Object field(Main main, String name) throws Exception {
        Field field = Main.class.getDeclaredField(name); field.setAccessible(true); return field.get(main);
    }
    // получает кнопку окна по имени поля
    private static Button button(Main main, String name) throws Exception { return (Button) field(main, name); }
    @SuppressWarnings("unchecked")
    // получает таблицу книг из окна
    private static TableView<Book> table(Main main) throws Exception { return (TableView<Book>) field(main, "table"); }
    // устанавливает дерево и обновляет представление для теста
    private static void install(Main main, BstStore<String, Book> tree) throws Exception {
        Field store = Main.class.getDeclaredField("store"); store.setAccessible(true); store.set(main, tree);
        Method apply = Main.class.getDeclaredMethod("applyView", ViewData.class, String.class);
        apply.setAccessible(true); apply.invoke(main, ViewData.capture(tree), null);
    }
    // ожидает завершения фоновой задачи окна
    private static void idle(Main main) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (fx(() -> (boolean) field(main, "busy"))) {
            if (System.nanoTime() > deadline) fail("Задача не завершилась");
            Thread.sleep(10);
        }
    }
    // выполняет действие в потоке интерфейса javafx
    private static <T> T fx(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action); Platform.runLater(task); return task.get(20, TimeUnit.SECONDS);
    }
}
