package library;

import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.stage.Stage;
import javafx.stage.Window;
import library.api.BookFilter;
import library.serialization.BookData;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static library.UiFixture.*;

// обработчики окна работают с сервисом, таблица остаётся только представлением
class UiIntegrationTest {
    @BeforeAll static void start() { Platform.startup(() -> Platform.setImplicitExit(false)); }
    @AfterAll static void stop() { Platform.exit(); }

    @Test void filtersRangeAndLastDoNotRemoveStoredBooks() throws Exception {
        UiFixture w=fx(UiFixture::new);Stage stage=fx(Stage::new);
        try {
            seed(w);fx(() -> {w.start(stage);return null;});idle(w);
            fx(() -> {((TextField)field(w,"search")).setText("Мартин Иден");button(w,"searchButton").fire();return null;});idle(w);
            assertEquals(1,fx(() -> table(w).getItems().size()));assertEquals(5,w.service.view(new BookFilter()).books.length);
            fx(() -> {((TextField)field(w,"from")).setText("Евгений Онегин");((TextField)field(w,"to")).setText("Мартин Иден");button(w,"rangeButton").fire();return null;});idle(w);
            assertEquals(3,fx(() -> table(w).getItems().size()));
            fx(() -> {((TextField)field(w,"k")).setText("2");button(w,"lastButton").fire();return null;});idle(w);
            assertEquals("Рассказы; избранное",fx(() -> table(w).getItems().getFirst().getTitle()));
            fx(() -> {button(w,"allButton").fire();return null;});idle(w);
            fx(() -> {table(w).getSelectionModel().select(table(w).getItems().stream().filter(b -> b instanceof AntiquarianBook).findFirst().orElseThrow());assertTrue(button(w,"editButton").isDisabled());return null;});
        }finally{fx(() -> {w.stop();stage.close();return null;});}
    }

    @Test void deleteButtonRemovesOnlyChosenBook() throws Exception {
        UiFixture w=fx(UiFixture::new);Stage stage=fx(Stage::new);
        try {
            seed(w);fx(() -> {w.start(stage);return null;});idle(w);
            fx(() -> {
                table(w).getSelectionModel().select(table(w).getItems().stream().filter(b -> b.getIsbn().equals("978-5-17")).findFirst().orElseThrow());
                Platform.runLater(() -> {
                    for(Window window:Window.getWindows().toArray(Window[]::new)) if(window.isShowing()&&window.getScene().getRoot() instanceof DialogPane pane) {
                        ButtonType yes=pane.getButtonTypes().stream().filter(t -> t.getButtonData()==ButtonBar.ButtonData.YES).findFirst().orElseThrow();
                        ((Button)pane.lookupButton(yes)).fire();return;
                    }
                });
                button(w,"deleteButton").fire();return null;
            });idle(w);
            assertEquals(4,w.service.view(new BookFilter()).books.length);assertEquals(4,fx(() -> table(w).getItems().size()));
        }finally{fx(() -> {w.stop();stage.close();return null;});}
    }

    @Test void largeServerSnapshotRendersWithoutLocalTree() throws Exception {
        UiFixture w=fx(UiFixture::new);Stage stage=fx(Stage::new);
        try {
            w.service.generate(100000);fx(() -> {w.start(stage);return null;});idle(w);
            assertEquals(100000,fx(() -> table(w).getItems().size()));
            assertEquals(100000,w.service.view(new BookFilter()).tree.size);
            fx(() -> {((TreeCanvas)field(w,"drawing")).focus("Книга 050000");return null;});
        }finally{fx(() -> {w.stop();stage.close();return null;});}
    }
}
