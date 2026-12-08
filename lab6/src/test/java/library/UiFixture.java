package library;

import java.io.File;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.concurrent.*;
import javafx.application.Platform;
import javafx.scene.control.*;
import library.server.*;
import library.client.ApiClient;
import library.serialization.*;
import static org.junit.jupiter.api.Assertions.fail;

// только выбор пути и ответы диалогов подменены; кнопки вызывают настоящий сервис
class UiFixture extends Main {
    static class TestService extends BookService implements ApiClient { TestService() { super(new LibraryStore()); } }
    TestService service = new TestService();
    File file;
    boolean accept = true;
    int migrationVersion, downgradeVersion, choices;
    UiFixture() { connectAccess(service); }
    @Override File chooseSerializedFile(boolean saving, Serializer<LibraryData> serializer) { choices++; return file; }
    @Override boolean confirmMigration(int version) { migrationVersion = version; return accept; }
    @Override boolean confirmDowngrade(int version) { downgradeVersion = version; return accept; }
    static Object field(Main w, String name) throws Exception { Field f = Main.class.getDeclaredField(name); f.setAccessible(true); return f.get(w); }
    static Button button(Main w, String name) throws Exception { return (Button) field(w, name); }
    @SuppressWarnings("unchecked") static ComboBox<Object> box(Main w, String name) throws Exception { return (ComboBox<Object>) field(w, name); }
    @SuppressWarnings("unchecked") static TableView<Book> table(Main w) throws Exception { return (TableView<Book>) field(w, "table"); }
    static void invoke(Main w, String name) throws Exception { Method m = Main.class.getDeclaredMethod(name); m.setAccessible(true); m.invoke(w); }
    static void seed(UiFixture w) throws Exception { w.service.importFile("csv", Files.readAllBytes(Path.of("examples/books.csv")), true); }
    static void idle(Main w) throws Exception {
        // несколько спокойных проходов учитывают отложенное обновление от listener
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(25); int quiet = 0;
        while (quiet < 4) {
            quiet = fx(() -> (boolean) field(w, "busy") || (boolean) field(w, "refreshPending")) ? 0 : quiet + 1;
            if (System.nanoTime() > end) fail("тайм-аут задачи окна");
            Thread.sleep(20);
        }
    }
    static <T> T fx(Callable<T> action) throws Exception { FutureTask<T> task = new FutureTask<>(action); Platform.runLater(task); return task.get(25, TimeUnit.SECONDS); }
}
