package library.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import library.TreeSnapshot;
import library.api.*;
import library.serialization.BookData;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

class HttpApiClientTest {
    private HttpServer server;
    private java.util.concurrent.ExecutorService workers;
    private String address;
    private final ObjectMapper mapper = new ObjectMapper();
    private final AtomicReference<String> method = new AtomicReference<>();
    private final AtomicReference<String> path = new AtomicReference<>();
    private final AtomicReference<String> query = new AtomicReference<>();
    private final AtomicReference<byte[]> requestBody = new AtomicReference<>();

    // отдельный локальный сервер позволяет проверить настоящий http без рабочего сервера
    @BeforeEach void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        workers = Executors.newCachedThreadPool(); server.setExecutor(workers);
        address = "http://127.0.0.1:" + server.getAddress().getPort();
        server.start();
    }

    @AfterEach void stop() { server.stop(0); workers.shutdownNow(); }

    // записываем путь и тело так, как они действительно пришли по сети
    private void reply(HttpExchange exchange, int status, byte[] body) throws IOException {
        method.set(exchange.getRequestMethod()); path.set(exchange.getRequestURI().getRawPath());
        query.set(exchange.getRequestURI().getRawQuery()); requestBody.set(exchange.getRequestBody().readAllBytes());
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        if (status == 204) exchange.sendResponseHeaders(status, -1);
        else { exchange.sendResponseHeaders(status, body.length); exchange.getResponseBody().write(body); }
        exchange.close();
    }
    private void json(int status, Object value) throws Exception {
        byte[] bytes=mapper.writeValueAsBytes(value);
        server.createContext("/", exchange -> reply(exchange, status, bytes));
    }
    private BookData book() {
        BookData value = new BookData(); value.type="BOOK";value.isbn="isbn + 1";value.title="Мартин Иден";
        value.authors="Джек Лондон";value.year=1909;value.genre="роман";value.onLoan=false;
        value.subtitle="";value.rating=4.5;value.note="заметка";return value;
    }
    private LibraryView view() {
        LibraryView value = new LibraryView(); value.books = new BookData[]{book()}; value.tree = new TreeSnapshot(1);
        value.tree.keys[0] = book().title; value.tree.counts[0]=1;
        value.tree.left[0]=-1;value.tree.right[0]=-1;value.tree.parent[0]=-1;value.tree.root=0;
        value.tree.size=1;value.tree.height=1;value.revision=7;return value;
    }

    // параметры фильтра сохраняют кириллицу, плюс и логическое false
    @Test void filtersAreEncodedAndSnapshotIsRead() throws Exception {
        json(200, view()); BookFilter filter = new BookFilter();
        filter.title="Мартин + Иден";filter.author="Автор/1";filter.genre="роман";filter.type="BOOK";filter.year=1909;filter.onLoan=false;
        LibraryView result = new HttpApiClient(address+"/").view(filter);
        assertEquals(7,result.revision);assertEquals("Мартин Иден",result.books[0].title);assertEquals(1,result.tree.size);
        assertTrue(query.get().contains("title=%D0%9C%D0%B0%D1%80%D1%82%D0%B8%D0%BD%20%2B%20%D0%98%D0%B4%D0%B5%D0%BD"));
        assertTrue(query.get().contains("author=%D0%90%D0%B2%D1%82%D0%BE%D1%80%2F1"));assertTrue(query.get().contains("onLoan=false"));
    }

    // crud использует нужные методы, кодирует isbn и передаёт книгу как json
    @Test void crudUsesHttpMethodsAndEncodedIdentifier() throws Exception {
        server.createContext("/",exchange -> reply(exchange,exchange.getRequestMethod().equals("DELETE")?204:200,mapper.writeValueAsBytes(book())));
        HttpApiClient client=new HttpApiClient(address);
        assertEquals("Мартин Иден",client.one("isbn + 1").title);assertEquals("GET",method.get());assertEquals("/api/books/isbn%20%2B%201",path.get());
        client.create(book());assertEquals("POST",method.get());assertEquals("/api/books",path.get());
        assertEquals("Мартин Иден",mapper.readTree(requestBody.get()).path("title").asText());
        client.update("isbn + 1",book());assertEquals("PUT",method.get());
        client.delete("isbn + 1");assertEquals("DELETE",method.get());
        assertThrows(IllegalArgumentException.class,()->client.one("a/b"));
    }

    // дополнительные операции обращаются к серверу и не строят локальную библиотеку
    @Test void additionalOperationsUseExpectedEndpoints() throws Exception {
        json(200,view());HttpApiClient client=new HttpApiClient(address);
        client.search("А+Б");assertEquals("/api/books/search",path.get());assertTrue(query.get().contains("%2B"));
        client.range("А","Я");assertEquals("/api/books/range",path.get());assertTrue(query.get().contains("from="));assertTrue(query.get().contains("to="));
        client.last(5);assertEquals("k=5",query.get());
    }

    // содержимое файла отправляется и возвращается без преобразования в текст
    @Test void importAndExportPreserveRawBytes() throws Exception {
        byte[] body=new byte[]{0,1,2,(byte)255};
        server.createContext("/",exchange -> {
            if(exchange.getRequestURI().getPath().equals("/api/export")) reply(exchange,200,body);
            else reply(exchange,200,"{\"schema_version\":1,\"count\":4,\"warnings\":[]}".getBytes(StandardCharsets.UTF_8));
        });
        HttpApiClient client=new HttpApiClient(address);
        assertEquals(4,client.preview("bin",body).count);assertEquals("/api/import/check",path.get());assertArrayEquals(body,requestBody.get());
        client.importFile("bin",body,true);assertEquals("format=bin&migrate=true",query.get());
        assertArrayEquals(body,client.exportFile("bin",1));assertEquals("format=bin&version=1",query.get());
    }

    // длительные операции также проходят через http
    @Test void generationAndExperimentsUseServer() throws Exception {
        server.createContext("/",exchange -> {
            String p=exchange.getRequestURI().getPath();
            if(p.equals("/api/generate")) reply(exchange,204,new byte[0]);
            else if(p.endsWith("formats")) reply(exchange,200,("{\"books\":10000,\"repeats\":5,\"formats\":[\"JSON\",\"BIN\"],\"bytes\":[100,50],\"saveMs\":[1,2],\"loadMs\":[2,3],\"jsonPreview\":\"{}\",\"binaryPreview\":\"AC ED\"}").getBytes(StandardCharsets.UTF_8));
            else reply(exchange,200,"{\"text\":\"отчёт\",\"csv\":\"a;b\"}".getBytes(StandardCharsets.UTF_8));
        });
        HttpApiClient client=new HttpApiClient(address);client.generate(12);assertEquals("count=12",query.get());
        assertEquals("отчёт",client.benchmark().text);assertEquals("/api/experiments/tree",path.get());
        client.race();assertEquals("/api/experiments/race",path.get());
        assertEquals(50,client.compareFormats().bytes[1]);assertEquals("POST",method.get());
    }

    // problem detail передаётся в понятное исключение вместе с http-статусом
    @Test void problemDetailPreservesActualStatusAndCode() throws Exception {
        json(422,mapper.readTree("{\"title\":\"Ошибка\",\"detail\":\"Антикварную книгу нельзя изменить\",\"status\":400,\"code\":\"READ_ONLY\"}"));
        ApiException error=assertThrows(ApiException.class,()->new HttpApiClient(address).update("old-1",book()));
        assertEquals(422,error.getStatus());assertEquals("READ_ONLY",error.getCode());assertTrue(error.getMessage().contains("Антикварную"));
    }

    // даже ошибка без json должна сохранить http-статус
    @Test void nonJsonErrorHasFallbackMessage() throws Exception {
        server.createContext("/",exchange->reply(exchange,503,"<html>unavailable</html>".getBytes(StandardCharsets.UTF_8)));
        ApiException error=assertThrows(ApiException.class,()->new HttpApiClient(address).one("1"));
        assertEquals(503,error.getStatus());assertTrue(error.getMessage().contains("503"));
    }

    // успешный http-ответ ещё не гарантирует корректный контракт данных
    @Test void malformedJsonAndMissingFieldsAreRejected() throws Exception {
        AtomicInteger calls=new AtomicInteger();server.createContext("/",exchange->reply(exchange,200,(calls.getAndIncrement()==0?"{":"{}").getBytes(StandardCharsets.UTF_8)));
        HttpApiClient client=new HttpApiClient(address);
        assertEquals("BAD_RESPONSE",assertThrows(ApiException.class,()->client.one("1")).getCode());
        assertEquals("BAD_RESPONSE",assertThrows(ApiException.class,()->client.view(null)).getCode());
    }

    // при задержке ответа изменяющий запрос не повторяется автоматически
    @Test void timeoutMarksMutationAsUnknownAndDoesNotRetry() throws Exception {
        AtomicInteger calls=new AtomicInteger();server.createContext("/",exchange->{
            calls.incrementAndGet();try {Thread.sleep(500);reply(exchange,200,mapper.writeValueAsBytes(book()));}catch(InterruptedException e){Thread.currentThread().interrupt();}catch(IOException ignored){exchange.close();}
        });
        HttpApiClient client=new HttpApiClient(address,Duration.ofMillis(100),Duration.ofSeconds(1));
        ApiException error=assertThrows(ApiException.class,()->client.create(book()));
        assertTrue(error.isOutcomeUnknown());assertTrue(error.getMessage().contains("Результат операции неизвестен"));
        assertEquals(1,calls.get());
    }

    // тайм-аут охватывает не только заголовки, но и медленное тело ответа
    @Test void slowResponseBodyAlsoTimesOut() throws Exception {
        server.createContext("/",exchange->{
            exchange.sendResponseHeaders(200,100);exchange.getResponseBody().write('{');exchange.getResponseBody().flush();
            try {Thread.sleep(500);}catch(InterruptedException e){Thread.currentThread().interrupt();}finally{exchange.close();}
        });
        HttpApiClient client=new HttpApiClient(address,Duration.ofMillis(100),Duration.ofSeconds(1));
        ApiException error=assertThrows(ApiException.class,()->client.one("1"));assertFalse(error.isOutcomeUnknown());
        assertTrue(error.getMessage().contains("время"));
    }

    // выключенный сервер приводит к ошибке связи без изменения локального представления
    @Test void stoppedServerProducesHelpfulConnectionError() throws Exception {
        int unused;try(ServerSocket socket=new ServerSocket(0)){unused=socket.getLocalPort();}
        ApiException error=assertThrows(ApiException.class,()->new HttpApiClient("http://127.0.0.1:"+unused).one("1"));
        assertEquals(0,error.getStatus());assertTrue(error.getMessage().contains("соединения"));
    }

    // после изменения неверный ответ не позволяет уверенно считать операцию не выполненной
    @Test void malformedMutationResponseHasUnknownOutcome() throws Exception {
        json(200,mapper.readTree("{}"));
        ApiException error=assertThrows(ApiException.class,()->new HttpApiClient(address).create(book()));
        assertEquals("BAD_RESPONSE",error.getCode());assertTrue(error.isOutcomeUnknown());
    }

    // прерывание ожидания не теряет флаг потока и не повторяет запрос
    @Test void interruptionPreservesThreadFlagAndUnknownOutcome() throws Exception {
        java.util.concurrent.CountDownLatch received=new java.util.concurrent.CountDownLatch(1);
        server.createContext("/",exchange->{received.countDown();try{Thread.sleep(2000);}catch(InterruptedException e){Thread.currentThread().interrupt();}finally{exchange.close();}});
        AtomicReference<ApiException> result=new AtomicReference<>();java.util.concurrent.atomic.AtomicBoolean interrupted=new java.util.concurrent.atomic.AtomicBoolean();
        HttpApiClient client=new HttpApiClient(address);
        Thread thread=new Thread(()->{try{client.create(book());}catch(ApiException e){result.set(e);interrupted.set(Thread.currentThread().isInterrupted());}});
        thread.start();assertTrue(received.await(3,java.util.concurrent.TimeUnit.SECONDS));thread.interrupt();thread.join(3000);
        assertFalse(thread.isAlive());assertNotNull(result.get());assertEquals("INTERRUPTED",result.get().getCode());assertTrue(result.get().isOutcomeUnknown());assertTrue(interrupted.get());
    }

    // большой ответ останавливается после достижения лимита, а не хранится целиком
    @Test void oversizedResponseIsRejected() throws Exception {
        server.createContext("/",exchange->{
            int size=33*1024*1024;exchange.sendResponseHeaders(200,size);byte[] block=new byte[65536];
            try{for(int sent=0;sent<size;sent+=block.length)exchange.getResponseBody().write(block);}catch(IOException e){/* клиент закрыл слишком большой ответ */}finally{exchange.close();}
        });
        ApiException error=assertThrows(ApiException.class,()->new HttpApiClient(address).one("1"));
        assertTrue(error.getMessage().contains("32 МБ"));
    }

    // неверный адрес обнаруживается ещё до сетевого запроса
    @Test void invalidAddressesAreRejected() {
        for(String value:new String[]{"ftp://localhost","http://user:password@localhost","http://localhost?x=1","http://localhost/#fragment","not a url","http://localhost:70000"}) {
            assertThrows(IllegalArgumentException.class,()->new HttpApiClient(value));
        }
    }
}
