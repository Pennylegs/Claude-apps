package app.easygurdy;

/** Records what the UI sends (per gurdy); reports a fixed wheel state for screenshots. */
final class FakeInstrument implements Instrument {
    float[][] melodies = {new float[0], new float[0]};
    float[] melody = new float[0];          // gurdy 0's, for older tests
    boolean[] touchingG = new boolean[2];
    boolean touching;                       // gurdy 0's
    float fingerSpeed;
    int crankMode;
    int[] sounds = new int[2];
    int sound, space;
    boolean duo;
    float[][] harmonicsG = {new float[8], new float[8]};
    float[] harmonics = new float[8];
    boolean[] droneOnG = new boolean[2];
    final java.util.List<Integer> loopCommands = new java.util.ArrayList<>();
    long coupUntil;
    float[] fakeState = {1.7f, 0.9f, 1.0f, 0.8f, 3, 0.62f, 7.5f, 2, 1.1f, 2.4f, 0.8f, 0f};

    @Override public void start() {}
    @Override public void stop() {}
    @Override public void setMelody(int g, float[] hz) { melodies[g] = hz.clone(); if (g == 0) melody = melodies[0]; }
    @Override public void setDrones(float d, float m, float t) {}
    @Override public void setOptions(int g, boolean d, boolean m, boolean t, boolean gl, int crank, float thr) {
        crankMode = crank;
        droneOnG[g] = d;
    }
    @Override public void setCrank(int g, boolean touching, float speed, long lastMove) {
        touchingG[g] = touching;
        if (g == 0) { this.touching = touching; fingerSpeed = speed; }
    }
    @Override public void coup(int g, long until) { coupUntil = until; }
    @Override public void setSound(int g, int index) { sounds[g] = index; if (g == 0) sound = index; }
    @Override public void setHarmonics(int g, float[] levels) { harmonicsG[g] = levels.clone(); if (g == 0) harmonics = harmonicsG[0]; }
    @Override public void setSpace(int s) { space = s; }
    @Override public void setDuo(boolean on) { duo = on; }
    @Override public void loop(int command) { loopCommands.add(command); }
    @Override public void readState(float[] out) { System.arraycopy(fakeState, 0, out, 0, Math.min(out.length, fakeState.length)); }
}
