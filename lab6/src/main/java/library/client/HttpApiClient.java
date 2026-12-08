package library.client;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import library.TreeSnapshot;
import library.api.*;
import library.experiments.FormatComparison;
import library.serialization.BookData;
import library.serialization.LibraryData;

// все операции выполняются на сервере; локальные данные нужны только для показа
public class HttpApiClient implements ApiClient {
    private static final int MAX_RESPONSE = 32 * 1024 * 1024;
    private final URI base;
    private final HttpClient http;
    private final Duration requestTimeout;
    private final Duration experimentTimeout;
    private final ObjectMapper mapper = new ObjectMapper()
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    // один http-клиент переиспользуется во всех запросах
    public HttpApiClient(String address) {
        this(address, Duration.ofSeconds(8), Duration.ofSeconds(120));
    }

    // отдельные интервалы позволяют проверить тайм-ауты без долгого ожидания
    HttpApiClient(String address, Duration requestTimeout, Duration experimentTimeout) {
        base = validateAddress(address);
        if (requestTimeout.isNegative() || requestTimeout.isZero() || experimentTimeout.isNegative() || experimentTimeout.isZero()) {
            throw new IllegalArgumentException("Время ожидания должно быть положительным");
        }
        this.requestTimeout = requestTimeout;
        this.experimentTimeout = experimentTimeout;
        http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    // принимаем адрес сервера и необязательный префикс пути, без параметров и пароля
    private URI validateAddress(String address) {
        try {
            URI value = URI.create(address.trim()).normalize().parseServerAuthority();
            if (!("http".equalsIgnoreCase(value.getScheme()) || "https".equalsIgnoreCase(value.getScheme()))
                    || value.getHost() == null || value.getRawUserInfo() != null || value.getRawQuery() != null
                    || value.getRawFragment() != null || value.getPort() > 65535 || value.getPort() == 0) {
                throw new IllegalArgumentException();
            }
            String text = value.toASCIIString();
            while (text.endsWith("/")) text = text.substring(0, text.length() - 1);
            return URI.create(text);
        } catch (Exception e) {
            throw new IllegalArgumentException("Укажите адрес сервера, например http://localhost:8080, без параметров и фрагмента");
        }
    }

    // кодируем отдельно каждое значение, чтобы пробел, плюс и кириллица не меняли запрос
    private String encoded(String text) { return URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20"); }

    // сервер использует isbn как один сегмент пути
    private String bookPath(String isbn) {
        if (isbn == null || isbn.isBlank() || isbn.length() > 256 || isbn.contains("/") || isbn.contains("\\")) {
            throw new IllegalArgumentException("ISBN не должен быть пустым или содержать / и \\");
        }
        return "/api/books/" + encoded(isbn);
    }

    // отсутствующее поле фильтра не ограничивает выборку
    @Override public LibraryView view(BookFilter filter) throws ApiException {
        StringBuilder query = new StringBuilder("/api/view?");
        if (filter != null) {
            parameter(query, "title", filter.title); parameter(query, "author", filter.author);
            parameter(query, "genre", filter.genre); parameter(query, "type", filter.type);
            parameter(query, "year", filter.year); parameter(query, "onLoan", filter.onLoan);
        }
        if (query.charAt(query.length() - 1) == '&' || query.charAt(query.length() - 1) == '?') query.setLength(query.length() - 1);
        return viewResponse("GET", query.toString());
    }

    // добавляем только переданные значения фильтра
    private void parameter(StringBuilder query, String name, Object value) {
        if (value != null) query.append(name).append('=').append(encoded(value.toString())).append('&');
    }

    @Override public LibraryView search(String title) throws ApiException {
        return viewResponse("GET", "/api/books/search?title=" + encoded(title));
    }
    @Override public LibraryView range(String from, String to) throws ApiException {
        return viewResponse("GET", "/api/books/range?from=" + encoded(from) + "&to=" + encoded(to));
    }
    @Override public LibraryView last(int count) throws ApiException {
        return viewResponse("GET", "/api/books/last?k=" + count);
    }
    @Override public BookData one(String isbn) throws ApiException {
        return bookResponse(send("GET", bookPath(isbn), null, false, false), false);
    }
    @Override public BookData create(BookData book) throws ApiException {
        return bookResponse(send("POST", "/api/books", json(book), true, false), true);
    }
    @Override public BookData update(String isbn, BookData book) throws ApiException {
        return bookResponse(send("PUT", bookPath(isbn), json(book), true, false), true);
    }
    @Override public void delete(String isbn) throws ApiException {
        send("DELETE", bookPath(isbn), null, true, false);
    }
    @Override public ImportInfo preview(String format, byte[] bytes) throws ApiException {
        return importResponse(send("POST", "/api/import/check?format=" + encoded(format), bytes, false, false), false);
    }
    @Override public ImportInfo importFile(String format, byte[] bytes, boolean migrate) throws ApiException {
        return importResponse(send("POST", "/api/import?format=" + encoded(format) + "&migrate=" + migrate, bytes, true, false), true);
    }
    @Override public byte[] exportFile(String format, int version) throws ApiException {
        return send("POST", "/api/export?format=" + encoded(format) + "&version=" + version, null, false, false);
    }
    @Override public void generate(int count) throws ApiException {
        send("POST", "/api/generate?count=" + count, null, true, true);
    }
    @Override public ExperimentData benchmark() throws ApiException { return experiment("/api/experiments/tree"); }
    @Override public ExperimentData race() throws ApiException { return experiment("/api/experiments/race"); }
    @Override public FormatComparison compareFormats() throws ApiException {
        byte[] bytes = send("POST", "/api/experiments/formats", null, false, true);
        FormatComparison value = read(bytes, FormatComparison.class, false);
        if (value.books < 1 || value.repeats < 1 || value.formats == null || value.formats.length != 2
                || value.bytes == null || value.bytes.length != 2 || value.saveMs == null || value.saveMs.length != 2
                || value.loadMs == null || value.loadMs.length != 2 || value.jsonPreview == null || value.binaryPreview == null) {
            throw malformed(false, null);
        }
        for (int i = 0; i < 2; i++) {
            if (value.formats[i] == null || value.bytes[i] < 0 || !Double.isFinite(value.saveMs[i]) || value.saveMs[i] < 0
                    || !Double.isFinite(value.loadMs[i]) || value.loadMs[i] < 0) throw malformed(false, null);
        }
        return value;
    }

    // считываем отчёт эксперимента; сам эксперимент не меняет библиотеку
    private ExperimentData experiment(String path) throws ApiException {
        ExperimentData value = read(send("POST", path, null, false, true), ExperimentData.class, false);
        if (value.text == null || value.csv == null) throw malformed(false, null);
        return value;
    }

    // проверяем снимок до передачи его в таблицу и canvas
    private LibraryView viewResponse(String method, String path) throws ApiException {
        LibraryView value = read(send(method, path, null, false, false), LibraryView.class, false);
        try {
            if (value.books == null || value.books.length > LibraryData.MAX_BOOKS || value.tree == null) throw new IOException();
            for (BookData book : value.books) checkBook(book);
            TreeSnapshot tree = value.tree;
            if (tree.keys == null || tree.keys.length > LibraryData.MAX_BOOKS) throw new IOException();
            int n = tree.keys.length;
            if (tree.counts == null || tree.counts.length != n || tree.left == null || tree.left.length != n
                    || tree.right == null || tree.right.length != n || tree.parent == null || tree.parent.length != n
                    || tree.depth == null || tree.depth.length != n || tree.visited == null || tree.visited.length != n
                    || tree.root < -1 || tree.root >= n || (n == 0) != (tree.root == -1) || tree.size < 0 || tree.height < 0) throw new IOException();
            for (int i = 0; i < n; i++) {
                if (!(tree.keys[i] instanceof String) || tree.counts[i] < 1 || tree.depth[i] < 0
                        || tree.parent[i] < -1 || tree.parent[i] >= n || tree.left[i] < -1 || tree.left[i] >= n
                        || tree.right[i] < -1 || tree.right[i] >= n) throw new IOException();
            }
            return value;
        } catch (Exception e) { throw malformed(false, e); }
    }

    // обязательные поля книги проверяются одинаково после чтения и изменения
    private BookData bookResponse(byte[] bytes, boolean changed) throws ApiException {
        BookData value = read(bytes, BookData.class, changed);
        try { checkBook(value); return value; }
        catch (Exception e) { throw malformed(changed, e); }
    }
    private void checkBook(BookData value) throws IOException {
        if (value == null) throw new IOException();
        value.validate(1, LibraryData.VERSION);
    }
    private ImportInfo importResponse(byte[] bytes, boolean changed) throws ApiException {
        ImportInfo value = read(bytes, ImportInfo.class, changed);
        if (value.schema_version < 1 || value.schema_version > LibraryData.VERSION || value.count < 0
                || value.count > LibraryData.MAX_BOOKS || value.warnings == null) throw malformed(changed, null);
        return value;
    }

    // тело запроса формируется jackson, русские строки передаются в utf-8
    private byte[] json(Object value) throws ApiException {
        try { return mapper.writeValueAsBytes(value); }
        catch (IOException e) { throw new ApiException("Не удалось подготовить данные запроса", 0, "INVALID_DATA", false, e); }
    }
    private <T> T read(byte[] bytes, Class<T> type, boolean changed) throws ApiException {
        try {
            T value = mapper.readValue(bytes, type);
            if (value == null) throw new IOException();
            return value;
        } catch (IOException e) { throw malformed(changed, e); }
    }
    private ApiException malformed(boolean changed, Throwable cause) {
        return new ApiException("Сервер вернул некорректные данные." + uncertain(changed), 0, "BAD_RESPONSE", changed, cause);
    }
    private String uncertain(boolean changed) {
        return changed ? " Результат операции неизвестен; обновите библиотеку после восстановления связи." : "";
    }

    // ждём весь ответ, включая тело; повторов изменяющих запросов здесь нет
    private byte[] send(String method, String path, byte[] body, boolean changed, boolean longOperation) throws ApiException {
        Duration timeout = longOperation ? experimentTimeout : requestTimeout;
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(base.toASCIIString() + path)).timeout(timeout)
            .header("Accept", "application/json, application/octet-stream");
        if (body != null) request.header("Content-Type", path.startsWith("/api/books") ? "application/json" : "application/octet-stream");
        request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(body));
        CompletableFuture<HttpResponse<byte[]>> future = http.sendAsync(request.build(), response -> new LimitedBody());
        HttpResponse<byte[]> response;
        try {
            response = future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new ApiException("Сервер не ответил за отведённое время." + uncertain(changed), 0, "TIMEOUT", changed, e);
        } catch (InterruptedException e) {
            future.cancel(true); Thread.currentThread().interrupt();
            throw new ApiException("Ожидание ответа прервано." + uncertain(changed), 0, "INTERRUPTED", changed, e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            while (cause instanceof java.util.concurrent.CompletionException && cause.getCause() != null) cause = cause.getCause();
            String text = cause instanceof java.net.http.HttpTimeoutException ? "Сервер не ответил за отведённое время."
                : cause instanceof ConnectException ? "Нет соединения с сервером. Проверьте адрес и запуск сервера."
                : "Не удалось получить ответ сервера: " + (cause.getMessage() == null ? "соединение прервано" : cause.getMessage());
            throw new ApiException(text + uncertain(changed), 0, cause instanceof java.net.http.HttpTimeoutException ? "TIMEOUT" : "NETWORK_ERROR", changed, cause);
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) throw problem(response);
        return response.body();
    }

    // читаем problem detail, сохраняя настоящий http-статус ответа
    private ApiException problem(HttpResponse<byte[]> response) {
        String message = "Ошибка сервера HTTP " + response.statusCode();
        String code = "HTTP_ERROR";
        try {
            JsonNode value = mapper.readTree(response.body());
            if (value.path("detail").isTextual()) message = value.path("detail").asText();
            else if (value.path("title").isTextual()) message = value.path("title").asText();
            if (value.path("code").isTextual()) code = value.path("code").asText();
        } catch (IOException | RuntimeException e) {
            message = "Сервер вернул ошибку HTTP " + response.statusCode() + " без корректного описания";
        }
        return new ApiException(message, response.statusCode(), code, false, null);
    }

    // прекращаем получение слишком большого ответа до накопления всего тела в памяти
    private static class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> delegate = HttpResponse.BodySubscribers.ofByteArray();
        private Flow.Subscription subscription;
        private long received;
        private boolean failed;
        public CompletionStage<byte[]> getBody() { return delegate.getBody(); }
        public void onSubscribe(Flow.Subscription value) { subscription = value; delegate.onSubscribe(value); }
        public void onNext(List<ByteBuffer> values) {
            if (failed) return;
            for (ByteBuffer value : values) received += value.remaining();
            if (received > MAX_RESPONSE) {
                failed = true; subscription.cancel();
                delegate.onError(new IOException("Ответ сервера превышает 32 МБ"));
            } else delegate.onNext(values);
        }
        public void onError(Throwable error) { if (!failed) delegate.onError(error); }
        public void onComplete() { if (!failed) delegate.onComplete(); }
    }
}
