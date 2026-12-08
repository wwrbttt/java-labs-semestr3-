package library.server;

import java.nio.charset.StandardCharsets;
import library.*;
import library.api.*;
import library.serialization.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(classes=ServerApp.class)
@AutoConfigureMockMvc
class BookApiTest {
    @Autowired MockMvc mvc;
    @Autowired BookService service;
    @Autowired ObjectMapper mapper;

    @BeforeEach void reset() throws Exception { service.importFile("json","{\"schema_version\":3,\"books\":[]}".getBytes(StandardCharsets.UTF_8),true); }
    private BookData book(String isbn,String title) {return BookData.fromBook(new RegularBook(isbn,title,"Автор",2024,"роман",false,""));}
    private byte[] json(BookData book) throws Exception {return mapper.writeValueAsBytes(book);}

    // post возвращает 201 и адрес созданной книги
    @Test void createReturnsLocationAndCanBeRead() throws Exception {
        mvc.perform(post("/api/books").contentType(MediaType.APPLICATION_JSON).content(json(book("123","Книга"))))
            .andExpect(status().isCreated()).andExpect(header().string("Location","http://localhost/api/books/123"));
        mvc.perform(get("/api/books/123")).andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Книга"));
    }

    // удалённая книга больше не находится, ответ ошибки имеет problem+json
    @Test void deleteReturns204AndFollowingReadReturns404() throws Exception {
        service.create(book("1","Книга"));mvc.perform(delete("/api/books/1")).andExpect(status().isNoContent());
        mvc.perform(get("/api/books/1")).andExpect(status().isNotFound()).andExpect(content().contentTypeCompatibleWith("application/problem+json")).andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    // одинаковый isbn вызывает конфликт
    @Test void duplicateIsbnReturns409() throws Exception {
        service.create(book("1","Книга"));mvc.perform(post("/api/books").contentType(MediaType.APPLICATION_JSON).content(json(book("1","Другая"))))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE_ISBN"));
    }

    // запрет редактирования действует и при прямом http-запросе
    @Test void readOnlyUpdateReturns422() throws Exception {
        BookData old=BookData.fromBook(new AntiquarianBook("1","Старая","Автор",1800,"поэзия",false,""));
        LibraryData imported=new LibraryData();imported.schema_version=3;imported.books=new BookData[]{old};
        service.importFile("json",mapper.writeValueAsBytes(imported),true);
        mvc.perform(put("/api/books/1").contentType(MediaType.APPLICATION_JSON).content(json(old))).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("READ_ONLY"));
    }

    // put перемещает изменённую книгу по ключу дерева
    @Test void updateChangesTitleAndSearch() throws Exception {
        service.create(book("1","А"));mvc.perform(put("/api/books/1").contentType(MediaType.APPLICATION_JSON).content(json(book("1","Я")))).andExpect(status().isOk());
        mvc.perform(get("/api/books/search").param("title","Я")).andExpect(status().isOk()).andExpect(jsonPath("$.books.length()").value(1));
    }

