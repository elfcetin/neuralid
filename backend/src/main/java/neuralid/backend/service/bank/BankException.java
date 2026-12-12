package neuralid.backend.service.bank;

public class BankException extends RuntimeException {

    private final BankError error;

    public BankException(BankError error, String message) {
        super(message);
        this.error = error;
    }

    public BankError getError() {
        return error;
    }
}
