package neuralid.backend.db;

public enum EventType {
    KEYSTROKE,
    DELETION,
    PAUSE,
    MOUSE_CLICK,
    KEY_UP,
    MOUSE_MOVE,
    // V5: "kaydırarak doğrula" slider'ı (value = "x,y")
    MOUSE_DOWN,
    MOUSE_UP,
    // V6: NeuralBank formları. FOCUS.value = odaklanılan alanın id'si (ör. "password");
    // "page" = başka sekmeden / pencereden geri dönüş.
    FOCUS,
    // V6: PASTE.value = "<alan id>:<yapıştırılan karakter sayısı>"; içerik kaydedilmez.
    PASTE
}
