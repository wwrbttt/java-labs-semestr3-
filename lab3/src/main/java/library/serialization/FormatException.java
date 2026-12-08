package library.serialization;

import java.io.IOException;

public class FormatException extends IOException {
    // код помогает отличить, например, повреждённый файл от ошибки доступа
    private FormatError code;

    // создаёт ошибку с кодом и сообщением
    public FormatException(FormatError code, String message) {
        super(message);
        this.code = code;
    }

    // создаёт ошибку с кодом и сообщением
    public FormatException(FormatError code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    // возвращает код ошибки для проверки и обработки
    public FormatError getCode() { return code; }

    @Override
    // собирает код и сообщение в одну строку
    public String toString() { return code + ": " + getMessage(); }
}
