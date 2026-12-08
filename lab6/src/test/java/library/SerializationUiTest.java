package library;

import java.nio.file.*;
import java.util.concurrent.*;
import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.stage.Stage;
import javafx.stage.Window;
import library.api.*;
import library.server.*;
import library.serialization.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static library.UiFixture.*;

class SerializationUiTest {
    @TempDir Path directory;
    @BeforeAll static void start() { Platform.startup(() -> Platform.setImplicitExit(false)); }
    @AfterAll static void stop() { Platform.exit(); }

    // фильтр окна не ограничивает экспорт всей библиотеки
    @Test void buttonsExportWholeLibraryAndRestoreBothFormats() throws Exception {
        UiFixture w=fx(UiFixture::new); Stage stage=fx(Stage::new);
        try {
            seed(w); fx(() -> { w.start(stage); return null; }); idle(w);
            TreeSnapshot initial=w.service.view(new BookFilter()).tree;
            for(String format:new String[]{"JSON","BIN"}) {
                fx(() -> { ((TextField)field(w,"search")).setText("Мартин Иден");button(w,"searchButton").fire();return null; }); idle(w);
                assertEquals(1,fx(() -> table(w).getItems().size()));
                w.file=directory.resolve("all."+format.toLowerCase()).toFile();
                fx(() -> { box(w,"formatBox").setValue(format);button(w,"serializeButton").fire();return null; });idle(w);
                Serializer<LibraryData> serializer=format.equals("JSON")?new JsonBookSerializer():new BinaryBookSerializer();
                assertEquals(5,serializer.load(w.file.toPath()).books.length);
                fx(() -> { button(w,"importButton").fire();return null; });idle(w);
                LibraryView result=w.service.view(new BookFilter());
                assertEquals(5,result.books.length); assertEquals(5,fx(() -> table(w).getItems().size()));
                assertArrayEquals(initial.counts,result.tree.counts);assertArrayEquals(initial.left,result.tree.left);
                assertEquals("ANTIQUARIAN",w.service.one("old-001").type);
            }
        }finally{fx(() -> {w.stop();stage.close();return null;});}
    }

    // ошибка файла показывает диалог и оставляет тот же согласованный снимок
    @Test void brokenImportPreservesLibraryAndShowsError() throws Exception {
        UiFixture w=fx(UiFixture::new);Stage stage=fx(Stage::new);
        try {
            seed(w);fx(() -> {w.start(stage);return null;});idle(w);
            long revision=w.service.view(new BookFilter()).revision;
            w.file=Path.of("src/test/resources/serialization/broken.json").toFile();
            fx(() -> {button(w,"importButton").fire();return null;});idle(w);
            assertEquals(revision,w.service.view(new BookFilter()).revision);
            assertEquals(5,fx(() -> table(w).getItems().size()));
            assertTrue(fx(() -> {
                boolean found=false;
                for(Window window:Window.getWindows().toArray(Window[]::new)) if(window.isShowing()&&window.getScene().getRoot() instanceof DialogPane pane) {
                    found=pane.getContent() instanceof TextArea text&&!text.getText().isBlank();
                    ((Button)pane.lookupButton(ButtonType.OK)).fire();
                }
                return found;
            }));
        }finally{fx(() -> {w.stop();stage.close();return null;});}
    }

    // отменяется только проверка файла: запрос применения ещё не выполнялся
    @Test void cancellingPreviewDoesNotImportAnything() throws Exception {
        UiFixture w=fx(UiFixture::new);Stage stage=fx(Stage::new);CountDownLatch entered=new CountDownLatch(1);
        UiFixture.TestService slow=new UiFixture.TestService() {
            @Override public ImportInfo preview(String format,byte[] bytes) throws Exception {
                entered.countDown();new CountDownLatch(1).await();return super.preview(format,bytes);
            }
        };
        try {
            slow.importFile("csv",Files.readAllBytes(Path.of("examples/books.csv")),true);
            fx(() -> {w.connectAccess(slow);w.start(stage);return null;});idle(w);
            long revision=slow.view(new BookFilter()).revision;w.file=Path.of("examples/books-v3.json").toFile();
            fx(() -> {button(w,"importButton").fire();return null;});assertTrue(entered.await(5,TimeUnit.SECONDS));
            fx(() -> {button(w,"cancelButton").fire();return null;});idle(w);
            assertEquals(revision,slow.view(new BookFilter()).revision);assertEquals(5,fx(() -> table(w).getItems().size()));
        }finally{fx(() -> {w.stop();stage.close();return null;});}
    }

