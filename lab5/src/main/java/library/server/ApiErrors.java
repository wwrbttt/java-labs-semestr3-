package library.server;

import java.io.IOException;
import library.CsvLoadException;
import library.serialization.*;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

// для всех ожидаемых ошибок api возвращает problem+json с машинным кодом
@RestControllerAdvice
public class ApiErrors {
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ProblemDetail> domain(ApiException error) { return problem(error.status, error.code, error.getMessage()); }

    @ExceptionHandler(FormatException.class)
    public ResponseEntity<ProblemDetail> format(FormatException error) {
        String code = error.getCode().name();
        if (error.getCode() == FormatError.UNSUPPORTED_VERSION) {
            java.util.regex.Matcher version = java.util.regex.Pattern.compile("Версия файла: (\\d+)").matcher(error.getMessage());
            if (version.find() && Long.parseLong(version.group(1)) > LibraryData.VERSION) code = "VERSION_TOO_NEW";
        }
        return problem(400, code, error.getMessage());
    }

    @ExceptionHandler(CsvLoadException.class)
    public ResponseEntity<ProblemDetail> csv(CsvLoadException error) { return problem(400, "INVALID_CSV", error.getMessage()); }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
        MissingServletRequestParameterException.class, IllegalArgumentException.class})
    public ResponseEntity<ProblemDetail> invalid(Exception error) {
        Throwable cause = error;
        while (cause != null) {
            if (cause instanceof ApiException domain) return domain(domain);
            cause = cause.getCause();
        }
        return problem(400, "INVALID_REQUEST", "Неверные параметры или тело запроса: " + error.getMessage());
    }

    @ExceptionHandler({NoHandlerFoundException.class, NoResourceFoundException.class})
    public ResponseEntity<ProblemDetail> missing(Exception error) { return problem(404, "NOT_FOUND", "Ресурс не найден"); }
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ProblemDetail> method(Exception error) { return problem(405, "METHOD_NOT_ALLOWED", error.getMessage()); }
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ProblemDetail> media(Exception error) { return problem(415, "UNSUPPORTED_MEDIA_TYPE", error.getMessage()); }
    @ExceptionHandler(IOException.class)
    public ResponseEntity<ProblemDetail> io(IOException error) { return problem(500, "IO_ERROR", "Ошибка файловой операции на сервере"); }

    private ResponseEntity<ProblemDetail> problem(int status, String code, String message) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(status), message);
        problem.setTitle("Ошибка электронной библиотеки"); problem.setProperty("code", code);
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(problem);
    }
}
