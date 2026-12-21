package neuralid.backend.service.bank;

import java.util.Set;

/**
 * Fare testinin cihaz bilgisi: MOUSE_DEVICE olayının değeri (frontend recorder.js deviceInfo), ör.
 * {@code choice=mouse;screen=1920x1080;dpr=2;window=1440x900;arena=800x500;arenaPx=800x500}. Oturum bilgisi
 * olarak bank_session'a yazılır (V11). Okunamayan parça null; bilinmeyen seçim "unknown".
 *
 * @param choice           katılımcının seçimi: mouse | trackpad | unknown
 * @param screenWidth      ekran genişliği (CSS px, window.screen)
 * @param screenHeight     ekran yüksekliği
 * @param devicePixelRatio window.devicePixelRatio
 */
public record InputDevice(String choice, Integer screenWidth, Integer screenHeight, Double devicePixelRatio) {

    public static final Set<String> CHOICES = Set.of("mouse", "trackpad", "unknown");

    public static InputDevice parse(String value) {
        String choice = "unknown";
        Integer width = null;
        Integer height = null;
        Double dpr = null;
        if (value != null) {
            for (String part : value.split(";")) {
                String[] kv = part.split("=", 2);
                if (kv.length != 2) {
                    continue;
                }
                String v = kv[1].trim();
                switch (kv[0].trim()) {
                    case "choice" -> choice = CHOICES.contains(v) ? v : "unknown";
                    case "screen" -> {
                        String[] size = v.split("x", 2);
                        if (size.length == 2) {
                            width = nonNegativeInt(size[0]);
                            height = nonNegativeInt(size[1]);
                        }
                    }
                    case "dpr" -> dpr = positiveDouble(v);
                    default -> {
                        // pencere ve alan boyutu olayda kalır; oturuma yazılmaz
                    }
                }
            }
        }
        return new InputDevice(choice, width, height, dpr);
    }

    private static Integer nonNegativeInt(String s) {
        try {
            int v = Integer.parseInt(s.trim());
            return v >= 0 ? v : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Double positiveDouble(String s) {
        try {
            double v = Double.parseDouble(s.trim());
            return Double.isFinite(v) && v > 0 ? v : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
