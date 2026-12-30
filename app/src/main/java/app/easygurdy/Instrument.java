package app.easygurdy;

/**
 * What the UI talks to. The real one is {@link NativeInstrument}; tests use a fake.
 * Calls that take a gurdy number g go to gurdy 0 (always playing) or gurdy 1 (heard in duo mode).
 */
interface Instrument {
    int CRANK_HAND = 0, CRANK_FLYWHEEL = 1, CRANK_AUTO = 2;
    /** Looper states (readState[4]) and commands (loop()). */
    int LOOP_EMPTY = 0, LOOP_RECORDING = 1, LOOP_PLAYING = 2, LOOP_OVERDUBBING = 3, LOOP_STOPPED = 4;
    int LOOP_TAP = 1, LOOP_PLAY_STOP = 2, LOOP_UNDO = 3, LOOP_CLEAR = 4;
    int STATE_SIZE = 12;
    /** Where each gurdy's {speed, angle, level, buzz} start in readState. */
    int[] STATE_GURDY = {0, 8};
    int MAX_NOTES = 8;

    void start();

    void stop();

    /** Notes to sound, top (melody) first: harmony voices or every held key (max MAX_NOTES). */
    void setMelody(int g, float[] hz);

    /** Drone tuning, shared by both gurdies. */
    void setDrones(float droneHz, float moucheHz, float trompHz);

    void setOptions(int g, boolean droneOn, boolean moucheOn, boolean trompOn, boolean glide, int crankMode,
                    float buzzThreshold);

    /** Instrument voice: an index into GurdyView.SOUND_NAMES. */
    void setSound(int g, int index);

    /** Harmonic drawbars 0..1: sub-octave, then the 2nd..8th harmonics of the melody. */
    void setHarmonics(int g, float[] levels);

    /** Room, shared: 0 the voice's own, 1 Dry, 2 Room, 3 Hall, 4 Cathedral. */
    void setSpace(int space);

    /** Second gurdy on or off. */
    void setDuo(boolean on);

    /** A looper button press (LOOP_TAP etc). The loop records both gurdies. */
    void loop(int command);

    /** Finger on the crank: speed in wheel revolutions/second, time of the last movement. */
    void setCrank(int g, boolean touching, float fingerSpeed, long lastMoveNanos);

    /** Auto-crank: a burst of speed until the given System.nanoTime(). */
    void coup(int g, long untilNanos);

    /** Fills {gurdy 0: wheel speed (rev/s), wheel angle (rad), loudness 0..1.25, buzz 0..1,
     *  loop state, loop position 0..1, loop length (s), loop layers,
     *  gurdy 1: wheel speed, wheel angle, loudness, buzz}. */
    void readState(float[] out);
}
