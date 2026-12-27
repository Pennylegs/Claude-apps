package app.easygurdy;

/** Records what the UI sends; reports a fixed wheel state for screenshots. */
final class FakeInstrument implements Instrument {
    float[] melody = new float[0];
    boolean touching;
    float fingerSpeed;
    int crankMode;
    int sound, space;
    float[] harmonics = new float[8];
    final java.util.List<Integer> loopCommands = new java.util.ArrayList<>();
    long coupUntil;
    float[] fakeState = {1.7f, 0.9f, 1.0f, 0.8f, 3, 0.62f, 7.5f, 2};

    @Override public void start() {}
    @Override public void stop() {}
    @Override public void setMelody(float[] hz) { melody = hz.clone(); }
    @Override public void setDrones(float d, float m, float t) {}
    @Override public void setOptions(boolean d, boolean m, boolean t, boolean g, int crank, float thr) { crankMode = crank; }
    @Override public void setCrank(boolean touching, float speed, long lastMove) { this.touching = touching; fingerSpeed = speed; }
    @Override public void coup(long until) { coupUntil = until; }
    @Override public void setSound(int index) { sound = index; }
    @Override public void setHarmonics(float[] levels) { harmonics = levels.clone(); }
    @Override public void setSpace(int s) { space = s; }
    @Override public void loop(int command) { loopCommands.add(command); }
    @Override public void readState(float[] out) { System.arraycopy(fakeState, 0, out, 0, Math.min(out.length, fakeState.length)); }
}
