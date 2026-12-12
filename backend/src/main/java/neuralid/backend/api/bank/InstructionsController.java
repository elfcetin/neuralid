package neuralid.backend.api.bank;

import neuralid.backend.service.extraction.TransferFeatureExtractor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// Talimat kartında gösterilen sabit açıklama metni. Tek kaynak özellik çıkarıcıdaki sabittir: gösterilen
// metin ile beklenen harf çiftleri ayrışamaz.
@RestController
@RequestMapping("/api/v1/bank/instructions")
public class InstructionsController {

    @GetMapping
    public InstructionsResponse getInstructions() {
        return new InstructionsResponse(
                new InstructionsResponse.Transfer(TransferFeatureExtractor.DESCRIPTION_TEXT));
    }
}
