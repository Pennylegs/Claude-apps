package app.easygurdy;

/** The C++ synth (gurdy_synth.h) playing through Oboe (gurdy_engine.cpp). */
final class NativeInstrument implements Instrument {
    static {
        System.loadLibrary("gurdy");
    }

    @Override public void start() { nStart(); }
    @Override public void stop() { nStop(); }
    @Override public void setMelody(float[] hz) { nSetMelody(hz); }
    @Override public void setDrones(float d, float m, float t) { nSetDrones(d, m, t); }

    @Override
    public void setOptions(boolean droneOn, boolean moucheOn, boolean trompOn, boolean glide, int crankMode,
                           float buzzThreshold) {
        nSetOptions(droneOn, moucheOn, trompOn, glide, crankMode, buzzThreshold);
    }

    @Override public void setCrank(boolean touching, float speed, long lastMove) { nSetCrank(touching, speed, lastMove); }
    @Override public void coup(long untilNanos) { nCoup(untilNanos); }
    @Override public void setSound(int index) { nSetSound(index); }
    @Override public void setHarmonics(float[] levels) { nSetHarmonics(levels); }
    @Override public void setSpace(int space) { nSetSpace(space); }
    @Override public void loop(int command) { nLoop(command); }
    @Override public void readState(float[] out) { nReadState(out); }

    private static native boolean nStart();
    private static native void nStop();
    private static native void nSetMelody(float[] hz);
    private static native void nSetDrones(float drone, float mouche, float tromp);
    private static native void nSetOptions(boolean droneOn, boolean moucheOn, boolean trompOn, boolean glide,
                                           int crankMode, float buzzThreshold);
    private static native void nSetCrank(boolean touching, float fingerSpeed, long lastMoveNanos);
    private static native void nCoup(long untilNanos);
    private static native void nSetSound(int index);
    private static native void nSetHarmonics(float[] levels);
    private static native void nSetSpace(int space);
    private static native void nLoop(int command);
    private static native void nReadState(float[] out);
}
