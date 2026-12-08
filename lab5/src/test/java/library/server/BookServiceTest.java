package library.server;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import library.*;
import library.api.*;
import library.serialization.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BookServiceTest {
    private BookService service() { return new BookService(new LibraryStore()); }
    private BookData book(String isbn, String title) { return BookData.fromBook(new RegularBook(isbn,title,"Автор",2024,"роман",false,"")); }

    // одинаковые названия допустимы, но isbn остаётся уникальным идентификатором
    @Test void titleDuplicatesAreAllowedAndIsbnDuplicatesAreRejected() throws Exception {
        BookService service=service();service.create(book("1","Книга"));service.create(book("2","Книга"));
        assertEquals(2,service.search("Книга").books.length);
        assertEquals(409,assertThrows(ApiException.class,()->service.create(book("1","Другая"))).status);
    }

    // редактирование меняет ключ дерева, сохраняя идентификатор
    @Test void updateMovesBookToNewTitleAndKeepsId() throws Exception {
        BookService service=service();service.create(book("1","А"));service.update("1",book("1","Я"));
        assertEquals(0,service.search("А").books.length);assertEquals(1,service.search("Я").books.length);
        assertEquals(400,assertThrows(ApiException.class,()->service.update("1",book("2","Я"))).status);
    }

    // запрет редактирования проверяется сервисом, а не только кнопкой окна
    @Test void antiquarianBookCannotBeUpdated() throws Exception {
        BookService service=service();BookData data=BookData.fromBook(new AntiquarianBook("old","Старая","Автор",1800,"поэзия",false,""));
        LibraryData imported=new LibraryData();imported.schema_version=3;imported.books=new BookData[]{data};
        service.importFile("json",new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsBytes(imported),true);
        assertEquals(422,assertThrows(ApiException.class,()->service.update("old",data)).status);
    }

    // импорт с дублирующимся isbn не заменяет уже существующую библиотеку
    @Test void duplicateImportIsAtomic() throws Exception {
        BookService service=service();service.create(book("keep","Старая"));
        LibraryData data=new LibraryData();data.schema_version=3;data.books=new BookData[]{book("1","А"),book("1","Б")};
        byte[] bytes=new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsBytes(data);
        assertEquals(409,assertThrows(ApiException.class,()->service.importFile("json",bytes,true)).status);
        assertEquals("Старая",service.one("keep").title);
    }

    // без согласия старый файл только проверяется; после согласия получает новые поля
    @Test void previewAndMigrationConsentDoNotPublishPrematurely() throws Exception {
        BookService service=service();service.create(book("1","Книга"));
        byte[] bytes=service.exportFile("json",1);service.delete("1");
        assertEquals(1,service.preview("json",bytes).schema_version);
        assertEquals(0,service.view(null).books.length);
        assertEquals("MIGRATION_REQUIRED",assertThrows(ApiException.class,()->service.importFile("json",bytes,false)).code);
        service.importFile("json",bytes,true);assertEquals(0.0,service.one("1").rating);assertEquals("",service.one("1").note);
    }

    // полученные dto не открывают доступ к объектам внутри сервиса
    @Test void responseIsAnIndependentSnapshot() throws Exception {
        BookService service=service();service.create(book("1","Книга"));
        LibraryView view=service.view(null);view.books[0].title="Испорчено";view.tree.keys[0]="Испорчено";
        assertEquals("Книга",service.one("1").title);assertEquals("Книга",service.view(null).tree.keys[0]);
    }

    // после каждой успешной записи слушатель получает уведомление и новую ревизию
    @Test void listenersSeeCommittedChanges() throws Exception {
        BookService service=service();AtomicInteger calls=new AtomicInteger();Runnable listener=calls::incrementAndGet;
        service.addChangeListener(listener);service.create(book("1","Книга"));service.update("1",book("1","Другая"));service.delete("1");
        assertEquals(3,calls.get());assertEquals(3,service.view(null).revision);
        service.removeChangeListener(listener);service.create(book("2","Книга"));assertEquals(3,calls.get());
    }

    // параллельные записи и снимки остаются согласованными
    @Test void concurrentWritesAndSnapshotsKeepTreeConsistent() throws Exception {
        BookService service=service();ExecutorService pool=Executors.newFixedThreadPool(5);
        try {
            Future<?>[] writers=new Future[4];
            for(int thread=0;thread<4;thread++) {int id=thread;writers[thread]=pool.submit(()->{
                for(int i=0;i<25;i++)try{service.create(book(id+"-"+i,"Книга "+i));}catch(Exception e){throw new RuntimeException(e);}
            });}
            Future<?> reader=pool.submit(()->{for(int i=0;i<100;i++)try{
                LibraryView view=service.view(null);assertEquals(view.books.length,view.tree.size);
            }catch(Exception e){throw new RuntimeException(e);}});
            for(Future<?> writer:writers)writer.get(10,TimeUnit.SECONDS);reader.get(10,TimeUnit.SECONDS);
            assertEquals(100,service.view(null).books.length);assertEquals(100,service.view(null).revision);
        } finally {pool.shutdownNow();}
    }

    // при гонке одинаковых isbn только одна вставка может завершиться успешно
    @Test void concurrentDuplicateCreatesHaveOneWinner() throws Exception {
        BookService service=service();ExecutorService pool=Executors.newFixedThreadPool(2);AtomicInteger success=new AtomicInteger();
        try {
            Callable<Void> action=()->{try{service.create(book("same","Книга"));success.incrementAndGet();}catch(ApiException e){assertEquals(409,e.status);}return null;};
            Future<Void> a=pool.submit(action),b=pool.submit(action);a.get();b.get();
            assertEquals(1,success.get());assertEquals(1,service.view(null).books.length);
        } finally {pool.shutdownNow();}
    }

    // каждый поддерживаемый формат проходит экспорт и импорт через сервис
    @Test void jsonBinAndCsvRoundtripThroughService() throws Exception {
        for(String format:new String[]{"json","bin","csv"}) {
            BookService service=service();service.create(book("1","Книга"));byte[] bytes=service.exportFile(format,3);service.delete("1");
            service.importFile(format,bytes,true);assertEquals("Книга",service.one("1").title);
        }
    }
    // допустимый для json текст с переводом строки даёт понятную ошибку экспорта csv
    @Test void multilineCsvExportReturnsClientErrorAndKeepsData() throws Exception {
        BookService service=service();BookData data=book("1","Книга");data.note="первая строка\nвторая строка";service.create(data);
        ApiException error=assertThrows(ApiException.class,()->service.exportFile("csv",3));
        assertEquals(400,error.status);assertEquals("CSV_MULTILINE_NOT_SUPPORTED",error.code);
        assertEquals(data.note,service.one("1").note);
        assertTrue(service.exportFile("json",3).length>0);
        assertTrue(service.exportFile("bin",3).length>0);
    }

    // неверная версия отклоняется до экспорта в любом формате, включая csv
    @Test void invalidExportVersionsAreRejectedForEveryFormat() {
        BookService service=service();
        for(String format:new String[]{"csv","json","bin"}) {
            for(int version:new int[]{0,4}) {
                ApiException error=assertThrows(ApiException.class,()->service.exportFile(format,version));
                assertEquals(400,error.status);assertEquals("INVALID_DATA",error.code);
            }
        }
    }

}