    // все параметры фильтра применяются совместно и возвращают отфильтрованные строки
    @Test void filtersByEverySupportedField() throws Exception {
        service.create(book("1","Первая книга"));BookData other=book("2","Другая");other.authors="Другой автор";service.create(other);
        mvc.perform(get("/api/books").param("title","первая").param("author","автор").param("genre","роман").param("type","BOOK").param("year","2024").param("onLoan","false"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].isbn").value("1"));
    }

    // отдельный снимок содержит выбранные строки и настоящее дерево
    @Test void viewContainsSnapshotAndRevision() throws Exception {
        service.create(book("1","А"));service.create(book("2","Я"));
        mvc.perform(get("/api/view").param("title","А")).andExpect(status().isOk()).andExpect(jsonPath("$.books.length()").value(1)).andExpect(jsonPath("$.tree.size").value(2)).andExpect(jsonPath("$.revision").isNumber());
    }

    // диапазон и последние k вызывают дополнительные операции дерева
    @Test void rangeAndLastExposeVariantOperations() throws Exception {
        service.create(book("1","А"));service.create(book("2","Б"));service.create(book("3","Я"));
        mvc.perform(get("/api/books/range").param("from","А").param("to","Б")).andExpect(status().isOk()).andExpect(jsonPath("$.books.length()").value(2));
        mvc.perform(get("/api/books/last").param("k","1")).andExpect(status().isOk()).andExpect(jsonPath("$.books[0].title").value("Я"));
    }

    // неверные числа, пропущенные параметры и повреждённый json возвращают 400
    @Test void malformedRequestsReturn400() throws Exception {
        mvc.perform(get("/api/books/last").param("k","abc")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/books/range").param("from","А")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/books").contentType(MediaType.APPLICATION_JSON).content("{")) .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    // строковый год и повторяющиеся json-поля не преобразуются незаметно
    @Test void strictJsonRejectsWrongTypesAndDuplicateProperties() throws Exception {
        String data=new String(json(book("1","Книга")),StandardCharsets.UTF_8);
        mvc.perform(post("/api/books").contentType(MediaType.APPLICATION_JSON).content(data.replace("\"year\":2024","\"year\":\"2024\""))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/books").contentType(MediaType.APPLICATION_JSON).content(data.replace("\"year\":2024","\"year\":2023,\"year\":2024"))).andExpect(status().isBadRequest());
    }

    // экспорт старой версии требует явного согласия перед обратным импортом
    @Test void exportPreviewAndMigrationWorkOverHttp() throws Exception {
        service.create(book("1","Книга"));
        byte[] bytes=mvc.perform(post("/api/export").param("format","json").param("version","1")).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        mvc.perform(post("/api/import/check").param("format","json").contentType(MediaType.APPLICATION_OCTET_STREAM).content(bytes)).andExpect(status().isOk()).andExpect(jsonPath("$.schema_version").value(1));
        mvc.perform(post("/api/import").param("format","json").contentType(MediaType.APPLICATION_OCTET_STREAM).content(bytes)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MIGRATION_REQUIRED"));
        mvc.perform(post("/api/import").param("format","json").param("migrate","true").contentType(MediaType.APPLICATION_OCTET_STREAM).content(bytes)).andExpect(status().isOk());
    }

    // future-файл возвращает стабильный машинный код
    @Test void futureVersionReturnsVersionTooNew() throws Exception {
        mvc.perform(post("/api/import/check").param("format","json").contentType(MediaType.APPLICATION_OCTET_STREAM).content("{\"schema_version\":99,\"books\":[]}"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VERSION_TOO_NEW"));
    }

    // генерация проходит через сервис и публикует новое дерево
    @Test void generationAndInvalidRangeAreHandled() throws Exception {
        mvc.perform(post("/api/generate").param("count","20")).andExpect(status().isNoContent());
        mvc.perform(get("/api/books")).andExpect(jsonPath("$.length()").value(20));
        mvc.perform(get("/api/books/range").param("from","Я").param("to","А")).andExpect(status().isBadRequest());
    }
    // двоичный экспорт можно загрузить через тот же http-сервис
    @Test void binaryRoundtripOverHttp() throws Exception {
        service.create(book("1","Книга"));
        byte[] bytes=mvc.perform(post("/api/export").param("format","bin").param("version","3"))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        service.delete("1");
        mvc.perform(post("/api/import").param("format","bin").contentType(MediaType.APPLICATION_OCTET_STREAM).content(bytes)).andExpect(status().isOk());
        mvc.perform(get("/api/books/1")).andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Книга"));
    }

    // ошибочный импорт возвращает 400 и не публикует частичные данные
    @Test void brokenImportPreservesExistingBook() throws Exception {
        service.create(book("keep","Старая"));
        mvc.perform(post("/api/import").param("format","bin").contentType(MediaType.APPLICATION_OCTET_STREAM).content(new byte[]{1,2,3}))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MALFORMED_FILE"));
        assertEquals("Старая",service.one("keep").title);
    }

    // повторяющийся isbn в файле вызывает конфликт до замены дерева
    @Test void duplicateImportReturns409() throws Exception {
        service.create(book("keep","Старая"));
        LibraryData data=new LibraryData();data.schema_version=3;data.books=new BookData[]{book("1","А"),book("1","Б")};
        mvc.perform(post("/api/import").param("format","json").contentType(MediaType.APPLICATION_OCTET_STREAM).content(mapper.writeValueAsBytes(data)))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE_ISBN"));
        assertEquals("Старая",service.one("keep").title);
    }

    // большое тело отклоняется фильтром до чтения данных библиотекой
    @Test void oversizedBodyReturns413() throws Exception {
        mvc.perform(post("/api/import").param("format","bin").contentType(MediaType.APPLICATION_OCTET_STREAM).content(new byte[BookService.MAX_BODY+1]))
            .andExpect(status().isPayloadTooLarge()).andExpect(jsonPath("$.code").value("TOO_LARGE"));
    }

    // служебные сегменты api нельзя создать как isbn: адрес Location должен открывать книгу
    @Test void reservedRouteIdsAreRejectedOnCreate() throws Exception {
        for(String isbn:new String[]{"search","range","last"}) {
            mvc.perform(post("/api/books").contentType(MediaType.APPLICATION_JSON).content(json(book(isbn,"Книга"))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_DATA"));
        }
        assertEquals(0,service.view(null).books.length);
    }

    // проверка импорта также отклоняет зарезервированные isbn до замены дерева
    @Test void reservedRouteIdsAreRejectedBeforeImport() throws Exception {
        service.create(book("keep","Старая"));
        for(String isbn:new String[]{"search","range","last"}) {
            LibraryData data=new LibraryData();data.schema_version=3;data.books=new BookData[]{book(isbn,"Книга")};
            byte[] bytes=mapper.writeValueAsBytes(data);
            mvc.perform(post("/api/import/check").param("format","json").contentType(MediaType.APPLICATION_OCTET_STREAM).content(bytes))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_DATA"));
            mvc.perform(post("/api/import").param("format","json").contentType(MediaType.APPLICATION_OCTET_STREAM).content(bytes))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_DATA"));
        }
        assertEquals("Старая",service.one("keep").title);
    }

    // read-only объекты добавляются из файла, а не через операцию добавления
    @Test void creatingAntiquarianBookReturns422() throws Exception {
        BookData data=BookData.fromBook(new AntiquarianBook("old","Старая","Автор",1800,"поэзия",false,""));
        mvc.perform(post("/api/books").contentType(MediaType.APPLICATION_JSON).content(json(data)))
            .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("READ_ONLY_CREATION"));
        assertEquals(0,service.view(null).books.length);
        service.create(book("old","Обычная"));
        mvc.perform(post("/api/books").contentType(MediaType.APPLICATION_JSON).content(json(data)))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE_ISBN"));
    }

    // изменение полей не позволяет превратить обычную книгу в антикварную
    @Test void changingExistingBookTypeIsRejected() throws Exception {
        service.create(book("1","Обычная"));
        BookData data=BookData.fromBook(new AntiquarianBook("1","Старая","Автор",1800,"поэзия",false,""));
        mvc.perform(put("/api/books/1").contentType(MediaType.APPLICATION_JSON).content(json(data)))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TYPE_CHANGE"));
        assertEquals("BOOK",service.one("1").type);assertEquals("Обычная",service.one("1").title);
    }

}
