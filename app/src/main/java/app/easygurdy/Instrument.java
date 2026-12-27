package app.easygurdy;

/** What the UI talks to. The real one is {@link NativeInstrument}; tests use a fake. */
interface Instrument {
    int CRANK_HAND = 0, CRANK_FLYWHEEL = 1, CRANK_AUTO = 2;
    /** Looper states (readState[4]) and commands (loop()). */
    int LOOP_EMPTY = 0, LOOP_RECORDING = 1, LOOP_PLAYING = 2, LOOP_OVERDUBBING = 3, LOOP_STOPPED = 4;
    int LOOP_TAP = 1, LOOP_PLAY_STOP = 2, LOOP_UNDO = 3, LOOP_CLEAR = 4;
    int STATE_SIZE = 8;

    void start();

    void stop();

    /** Melody first, then harmony voices (max 3). */
    void setMelody(float[] hz);

    void setDrones(float droneHz, float moucheHz, float trompHz);

    void setOptions(boolean droneOn, boolean moucheOn, boolean trompOn, boolean glide, int crankMode,
                    float buzzThreshold);

    /** Instrument voice: an index into GurdyView.SOUND_NAMES. */
    void setSound(int index);

    /** Harmonic drawbars 0..1: sub-octave, then the 2nd..8th harmonics of the melody. */
    void setHarmonics(float[] levels);

    /** Room: 0 the voice's own, 1 Dry, 2 Room, 3 Hall, 4 Cathedral. */
    void setSpace(int space);

    /** A looper button press (LOOP_TAP etc). */
    void loop(int command);

    /** Finger on the crank: speed in wheel revolutions/second, time of the last movement. */
    void setCrank(boolean touching, float fingerSpeed, long lastMoveNanos);

    /** Auto-crank: a burst of speed until the given System.nanoTime(). */
    void coup(long untilNanos);

    /** Fills {wheel speed (rev/s), wheel angle (rad), loudness 0..1.25, buzz 0..1,
     *  loop state, loop position 0..1, loop length (s), loop layers}. */
    void readState(float[] out);
}
