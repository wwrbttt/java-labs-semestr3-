package library;

// собственное проверяемое исключение: вызывающий метод должен обработать его или объявить throws
// кроме сообщения сохраняем код и номер строки, чтобы объяснить ошибку пользователю
public class CsvLoadException extends Exception {
    private final ErrorCode code;
    private final int lineNumber;

    public CsvLoadException(ErrorCode code, int lineNumber, String message) {
        // родительский класс исключения хранит текст сообщения
        super(message);
        this.code = code;
        this.lineNumber = lineNumber;
    }

    public ErrorCode getCode() {
        return code;
    }

    public int getLineNumber() {
        return lineNumber;
    }

    @Override
    public String toString() {
        // ноль означает ошибку всего файла, для которой нет конкретной строки
        if (lineNumber == 0) {
            return code + ": " + getMessage();
        }
        return "Строка " + lineNumber + " — " + code + ": " + getMessage();
    }
}
