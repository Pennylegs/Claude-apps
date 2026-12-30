package app.easygurdy;

/** The C++ synth (gurdy_synth.h) playing through Oboe (gurdy_engine.cpp). */
final class NativeInstrument implements Instrument {
    static {
        System.loadLibrary("gurdy");
    }

    @Override public void start() { nStart(); }
    @Override public void stop() { nStop(); }
    @Override public void setMelody(int g, float[] hz) { nSetMelody(g, hz); }
    @Override public void setDrones(float d, float m, float t) { nSetDrones(d, m, t); }

    @Override
    public void setOptions(int g, boolean droneOn, boolean moucheOn, boolean trompOn, boolean glide, int crankMode,
                           float buzzThreshold) {
        nSetOptions(g, droneOn, moucheOn, trompOn, glide, crankMode, buzzThreshold);
    }

    @Override public void setCrank(int g, boolean touching, float speed, long lastMove) { nSetCrank(g, touching, speed, lastMove); }
    @Override public void coup(int g, long untilNanos) { nCoup(g, untilNanos); }
    @Override public void setSound(int g, int index) { nSetSound(g, index); }
    @Override public void setHarmonics(int g, float[] levels) { nSetHarmonics(g, levels); }
    @Override public void setSpace(int space) { nSetSpace(space); }
    @Override public void setDuo(boolean on) { nSetDuo(on); }
    @Override public void loop(int command) { nLoop(command); }
    @Override public void readState(float[] out) { nReadState(out); }

    private static native boolean nStart();
    private static native void nStop();
    private static native void nSetMelody(int g, float[] hz);
    private static native void nSetDrones(float drone, float mouche, float tromp);
    private static native void nSetOptions(int g, boolean droneOn, boolean moucheOn, boolean trompOn, boolean glide,
                                           int crankMode, float buzzThreshold);
    private static native void nSetCrank(int g, boolean touching, float fingerSpeed, long lastMoveNanos);
    private static native void nCoup(int g, long untilNanos);
    private static native void nSetSound(int g, int index);
    private static native void nSetHarmonics(int g, float[] levels);
    private static native void nSetSpace(int space);
    private static native void nSetDuo(boolean on);
    private static native void nLoop(int command);
    private static native void nReadState(float[] out);
}