    // на небольшом окне вкладка файлов прокручивается, сохраняя высоту фрагмента
    @Test void smallWindowKeepsPreviewReadable() throws Exception {
        UiFixture w=fx(UiFixture::new);Stage stage=fx(Stage::new);
        try {
            fx(() -> {w.start(stage);stage.setWidth(1050);stage.setHeight(720);return null;});idle(w);
            fx(() -> {
                TabPane tabs=(TabPane)field(w,"tabs");tabs.getSelectionModel().select(1);
                ScrollPane scroll=(ScrollPane)tabs.getTabs().get(1).getContent();scroll.resize(1000,480);scroll.applyCss();scroll.layout();
                assertTrue(scroll.getContent().getBoundsInLocal().getHeight()>scroll.getViewportBounds().getHeight());
                assertTrue(((TextArea)field(w,"jsonPreview")).getHeight()>=80);assertTrue(scroll.isFitToWidth());return null;
            });
        }finally{fx(() -> {w.stop();stage.close();return null;});}
    }

    // внешнее изменение сервиса автоматически обновляет окно, даже если оно было занято
    @Test void externalChangeRefreshesGuiAfterBusyTask() throws Exception {
        UiFixture w=fx(UiFixture::new);Stage stage=fx(Stage::new);
        try {
            fx(() -> {w.start(stage);return null;});idle(w);
            BookData book=BookData.fromBook(new RegularBook("external","Внешняя книга","Автор",2020,"жанр",false,""));
            w.service.create(book);idle(w);
            assertEquals("external",fx(() -> table(w).getItems().getFirst().getIsbn()));
            fx(() -> {java.lang.reflect.Field busy=Main.class.getDeclaredField("busy");busy.setAccessible(true);busy.set(w,true);return null;});
            book=BookData.fromBook(new RegularBook("second","Ещё книга","Автор",2020,"жанр",false,""));w.service.create(book);
            fx(() -> null);
            assertTrue(fx(() -> (boolean)field(w,"refreshPending")));
            fx(() -> {java.lang.reflect.Field busy=Main.class.getDeclaredField("busy");busy.setAccessible(true);busy.set(w,false);invoke(w,"runPendingRefresh");return null;});idle(w);
            assertEquals(2,fx(() -> table(w).getItems().size()));
        }finally{fx(() -> {w.stop();stage.close();return null;});}
    }
    // внешний rest-сигнал не запускает refresh во время подтверждения пользователя
    @Test void modalInputDefersExternalRefresh() throws Exception {
        UiFixture w=fx(UiFixture::new);Stage stage=fx(Stage::new);
        try {
            fx(() -> {w.start(stage);return null;});idle(w);
            FutureTask<Boolean> check=new FutureTask<>(() -> {
                try { return !(boolean)field(w,"busy") && (boolean)field(w,"refreshPending"); }
                finally {
                    for(Window window:Window.getWindows().toArray(Window[]::new)) if(window.isShowing()&&window.getScene().getRoot() instanceof DialogPane pane) {
                        ButtonType yes=pane.getButtonTypes().stream().filter(t -> t.getButtonData()==ButtonBar.ButtonData.YES).findFirst().orElseThrow();
                        ((Button)pane.lookupButton(yes)).fire();
                    }
                }
            });
            fx(() -> {
                Platform.runLater(() -> {
                    try { w.service.create(BookData.fromBook(new RegularBook("signal","Сигнал","Автор",2020,"жанр",false,""))); }
                    catch(Exception e) { throw new RuntimeException(e); }
                    Platform.runLater(check);
                });
                java.lang.reflect.Method confirm=Main.class.getDeclaredMethod("confirm",String.class,String.class,String.class);confirm.setAccessible(true);
                assertEquals(true,confirm.invoke(w,"Проверка","Сохранить?","Проверка ожидания обновления"));return null;
            });
            assertTrue(check.get(5,TimeUnit.SECONDS));idle(w);
            assertEquals(1,fx(() -> table(w).getItems().size()));
        }finally{fx(() -> {w.stop();stage.close();return null;});}
    }

}
