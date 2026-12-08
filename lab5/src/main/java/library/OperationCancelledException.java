package library;

public class OperationCancelledException extends RuntimeException {
    public OperationCancelledException() { super("Операция отменена"); }
}
