package app.easygurdy;

/** What the UI talks to. The real one is {@link NativeInstrument}; tests use a fake. */
interface Instrument {
    int CRANK_HAND = 0, CRANK_FLYWHEEL = 1, CRANK_AUTO = 2;

    void start();

    void stop();

    /** Melody first, then harmony voices (max 3). */
    void setMelody(float[] hz);

    void setDrones(float droneHz, float moucheHz, float trompHz);

    void setOptions(boolean droneOn, boolean moucheOn, boolean trompOn, boolean glide, int crankMode,
                    float buzzThreshold);

    /** Instrument voice: an index into GurdyView.SOUND_NAMES. */
    void setSound(int index);

    /** Finger on the crank: speed in wheel revolutions/second, time of the last movement. */
    void setCrank(boolean touching, float fingerSpeed, long lastMoveNanos);

    /** Auto-crank: a burst of speed until the given System.nanoTime(). */
    void coup(long untilNanos);

    /** Fills {wheel speed (rev/s), wheel angle (rad), loudness 0..1.25, buzz 0..1}. */
    void readState(float[] out);
}
