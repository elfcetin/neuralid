package neuralid.backend.service.bank;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class InputDeviceTest {

    @Test
    void parsesTheRecorderValue() {
        assertEquals(new InputDevice("trackpad", 1440, 900, 2.0), InputDevice.parse(
                "choice=trackpad;screen=1440x900;dpr=2;window=1440x820;arena=800x500;arenaPx=800x500"));
        assertEquals(new InputDevice("mouse", 1920, 1080, 1.25),
                InputDevice.parse("choice=mouse;screen=1920x1080;dpr=1.25"));
    }

    @Test
    void unknownOrBrokenPartsAreNull() {
        assertEquals(new InputDevice("unknown", null, null, null), InputDevice.parse(null));
        assertEquals(new InputDevice("unknown", null, null, null),
                InputDevice.parse("choice=pen;screen=big;dpr=0;junk"));
        assertEquals(new InputDevice("unknown", 0, 0, null), InputDevice.parse("choice=unknown;screen=0x0;dpr=-1"));
    }
}
