package library.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import library.api.*;
import library.serialization.*;
import library.server.ServerApp;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import static org.junit.jupiter.api.Assertions.*;

// настоящий spring-сервер и сетевой клиент работают через случайный localhost-порт
@SpringBootTest(classes=ServerApp.class, webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
class RealServerClientTest {
    @LocalServerPort int port;
    @TempDir Path directory;
    private HttpApiClient api;
    private final ObjectMapper mapper=new ObjectMapper();

    // перед каждым сценарием очищаем сервер через тот же api, которым пользуется окно
    @BeforeEach void connectAndClear() throws Exception {
        api=new HttpApiClient("http://127.0.0.1:"+port);
        api.importFile("json","{\"schema_version\":3,\"books\":[]}".getBytes(StandardCharsets.UTF_8),true);
    }

    // запись содержит все поля, включая тип и новые значения четвёртой лабы
    private BookData book(String isbn,String title) {
        BookData book=new BookData();book.type="BOOK";book.isbn=isbn;book.title=title;
        book.authors="Автор + один";book.year=2020;book.genre="роман";book.onLoan=false;
        book.subtitle="подзаголовок";book.rating=4.5;book.note="заметка; цитата \"один\"";
        return book;
    }

    private byte[] fixture(String name) throws Exception {
        try(var in=getClass().getResourceAsStream("/migration/"+name)) {assertNotNull(in);return in.readAllBytes();}
    }

    // ошибки сервера должны сохранять статус и машинный код на стороне клиента
    private ApiException failure(int status,String code,org.junit.jupiter.api.function.Executable action) {
        ApiException error=assertThrows(ApiException.class,action);
        assertEquals(status,error.getStatus());assertEquals(code,error.getCode());return error;
    }

    // post возвращает 201 и location, после чего книга читается настоящим клиентом
    @Test void creationReturnsLocationAndPreservesAllFields() throws Exception {
        BookData expected=book("тест + 1","Книга + первая");expected.type="TEXTBOOK";expected.course=2;expected.printRun=1000;
        HttpRequest request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/books"))
            .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofByteArray(mapper.writeValueAsBytes(expected))).build();
        HttpResponse<String> response=HttpClient.newHttpClient().send(request,HttpResponse.BodyHandlers.ofString());
        assertEquals(201,response.statusCode());String location=response.headers().firstValue("Location").orElseThrow();
        assertEquals("/api/books/"+expected.isbn,URI.create(location).getPath());
        BookData actual=api.one(expected.isbn);
        assertEquals(mapper.valueToTree(expected),mapper.valueToTree(actual));
        assertEquals(1,api.view(null).books.length);
    }

    // снимок показывает реальные связи bst и несколько книг в одном узле
    @Test void treeSnapshotAdditionalOperationsRenameAndDeleteWorkOverHttp() throws Exception {
        api.create(book("m1","М"));api.create(book("a","А"));api.create(book("z","Я"));api.create(book("m2","М"));
        LibraryView view=api.view(null);
        assertArrayEquals(new Object[]{"А","М","Я"},view.tree.keys);
        assertArrayEquals(new int[]{1,2,1},view.tree.counts);
        assertEquals(1,view.tree.root);assertArrayEquals(new int[]{-1,0,-1},view.tree.left);
        assertArrayEquals(new int[]{-1,2,-1},view.tree.right);assertArrayEquals(new int[]{1,-1,1},view.tree.parent);
        assertEquals(4,view.tree.size);assertEquals(2,api.search("М").books.length);
        assertEquals(3,api.range("М","Я").books.length);assertEquals(2,api.last(2).books.length);
        LibraryView found=api.search("М");assertTrue(found.tree.visited[found.tree.root]);
        BookData changed=api.one("a");changed.title="Б";api.update("a",changed);
        assertEquals(0,api.search("А").books.length);assertEquals("Б",api.one("a").title);
        api.delete("m1");assertEquals(1,api.search("М").books.length);
        api.delete("m2");assertEquals(0,api.search("М").books.length);assertEquals(2,api.view(null).tree.size);
        assertArrayEquals(new Object[]{"Б","Я"},api.view(null).tree.keys);
    }

    // фильтры передаются через сеть и не сокращают полный снимок дерева
    @Test void filtersUseServerAndKeepCompleteTree() throws Exception {
        api.create(book("1","Первая книга"));BookData second=book("2","Вторая книга");second.onLoan=true;second.genre="учебник";api.create(second);
        BookFilter filter=new BookFilter();filter.title="вторая";filter.author="Автор +";filter.genre="учебник";filter.year=2020;filter.onLoan=true;filter.type="BOOK";
        LibraryView result=api.view(filter);assertEquals(1,result.books.length);assertEquals("2",result.books[0].isbn);assertEquals(2,result.tree.size);
    }

    // запреты, дубликаты и отсутствие записей проходят до клиента с нужными статусами
    @Test void serverValidationConflictsReadOnlyAndMissingAreReported() throws Exception {
        BookData old=book("old","Старинная");old.type="ANTIQUARIAN";
        LibraryData imported=new LibraryData();imported.schema_version=3;imported.books=new BookData[]{old};
        api.importFile("json",mapper.writeValueAsBytes(imported),true);
        failure(422,"READ_ONLY",()->api.update("old",old));
        failure(409,"DUPLICATE_ISBN",()->api.create(old));
        BookData bad=book("bad","Неверная");bad.rating=6.0;
        failure(400,"INVALID_DATA",()->api.create(bad));
        failure(404,"NOT_FOUND",()->api.one("missing"));
        failure(404,"NOT_FOUND",()->api.delete("missing"));
        failure(400,"INVALID_DATA",()->api.range("Я","А"));
        assertEquals(1,api.view(null).tree.size);
    }

    // антикварные книги попадают в библиотеку только через импорт, тип существующей книги не меняется
    @Test void readOnlyCreationAndTypeChangeAreRejected() throws Exception {
        BookData antique=book("old","Старинная");antique.type="ANTIQUARIAN";
        failure(422,"READ_ONLY_CREATION",()->api.create(antique));
        assertEquals(0,api.view(null).books.length);
        BookData regular=book("normal","Обычная");api.create(regular);
        regular.type="ANTIQUARIAN";
        failure(400,"TYPE_CHANGE",()->api.update("normal",regular));
        assertEquals("BOOK",api.one("normal").type);
    }

    // предварительное чтение и отказ от миграции сохраняют текущую библиотеку
    @Test void oldJsonRequiresMigrationConsentAndFillsDefaults() throws Exception {
        api.create(book("keep","Существующая"));byte[] old=fixture("books-v1.json");
        ImportInfo info=api.preview("json",old);assertEquals(1,info.schema_version);assertEquals(4,info.count);assertEquals("keep",api.view(null).books[0].isbn);
        failure(409,"MIGRATION_REQUIRED",()->api.importFile("json",old,false));assertEquals("keep",api.view(null).books[0].isbn);
        api.importFile("json",old,true);LibraryView result=api.view(null);
        assertEquals(4,result.books.length);assertArrayEquals(new Object[]{"Евгений Онегин","Мартин Иден","Программирование"},result.tree.keys);
        assertArrayEquals(new int[]{1,2,1},result.tree.counts);
        for(BookData value:result.books){assertEquals(0.0,value.rating);assertEquals("",value.note);}
    }

    // старые и текущие файлы обоих форматов действительно читаются сервером
    @Test void jsonAndBinaryVersionsImportAndExportWithoutLoss() throws Exception {
        for(String format:new String[]{"json","bin"}) {
            for(int version=1;version<=3;version++) {
                byte[] bytes=fixture("books-v"+version+"."+format);
                assertEquals(version,api.preview(format,bytes).schema_version);
                api.importFile(format,bytes,true);assertEquals(4,api.view(null).books.length);
                byte[] exported=api.exportFile(format,3);Path file=directory.resolve("current."+format);Files.write(file,exported);
                Serializer<LibraryData> serializer=format.equals("json")?new JsonBookSerializer():new BinaryBookSerializer();
                LibraryData restored=serializer.load(file);assertEquals(3,restored.schema_version);assertEquals(4,restored.books.length);
                if(version==1)assertEquals(0.0,restored.books[0].rating);else assertEquals(4.5,restored.books[0].rating);
                if(version<3)assertEquals("",restored.books[0].note);else assertFalse(restored.books[0].note.isBlank());
            }
        }
    }

    // экспорт старых схем теряет поля только в файле, а не в серверном дереве
    @Test void downgradeDropsOnlyUnsupportedFieldsAndKeepsServerValues() throws Exception {
        BookData original=book("1","С рейтингом");api.create(original);
        for(String format:new String[]{"json","bin"}) {
            for(int version:new int[]{1,2}) {
                Path file=directory.resolve("v"+version+"."+format);Files.write(file,api.exportFile(format,version));
                Serializer<LibraryData> serializer=format.equals("json")?new JsonBookSerializer():new BinaryBookSerializer();
                LibraryData old=serializer.load(file);assertEquals(version,old.schema_version);assertNull(old.books[0].note);
                if(version==1)assertNull(old.books[0].rating);else assertEquals(4.5,old.books[0].rating);
                assertEquals(original.rating,api.one("1").rating);assertEquals(original.note,api.one("1").note);
            }
        }
    }

    // csv также проходит через сервер и сохраняет кавычки, разделители и новые поля
    @Test void csvImportExportPreservesMetadataAndWarnings() throws Exception {
        api.create(book("1","Книга; первая"));byte[] bytes=api.exportFile("csv",3);
        assertTrue(new String(bytes,StandardCharsets.UTF_8).contains("rating;note"));
        api.generate(2);api.importFile("csv",bytes,true);assertEquals(1,api.view(null).books.length);
        assertEquals("Книга; первая",api.one("1").title);assertEquals("заметка; цитата \"один\"",api.one("1").note);
        byte[] withError=(new String(bytes,StandardCharsets.UTF_8)+"broken;line\n").getBytes(StandardCharsets.UTF_8);
        ImportInfo info=api.importFile("csv",withError,true);assertEquals(1,info.warnings.length);assertEquals(1,api.view(null).books.length);
    }

    // будущее, повреждение и ошибочные поля не заменяют библиотеку
    @Test void failedImportsKeepServerDataAndReturnProblemCodes() throws Exception {
        api.create(book("keep","Существующая"));
        failure(400,"VERSION_TOO_NEW",()->api.preview("json","{\"schema_version\":99,\"books\":[]}".getBytes(StandardCharsets.UTF_8)));
        failure(400,"MALFORMED_FILE",()->api.importFile("json","{".getBytes(StandardCharsets.UTF_8),true));
        failure(400,"MALFORMED_FILE",()->api.importFile("bin",new byte[]{1,2,3},true));
        String invalid=new String(fixture("books-v3.json"),StandardCharsets.UTF_8).replace("4.5","-1");
        failure(400,"INVALID_DATA",()->api.importFile("json",invalid.getBytes(StandardCharsets.UTF_8),true));
        assertEquals("keep",api.view(null).books[0].isbn);
    }
}
