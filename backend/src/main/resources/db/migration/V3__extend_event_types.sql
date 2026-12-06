-- KEY_UP (dwell time için) ve MOUSE_MOVE (fare dinamiği için) olay tipleri
ALTER TABLE interaction_event DROP CONSTRAINT interaction_event_event_type_check;

ALTER TABLE interaction_event ADD CONSTRAINT chk_event_type
    CHECK (event_type IN ('KEYSTROKE', 'DELETION', 'PAUSE', 'MOUSE_CLICK', 'KEY_UP', 'MOUSE_MOVE'));