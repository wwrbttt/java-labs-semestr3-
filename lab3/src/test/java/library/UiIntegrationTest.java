package library;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ScrollBar;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

// проверяем реальные обработчики кнопок на отдельном окне
class UiIntegrationTest {
    @Test
    @SuppressWarnings("unchecked")
    void filtersWithoutLosingStoredBooksAndRendersLargeTree() throws Exception {
        CountDownLatch ready = new CountDownLatch(1);
        Platform.startup(() -> { Platform.setImplicitExit(false); ready.countDown(); });
        assertTrue(ready.await(10, TimeUnit.SECONDS));
        Main[] main = new Main[1]; Stage[] stage = new Stage[1];
        try {
            BstStore<String, Book> initial = new CsvFile().load(Path.of("examples/books.csv")).getStore();
            fx(() -> {
                main[0] = new Main(); stage[0] = new Stage(); main[0].start(stage[0]);
                install(main[0], initial); return null;
            });
            assertTrue(fx(() -> {
                Object drawing = field(main[0], "drawing");
                ScrollBar horizontal = (ScrollBar) field(drawing, "horizontal");
                ScrollBar vertical = (ScrollBar) field(drawing, "vertical");
                return horizontal.getValue() >= horizontal.getMin() && vertical.getValue() >= vertical.getMin();
            }));
            assertEquals(5, fx(() -> table(main[0]).getItems().size()));
            fx(() -> {
                ((TextField) field(main[0], "search")).setText("Мартин Иден");
                ((Button) field(main[0], "searchButton")).fire(); return null;
            });
            awaitIdle(main[0]);
            assertEquals(1, fx(() -> table(main[0]).getItems().size()));
            assertEquals(5, initial.size());
            fx(() -> {
                ((TextField) field(main[0], "from")).setText("Евгений Онегин");
                ((TextField) field(main[0], "to")).setText("Мартин Иден");
                ((Button) field(main[0], "rangeButton")).fire(); return null;
            });
            awaitIdle(main[0]);
            assertEquals(3, fx(() -> table(main[0]).getItems().size()));
            fx(() -> {
                ((TextField) field(main[0], "k")).setText("2");
                ((Button) field(main[0], "lastButton")).fire(); return null;
            });
            awaitIdle(main[0]);
            assertEquals(2, fx(() -> table(main[0]).getItems().size()));
            assertEquals("Рассказы; избранное", fx(() -> table(main[0]).getItems().getFirst().getTitle()));
            fx(() -> { ((Button) field(main[0], "allButton")).fire(); return null; });
            awaitIdle(main[0]);
            fx(() -> {
                Book antique = initial.find("Евгений Онегин"); table(main[0]).getSelectionModel().select(antique);
                assertTrue(((Button) field(main[0], "editButton")).isDisabled()); return null;
            });
            fx(() -> {
                answerDialog(ButtonBar.ButtonData.OK_DONE, "100000");
                ((Button) field(main[0], "generateButton")).fire();
                ((Button) field(main[0], "cancelButton")).fire();
                return null;
            });
            awaitIdle(main[0]);
            assertSame(initial, fx(() -> field(main[0], "store")));
            assertEquals(5, fx(() -> table(main[0]).getItems().size()));
            fx(() -> {
                table(main[0]).getSelectionModel().select(initial.find("Мартин Иден"));
                answerDialog(ButtonBar.ButtonData.YES, null);
                ((Button) field(main[0], "deleteButton")).fire(); return null;
            });
            awaitIdle(main[0]);
            assertEquals(4, initial.size());
            assertNull(initial.find("Мартин Иден"));
            Book spaced = new CsvFile().parseLine("BOOK;space;  Название с пробелами  ;Автор;2020;роман;false;;;подзаголовок", 2);
            initial.add(spaced.getTitle(), spaced);
            fx(() -> {
                install(main[0], initial);
                ((TextField) field(main[0], "search")).setText(spaced.getTitle());
                ((Button) field(main[0], "searchButton")).fire(); return null;
            });
            awaitIdle(main[0]);
            assertEquals(1, fx(() -> table(main[0]).getItems().size()));
            assertSame(spaced, fx(() -> table(main[0]).getItems().getFirst()));
            BstStore<String, Book> large = BookGenerator.generate(100000, WorkMonitor.NONE);
            ViewData view = ViewData.capture(large);
            fx(() -> {
                Field storeField = Main.class.getDeclaredField("store"); storeField.setAccessible(true); storeField.set(main[0], large);
                Method apply = Main.class.getDeclaredMethod("applyView", ViewData.class, String.class);
                apply.setAccessible(true); apply.invoke(main[0], view, null);
                ((TreeCanvas) field(main[0], "drawing")).focus("Книга 050000");
                return null;
            });
            assertEquals(100000, view.tree.size);
            assertEquals(100000, fx(() -> table(main[0]).getItems().size()));
        } finally {
            if (stage[0] != null) fx(() -> { stage[0].close(); return null; });
            Platform.exit();
        }
    }

    private static void answerDialog(ButtonBar.ButtonData answer, String text) {
        Platform.runLater(() -> {
            for (Window window : Window.getWindows()) {
                if (window.isShowing() && window.getScene().getRoot() instanceof DialogPane pane) {
                    if (text != null) ((TextField) pane.lookup(".text-field")).setText(text);
                    ButtonType button = pane.getButtonTypes().stream()
                        .filter(type -> type.getButtonData() == answer).findFirst().orElseThrow();
                    ((Button) pane.lookupButton(button)).fire(); return;
                }
            }
            throw new IllegalStateException("Диалог не открылся");
        });
    }

    private static Object field(Object main, String name) throws Exception {
        Field field = main.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(main);
    }

    @SuppressWarnings("unchecked")
    private static TableView<Book> table(Main main) throws Exception { return (TableView<Book>) field(main, "table"); }

    private static void install(Main main, BstStore<String, Book> store) throws Exception {
        Field field = Main.class.getDeclaredField("store"); field.setAccessible(true); field.set(main, store);
        Method apply = Main.class.getDeclaredMethod("applyView", ViewData.class, String.class);
        apply.setAccessible(true); apply.invoke(main, ViewData.capture(store), null);
    }

    private static void awaitIdle(Main main) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (fx(() -> (boolean) field(main, "busy"))) {
            if (System.nanoTime() > deadline) fail("Фоновая операция не завершилась");
            Thread.sleep(5);
        }
    }

    private static <T> T fx(java.util.concurrent.Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action); Platform.runLater(task); return task.get(15, TimeUnit.SECONDS);
    }
}
