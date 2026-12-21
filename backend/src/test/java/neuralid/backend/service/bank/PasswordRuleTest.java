package neuralid.backend.service.bank;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

// Kayıt şifresi: 10–64 karakter, en fazla 72 bayt, en az bir harf ve bir rakam
class PasswordRuleTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "abcdefghi1        | true",
            "abcdefgh1         | false",   // 9 karakter
            "abcdefghij        | false",   // rakam yok
            "1234567890        | false",   // harf yok
            "!!!!!!!!!a        | false",
            "!!!!!!!!a1        | true",
            "şğüçöıŞĞÜ7        | true",    // Türkçe harfler harf sayılır; 10 karakter (19 bayt)
            "demo-şifre-1      | true",
    })
    void acceptsTenOrMoreCharactersWithALetterAndADigit(String password, boolean expected) {
        assertEquals(expected, AuthService.isAcceptablePassword(password));
    }

    @ParameterizedTest
    @CsvSource({"63, true", "64, false"})
    void respectsTheLengthAndBcryptLimits(int letters, boolean expected) {
        assertEquals(expected, AuthService.isAcceptablePassword("a".repeat(letters) + "1"));
        assertEquals(false, AuthService.isAcceptablePassword("ş".repeat(36) + "1"));   // 37 karakter, 73 bayt
    }
}
