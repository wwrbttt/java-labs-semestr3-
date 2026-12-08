package library;

import java.lang.reflect.Method;
import javafx.application.Platform;
import javafx.stage.Stage;
import library.api.*;
import library.serialization.BookData;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static library.UiFixture.*;

class ClientRefreshTest {
    @BeforeAll static void start() { Platform.startup(() -> Platform.setImplicitExit(false)); }
    @AfterAll static void stop() { Platform.exit(); }

    // сервер после перезапуска начинает с ревизии 0; новый снимок всё равно должен применяться
    @Test void acceptsLowerRevisionFromRestartedServer() throws Exception {
        UiFixture w=fx(UiFixture::new);Stage stage=fx(Stage::new);
        try {
            fx(() -> {w.start(stage);return null;});idle(w);
            w.service.create(BookData.fromBook(new RegularBook("1","Книга","Автор",2020,"роман",false,"")));idle(w);
            LibraryView old=w.service.view(new BookFilter());old.revision=100;
            LibraryView fresh=new LibraryView();fresh.books=new BookData[0];fresh.tree=new TreeSnapshot(0);fresh.revision=0;
            fx(() -> {
                Method publish=Main.class.getDeclaredMethod("publish",LibraryView.class);publish.setAccessible(true);
                publish.invoke(w,old);publish.invoke(w,fresh);
                assertEquals(0,table(w).getItems().size());assertFalse((boolean)field(w,"refreshPending"));return null;
            });
        }finally{fx(() -> {w.stop();stage.close();return null;});}
    }
}
