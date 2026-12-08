package library;

import java.io.File;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.concurrent.*;
import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.stage.Stage;
import library.serialization.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class MigrationUiTest {
    @TempDir Path directory;

    // подменяем ответы пользователя, сами обработчики кнопок остаются настоящими
    static class Window extends Main {
        File file;
        boolean accept = true;
        int migrationVersion, downgradeVersion, choices;
        @Override File chooseSerializedFile(boolean saving, Serializer<LibraryData> serializer) { choices++; return file; }
        @Override boolean confirmMigration(int version) { migrationVersion = version; return accept; }
        @Override boolean confirmDowngrade(int version) { downgradeVersion = version; return accept; }
    }

    @BeforeAll static void start() { Platform.startup(() -> Platform.setImplicitExit(false)); }
    @AfterAll static void stop() { Platform.exit(); }

    // импорт v1 в обоих форматах вызывает подтверждение и восстанавливает книги
    @Test void importsOldFilesAfterConfirmation() throws Exception {
        for (String format : new String[]{"json", "bin"}) {
            Window window = fx(Window::new); Stage stage = fx(Stage::new);
            try {
                window.file = Path.of("src/test/resources/migration/books-v1." + format).toFile();
                fx(() -> { window.start(stage); box(window, "formatBox").setValue(format.toUpperCase()); button(window,"importButton").fire(); return null; });
                idle(window);
                assertEquals(1, window.migrationVersion);
                BstStore<String,Book> store = store(window);
                assertEquals(4, store.size());
                assertEquals(0.0, store.preOrder().get(0).getRating());
                assertEquals("", store.preOrder().get(0).getNote());
            } finally { fx(() -> { stage.close(); return null; }); }
        }
    }

    // отказ от миграции оставляет ту же ссылку на дерево и те же книги
    @Test void rejectedMigrationKeepsCurrentLibrary() throws Exception {
        Window window = fx(Window::new); Stage stage = fx(Stage::new);
        try {
            window.accept = false; window.file = Path.of("src/test/resources/migration/books-v1.json").toFile();
            fx(() -> { window.start(stage); return null; });
            BstStore<String,Book> before = store(window);
            before.add("Старая",new RegularBook("1","Старая","А",2020,"ж",false,""));
            fx(() -> { button(window,"importButton").fire(); return null; }); idle(window);
            assertSame(before, store(window)); assertEquals(1,before.size());
        } finally { fx(() -> { stage.close(); return null; }); }
    }

    // экспорт в обе старые схемы предупреждает о потере полей и не меняет источник
    @Test void exportsBothOldVersionsInBothFormats() throws Exception {
        for (int version : new int[]{1,2}) for (String format : new String[]{"JSON","BIN"}) {
            Window window = fx(Window::new); Stage stage = fx(Stage::new);
            try {
                window.file = directory.resolve(format+version+"."+format.toLowerCase()).toFile();
                fx(() -> { window.start(stage); return null; });
                Book original = new RegularBook("1","Книга","А",2020,"ж",false,"",4.5,"заметка");
                store(window).add(original.getTitle(),original);
                fx(() -> { box(window,"formatBox").setValue(format); box(window,"versionBox").setValue(version); button(window,"serializeButton").fire(); return null; });
                idle(window);
                assertEquals(version,window.downgradeVersion);
                Serializer<LibraryData> serializer = format.equals("JSON")?new JsonBookSerializer():new BinaryBookSerializer();
                LibraryData saved = serializer.load(window.file.toPath());
                assertEquals(version,saved.schema_version); assertNull(saved.books[0].note);
                if(version==1) assertNull(saved.books[0].rating); else assertEquals(4.5,saved.books[0].rating);
                assertSame(original,store(window).find("Книга")); assertEquals("заметка",original.getNote());
            } finally { fx(() -> { stage.close(); return null; }); }
        }
    }

    // при отказе от экспорта с потерей полей файл даже не выбирается
    @Test void rejectedDowngradeDoesNotWriteFile() throws Exception {
        Window window=fx(Window::new); Stage stage=fx(Stage::new);
        try {
            window.accept=false; window.file=directory.resolve("cancel.json").toFile();
            fx(() -> { window.start(stage); box(window,"versionBox").setValue(1); button(window,"serializeButton").fire(); return null; });
            assertEquals(1,window.downgradeVersion); assertEquals(0,window.choices); assertFalse(window.file.exists());
        } finally { fx(() -> { stage.close(); return null; }); }
    }

    // доступ к состоянию окна используется только для проверки обработчиков
    static Object field(Main window,String name) throws Exception { Field f=Main.class.getDeclaredField(name); f.setAccessible(true); return f.get(window); }
    static Button button(Main w,String name) throws Exception { return (Button)field(w,name); }
    @SuppressWarnings("unchecked") static ComboBox<Object> box(Main w,String name) throws Exception { return (ComboBox<Object>)field(w,name); }
    @SuppressWarnings("unchecked") static BstStore<String,Book> store(Main w) throws Exception { return (BstStore<String,Book>)field(w,"store"); }
    // ожидание ограничено по времени, чтобы зависшая задача не остановила все тесты
    static void idle(Main w) throws Exception { long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(20); while(fx(() -> (boolean)field(w,"busy"))) { if(System.nanoTime()>end)fail("тайм-аут задачи"); Thread.sleep(10); } }
    static <T> T fx(Callable<T> action) throws Exception { FutureTask<T> task=new FutureTask<>(action);Platform.runLater(task);return task.get(20,TimeUnit.SECONDS); }
}
