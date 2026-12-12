package neuralid.backend.service.bank;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Katılımcı kodu → participant_id. Frontend {@code participantId.js} ile birebir aynı sonucu verir:
 * UUIDv5(normalize edilmiş kod, {@link #NAMESPACE}).
 */
public final class ParticipantIds {

    // ASLA DEĞİŞTİRMEYİN: değişirse aynı kod başka bir participant_id üretir ve profiller eşleşmez
    static final UUID NAMESPACE = UUID.fromString("51662971-fb17-4646-8158-03126c16a352");

    private static final Pattern CODE_PATTERN = Pattern.compile("[A-Z0-9-]{2,20}");

    private ParticipantIds() {
    }

    // " p07 " → "P07". Locale.ROOT: Türkçe yerel ayarda "i" → "İ" olurdu.
    public static String normalize(String raw) {
        return raw == null ? "" : raw.strip().toUpperCase(Locale.ROOT);
    }

    public static boolean isValid(String raw) {
        return CODE_PATTERN.matcher(normalize(raw)).matches();
    }

    public static UUID of(String raw) {
        if (!isValid(raw)) {
            throw new IllegalArgumentException("Invalid participant code");
        }
        return uuidV5(NAMESPACE, normalize(raw));
    }

    // RFC 4122 v5: SHA-1(namespace baytları + ad), ilk 16 bayt, sürüm ve varyant bitleri
    static UUID uuidV5(UUID namespace, String name) {
        MessageDigest sha1;
        try {
            sha1 = MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        sha1.update(ByteBuffer.allocate(16)
                .putLong(namespace.getMostSignificantBits())
                .putLong(namespace.getLeastSignificantBits())
                .array());
        ByteBuffer hash = ByteBuffer.wrap(sha1.digest(name.getBytes(StandardCharsets.UTF_8)));
        long msb = (hash.getLong() & 0xFFFFFFFFFFFF0FFFL) | 0x5000L;
        long lsb = (hash.getLong() & 0x3FFFFFFFFFFFFFFFL) | 0x8000000000000000L;
        return new UUID(msb, lsb);
    }
}
