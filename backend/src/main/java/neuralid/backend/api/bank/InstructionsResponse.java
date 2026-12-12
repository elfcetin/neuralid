package neuralid.backend.api.bank;

public record InstructionsResponse(Transfer transfer) {

    public record Transfer(String description) {
    }
}
