package library.client;

import java.io.IOException;

// статус равен нулю при сетевой ошибке или нарушении формата успешного ответа
public class ApiException extends IOException {
    private final int status;
    private final String code;
    private final boolean outcomeUnknown;

    // сохраняем сообщение, http-статус и признак неопределённого результата
    public ApiException(String message, int status, String code, boolean outcomeUnknown, Throwable cause) {
        super(message, cause);
        this.status = status;
        this.code = code;
        this.outcomeUnknown = outcomeUnknown;
    }

    public int getStatus() { return status; }
    public String getCode() { return code; }
    public boolean isOutcomeUnknown() { return outcomeUnknown; }
}
