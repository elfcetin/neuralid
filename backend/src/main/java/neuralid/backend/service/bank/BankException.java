package neuralid.backend.service.bank;

public class BankException extends RuntimeException {

    private final BankError error;
    // Yalnızca WRONG_CODE'da
    private final Integer attemptsLeft;

    public BankException(BankError error, String message) {
        this(error, message, null);
    }

    private BankException(BankError error, String message, Integer attemptsLeft) {
        super(message);
        this.error = error;
        this.attemptsLeft = attemptsLeft;
    }

    static BankException wrongCode(int attemptsLeft) {
        return new BankException(BankError.WRONG_CODE, "Wrong code", attemptsLeft);
    }

    public Integer getAttemptsLeft() {
        return attemptsLeft;
    }

    public BankError getError() {
        return error;
    }
}
