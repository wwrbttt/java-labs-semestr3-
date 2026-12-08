package library;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.scene.control.TableView;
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
        Platform.startup(ready::countDown);
        assertTrue(ready.await(10, TimeUnit.SECONDS));
    }

    @AfterAll
    static void stopJavaFx() {
        Platform.exit();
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
            table.getItems().add(new Textbook("1", "Большой", "Автор", 2020, "учебник", false, 2, 100));
            table.getItems().add(new Textbook("2", "Малый", "Автор", 2020, "учебник", false, 10, 20));
            // выбираем столбец тиража: в нумерации с нуля у него индекс 8
            // при строковом сравнении первым было бы 100, при числовом должно быть 20
            table.getSortOrder().add(table.getColumns().get(8));
            table.sort();
            return ((Textbook) table.getItems().getFirst()).getPrintRun();
        });
        Platform.runLater(sort);
        assertEquals(20, sort.get(10, TimeUnit.SECONDS));
    }
}
