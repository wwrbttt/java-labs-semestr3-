package library;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.DialogPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import javafx.event.ActionEvent;
import java.lang.reflect.Proxy;
import javafx.stage.Window;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MainTest {
    // подготовка запускается один раз перед тестами класса, завершение — после всех тестов
    @BeforeAll
    static void startJavaFx() throws Exception {
        // защёлка позволяет дождаться готовности javafx, не используя произвольную паузу
        CountDownLatch ready = new CountDownLatch(1);
        Platform.startup(() -> {
            // закрытие тестовой формы не должно останавливать javafx перед следующей проверкой
            Platform.setImplicitExit(false);
            ready.countDown();
        });
        assertTrue(ready.await(10, TimeUnit.SECONDS));
    }

    @AfterAll
    static void stopJavaFx() {
        Platform.exit();
    }

    @Test
    void cancelsBookFormWithoutCreatingBook() throws Exception {
        // нажатие выполнится, когда диалог откроется и начнёт обрабатывать события
        FutureTask<Void> click = new FutureTask<>(() -> {
            Window window = Window.getWindows().stream().filter(Window::isShowing).findFirst().orElseThrow();
            DialogPane pane = (DialogPane) window.getScene().getRoot();
            var cancel = pane.getButtonTypes().stream()
                .filter(button -> button.getButtonData() == ButtonBar.ButtonData.CANCEL_CLOSE)
                .findFirst().orElseThrow();
            ((Button) pane.lookupButton(cancel)).fire();
            return null;
        });
        FutureTask<Boolean> show = new FutureTask<>(() -> {
            Platform.runLater(click);
            return new BookDialog().show(null, null).isEmpty();
        });
        Platform.runLater(show);
        assertTrue(show.get(10, TimeUnit.SECONDS));
        click.get(10, TimeUnit.SECONDS);
    }

    @Test
    void enterDuringBackgroundTaskKeepsOriginalTask() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        FutureTask<Boolean> check = new FutureTask<>(() -> {
            Main main = new Main();
            Stage stage = new Stage();
            main.start(stage);
            Task<Boolean> slow = new Task<>() {
                protected Boolean call() throws Exception { release.await(); return true; }
            };
            try {
                Class<?> handler = Class.forName("library.Main$TaskHandler");
                Object callback = Proxy.newProxyInstance(handler.getClassLoader(), new Class<?>[]{handler}, (p, m, a) -> null);
                Method run = Main.class.getDeclaredMethod("runTask", Task.class, boolean.class, handler);
                run.setAccessible(true); run.invoke(main, slow, true, callback);
                Field searchField = Main.class.getDeclaredField("search"); searchField.setAccessible(true);
                TextField search = (TextField) searchField.get(main);
                search.setText("Книга"); search.fireEvent(new ActionEvent());
                Field active = Main.class.getDeclaredField("activeTask"); active.setAccessible(true);
                return active.get(main) == slow;
            } finally { release.countDown(); stage.close(); }
        });
        Platform.runLater(check);
        assertTrue(check.get(10, TimeUnit.SECONDS));
    }

    @Test
    void fileTaskKeepsProcessAliveUntilFinished() throws Exception {
        // элементы javafx создаём в его потоке; futuretask позволяет получить результат в тесте
        FutureTask<Main> create = new FutureTask<>(Main::new);
        Platform.runLater(create);
        Main main = create.get(10, TimeUnit.SECONDS);
        Task<Boolean> task = new Task<>() {
            @Override
            protected Boolean call() {
                return Thread.currentThread().isDaemon();
            }
        };
        // рефлексия даёт тесту доступ к закрытому методу без изменения интерфейса приложения
        Method start = Main.class.getDeclaredMethod("startTask", Task.class);
        start.setAccessible(true);
        start.invoke(main, task);
        // ограничение по времени не даст тесту ждать бесконечно при ошибке в потоке
        assertFalse(task.get(10, TimeUnit.SECONDS));
    }

    @Test
    @SuppressWarnings("unchecked")
    void sortsPrintRunsAsNumbers() throws Exception {
        // приведение из object к параметризованной таблице нельзя полностью проверить в рантайме
        // аннотация выше подавляет только это предупреждение компилятора в данном тесте
        FutureTask<Integer> sort = new FutureTask<>(() -> {
            Main main = new Main();
            Method setup = Main.class.getDeclaredMethod("setupTable");
            setup.setAccessible(true);
            setup.invoke(main);
            Field field = Main.class.getDeclaredField("table");
            field.setAccessible(true);
            TableView<Book> table = (TableView<Book>) field.get(main);
            table.getItems().add(new Textbook("1", "Большой", "Автор", 2020, "учебник", false, 2, 100, ""));
            table.getItems().add(new Textbook("2", "Малый", "Автор", 2020, "учебник", false, 10, 20, ""));
            // находим столбец тиража по названию, независимо от новых столбцов
            // при строковом сравнении первым было бы 100, при числовом должно быть 20
            table.getSortOrder().add(table.getColumns().stream().filter(c -> c.getText().equals("Тираж")).findFirst().orElseThrow());
            table.sort();
            return ((Textbook) table.getItems().getFirst()).getPrintRun();
        });
        Platform.runLater(sort);
        assertEquals(20, sort.get(10, TimeUnit.SECONDS));
    }
}
