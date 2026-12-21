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
    PASTE,
    // V11: fare testleri (frontend bank/tests/mouse/recorder.js). Konum değerleri "x,y", test alanına göre 0–1.
    // MOUSE_DEVICE: "choice=mouse;screen=1920x1080;dpr=2;window=…;arena=…;arenaPx=…" (bkz. MouseDevice)
    MOUSE_DEVICE,
    // PointerEvent.pointerType değişince: mouse | pen | touch
    POINTER_TYPE,
    POINTER_MOVE,
    POINTER_DOWN,
    POINTER_UP,
    // Hedef tıklama: value = hedef sırası
    TARGET_SHOWN,
    TARGET_HIT,
    TARGET_MISS,
    // Slider: SLIDER_TARGET "deneme:hedef", SLIDER_GRAB "deneme", SLIDER_RELEASE "deneme:değer:hedef",
    // SLIDER_CONFIRM "deneme:değer:hedef" (denemeyi bitiren "Tamam")
    SLIDER_TARGET,
    SLIDER_GRAB,
    SLIDER_RELEASE,
    SLIDER_CONFIRM,
    // Çizgi takibi: value = ulaşılan ilerleme (yol örneği sırası)
    TRACE_START,
    TRACE_OFF_PATH,
    TRACE_BACK,
    TRACE_RELEASE,
    TRACE_END,
    // V12: Stroop (frontend bank/tests/stroop). Tuşlar KEYSTROKE / KEY_UP ile, değer KeyboardEvent.code (ör. "KeyD").
    // STROOP_STIMULUS "aşama:deneme:kelime:renk" (aşama P alıştırma, T asıl; renkler R G B Y),
    // STROOP_RESPONSE "aşama:deneme:cevap:doğru" (doğru 1/0), STROOP_TIMEOUT "aşama:deneme"
    STROOP_STIMULUS,
    STROOP_RESPONSE,
    STROOP_TIMEOUT
}
