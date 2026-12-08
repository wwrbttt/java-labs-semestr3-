package library;

import java.nio.file.*;
import javafx.application.Platform;
import javafx.stage.Stage;
import library.api.*;
import library.serialization.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static library.UiFixture.*;

class MigrationUiTest {
    @TempDir Path directory;
    @BeforeAll static void start() { Platform.startup(() -> Platform.setImplicitExit(false)); }
    @AfterAll static void stop() { Platform.exit(); }

    // согласие на миграцию проходит через кнопки и тот же сервис, что использует rest
    @Test void importsOldFilesAfterConfirmation() throws Exception {
        for (String format : new String[]{"json", "bin"}) {
            UiFixture w = fx(UiFixture::new); Stage stage = fx(Stage::new);
            try {
                fx(() -> { w.start(stage); return null; }); idle(w);
                w.file = Path.of("src/test/resources/migration/books-v1." + format).toFile();
                fx(() -> { box(w,"formatBox").setValue(format.toUpperCase()); button(w,"importButton").fire(); return null; }); idle(w);
                assertEquals(1,w.migrationVersion);
                LibraryView view = w.service.view(new BookFilter());
                assertEquals(4, view.books.length);
                assertEquals(0.0, view.books[0].rating); assertEquals("",view.books[0].note);
                assertEquals(4,fx(() -> table(w).getItems().size()));
            } finally { fx(() -> { w.stop(); stage.close(); return null; }); }
        }
    }

    // отказ принимается до запроса, который заменяет хранилище
    @Test void rejectedMigrationKeepsCurrentLibrary() throws Exception {
        UiFixture w=fx(UiFixture::new); Stage stage=fx(Stage::new);
        try {
            seed(w); long revision=w.service.view(new BookFilter()).revision;
            fx(() -> { w.start(stage); return null; }); idle(w);
            w.accept=false; w.file=Path.of("src/test/resources/migration/books-v1.json").toFile();
            fx(() -> { button(w,"importButton").fire(); return null; }); idle(w);
            assertEquals(revision,w.service.view(new BookFilter()).revision);
            assertEquals(5,fx(() -> table(w).getItems().size()));
        } finally { fx(() -> { w.stop(); stage.close(); return null; }); }
    }

    // обе старые схемы экспортируются без потери полей текущей библиотеки
    @Test void exportsBothOldVersionsInBothFormats() throws Exception {
        UiFixture w=fx(UiFixture::new); Stage stage=fx(Stage::new);
        try {
            seed(w); fx(() -> { w.start(stage); return null; }); idle(w);
            long revision=w.service.view(new BookFilter()).revision;
            for(int version:new int[]{1,2}) for(String format:new String[]{"JSON","BIN"}) {
                w.file=directory.resolve(format+version+"."+format.toLowerCase()).toFile();
                fx(() -> { box(w,"formatBox").setValue(format); box(w,"versionBox").setValue(version); button(w,"serializeButton").fire(); return null; }); idle(w);
                Serializer<LibraryData> serializer=format.equals("JSON")?new JsonBookSerializer():new BinaryBookSerializer();
                LibraryData data=serializer.load(w.file.toPath());
                assertEquals(version,w.downgradeVersion); assertEquals(version,data.schema_version); assertNull(data.books[0].note);
                assertEquals(revision,w.service.view(new BookFilter()).revision);
                assertNotNull(w.service.view(new BookFilter()).books[0].note);
            }
        } finally { fx(() -> { w.stop(); stage.close(); return null; }); }
    }

    // при отказе путь не выбирается и файл не создаётся
    @Test void rejectedDowngradeDoesNotWriteFile() throws Exception {
        UiFixture w=fx(UiFixture::new); Stage stage=fx(Stage::new);
        try {
            fx(() -> { w.start(stage); return null; }); idle(w);
            w.accept=false; w.file=directory.resolve("cancel.json").toFile();
            fx(() -> { box(w,"versionBox").setValue(1); button(w,"serializeButton").fire(); return null; });
            assertEquals(1,w.downgradeVersion); assertEquals(0,w.choices); assertFalse(w.file.exists());
        } finally { fx(() -> { w.stop(); stage.close(); return null; }); }
    }
}
