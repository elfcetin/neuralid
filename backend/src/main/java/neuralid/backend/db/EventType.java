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
    MOUSE_UP
}
