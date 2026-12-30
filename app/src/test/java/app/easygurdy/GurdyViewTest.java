package app.easygurdy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.util.DisplayMetrics;
import android.view.MotionEvent;
import android.view.View;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;

/** Renders the real UI headlessly and drives it with synthetic touches. Phone: 2400x1080 @ 420dpi. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w914dp-h411dp-land-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class GurdyViewTest {
    private Context ctx;
    private FakeInstrument inst;
    private GurdyView view;
    private int w, h;

    @Before
    public void setUp() {
        ctx = RuntimeEnvironment.getApplication();
        ctx.getSharedPreferences("gurdy", Context.MODE_PRIVATE).edit().clear().commit();
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        w = dm.widthPixels;
        h = dm.heightPixels;
        inst = new FakeInstrument();
        view = new GurdyView(ctx, inst);
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, w, h);
        view.setOverlaysForTest(false, false); // dismiss the first-launch help
    }

    private void shot(String name) throws Exception {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(b));
        File d = new File(System.getProperty("shots.dir", "build/shots"));
        d.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(d, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    private long t0 = 1000;

    private void touch(int action, int id, float x, float y, long t) {
        MotionEvent e;
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_MOVE) {
            MotionEvent.PointerProperties[] pp = {new MotionEvent.PointerProperties()};
            pp[0].id = id;
            pp[0].toolType = MotionEvent.TOOL_TYPE_FINGER;
            MotionEvent.PointerCoords[] pc = {new MotionEvent.PointerCoords()};
            pc[0].x = x;
            pc[0].y = y;
            e = MotionEvent.obtain(t0, t, action, 1, pp, pc, 0, 0, 1, 1, 0, 0, 0, 0);
        } else {
            throw new IllegalArgumentException();
        }
        view.onTouchEvent(e);
        e.recycle();
    }

    private void tap(float x, float y) {
        touch(MotionEvent.ACTION_DOWN, 0, x, y, t0);
        touch(MotionEvent.ACTION_UP, 0, x, y, t0 + 40);
    }

    private void tap(android.graphics.RectF r) {
        tap(r.centerX(), r.centerY());
    }

    /** Dragging a drawbar sets that harmonic; every voice tile selects its voice. */
    @Test
    public void soundPanelDrawbarsAndVoices() {
        view.setOverlaysForTest(false, false, true);
        android.graphics.RectF bar = view.drawbarForTest(3);  // 4th harmonic
        touch(MotionEvent.ACTION_DOWN, 0, bar.centerX(), bar.bottom - 2, t0);
        touch(MotionEvent.ACTION_MOVE, 0, bar.centerX(), bar.top + bar.height() * 0.25f, t0 + 30);
        assertEquals(0.75f, inst.harmonics[3], 0.03f);
        touch(MotionEvent.ACTION_MOVE, 0, bar.centerX(), bar.top - 50, t0 + 60);  // past the top: full
        assertEquals(1.0f, inst.harmonics[3], 1e-6f);
        touch(MotionEvent.ACTION_UP, 0, bar.centerX(), bar.top - 50, t0 + 90);
        assertTrue("drag must not close the panel", view.soundPanelOpenForTest());
        for (int i = 0; i < GurdyView.SOUND_NAMES.length; i++) {
            tap(view.voiceTileForTest(i));
            assertEquals(i, inst.sound);
        }
        tap(5, 5); // outside the panel closes it
        assertTrue(!view.soundPanelOpenForTest());
    }

    /** Looper buttons send their commands on press; Clear needs a second tap. */
    @Test
    public void looperButtons() {
        inst.fakeState[4] = Instrument.LOOP_PLAYING;
        view.draw(new Canvas(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888))); // reads state
        android.graphics.RectF rec = view.loopButtonForTest(0);
        touch(MotionEvent.ACTION_DOWN, 0, rec.centerX(), rec.centerY(), t0);
        assertEquals(Integer.valueOf(Instrument.LOOP_TAP), inst.loopCommands.get(0)); // on press
        touch(MotionEvent.ACTION_UP, 0, rec.centerX(), rec.centerY(), t0 + 30);
        tap(view.loopButtonForTest(1));
        tap(view.loopButtonForTest(2));
        tap(view.loopButtonForTest(3));               // arms Clear only
        assertEquals(3, inst.loopCommands.size());
        tap(view.loopButtonForTest(3));               // confirms
        assertEquals(java.util.Arrays.asList(Instrument.LOOP_TAP, Instrument.LOOP_PLAY_STOP, Instrument.LOOP_UNDO,
                Instrument.LOOP_CLEAR), inst.loopCommands);
        // the loop buttons never turn the crank
        assertTrue(!inst.touching);
    }

    @Test
    public void screenshots() throws Exception {
        String[] names = {"thumb", "grid", "rows", "piano"};
        for (int l = 0; l < 4; l++) {
            view.setLayoutForTest(l, false, 2);
            float[] p = view.keyPointForTest(5);
            touch(MotionEvent.ACTION_DOWN, 0, p[0], p[1], t0);
            shot("layout_" + names[l]);
            touch(MotionEvent.ACTION_UP, 0, p[0], p[1], t0 + 10);
        }
        shot("looper_strip");
        // SOUND opens the sound panel
        float[] sb = view.soundButtonForTest();
        tap(sb[0], sb[1]);
        assertTrue(view.soundPanelOpenForTest());
        tap(view.voiceTileForTest(9));               // Glass
        assertEquals(9, inst.sound);
        tap(view.recipeForTest(4));                  // Bell recipe
        assertEquals(0.7f, inst.harmonics[2], 1e-6f);
        tap(view.spaceChipForTest(3));               // Hall
        assertEquals(3, inst.space);
        shot("sound_panel");
        tap(view.voiceTileForTest(11));              // Done
        assertTrue(!view.soundPanelOpenForTest());
        view.setLayoutForTest(GurdyView.LAYOUT_THUMB, true, 0);
        shot("layout_thumb_lefthanded");
        view.setOverlaysForTest(false, true);
        shot("overlay_more");
        view.setOverlaysForTest(true, false);
        shot("overlay_help");
    }

    /** Sliding one finger key-to-key through every key plays every scale note in order. */
    @Test
    public void slidingThroughEveryKeyPlaysTheScale() {
        for (int l = 0; l < 4; l++) {
            for (int swap = 0; swap < 2; swap++) {
                view.setLayoutForTest(l, swap == 1, 0);
                int n = view.keyCountForTest();
                float[] p = view.keyPointForTest(0);
                long t = t0;
                touch(MotionEvent.ACTION_DOWN, 0, p[0], p[1], t);
                for (int i = 0; i < n; i++) {
                    p = view.keyPointForTest(i);
                    touch(MotionEvent.ACTION_MOVE, 0, p[0], p[1], t += 16);
                    assertEquals("layout " + l + " swap " + swap + " key " + i,
                            view.keyNoteForTest(i), view.currentMelodyForTest());
                    assertEquals(Music.hz(view.keyNoteForTest(i)), inst.melody[0], 0.01f);
                }
                touch(MotionEvent.ACTION_UP, 0, p[0], p[1], t + 16);
                // released: back to the open string (the root)
                assertEquals(Music.KEY_ROOTS[0], view.currentMelodyForTest());
            }
        }
    }

    /** In the thumb fan, consecutive scale notes sit next to each other (no jumps across the fan). */
    @Test
    public void thumbFanNeighboursAreClose() {
        view.setLayoutForTest(GurdyView.LAYOUT_THUMB, false, 0);
        float mm = ctx.getResources().getDisplayMetrics().xdpi / 25.4f;
        for (int i = 1; i < view.keyCountForTest(); i++) {
            float[] a = view.keyPointForTest(i - 1), b = view.keyPointForTest(i);
            double d = Math.hypot(a[0] - b[0], a[1] - b[1]) / mm;
            assertTrue("keys " + (i - 1) + "->" + i + " are " + d + " mm apart", d < 20);
        }
    }

    /** Circling the crank at one turn per second reports about 1 rev/s to the instrument. */
    @Test
    public void crankSpeedMatchesFinger() {
        float[] wh = view.wheelForTest();
        float r = wh[2] * 0.6f;
        long t = t0;
        touch(MotionEvent.ACTION_DOWN, 0, wh[0] + r, wh[1], t);
        for (int i = 1; i <= 120; i++) { // 2 seconds at 60 events/s, one turn per second
            double a = 2 * Math.PI * i / 60.0;
            touch(MotionEvent.ACTION_MOVE, 0, wh[0] + r * (float) Math.cos(a), wh[1] + r * (float) Math.sin(a), t += 1000 / 60);
        }
        assertTrue(inst.touching);
        assertEquals(1.0f, inst.fingerSpeed, 0.08f);
        touch(MotionEvent.ACTION_UP, 0, wh[0], wh[1], t + 16);
        assertTrue(!inst.touching);
    }

    /** Two fingers down at once (pointer ids 0 and 1), then lift the second. */
    private MotionEvent multi(int action, float[][] pts, long t) {
        int n = pts.length;
        MotionEvent.PointerProperties[] pp = new MotionEvent.PointerProperties[n];
        MotionEvent.PointerCoords[] pc = new MotionEvent.PointerCoords[n];
        for (int i = 0; i < n; i++) {
            pp[i] = new MotionEvent.PointerProperties();
            pp[i].id = i;
            pp[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            pc[i] = new MotionEvent.PointerCoords();
            pc[i].x = pts[i][0];
            pc[i].y = pts[i][1];
        }
        return MotionEvent.obtain(t0, t, action, n, pp, pc, 0, 0, 1, 1, 0, 0, 0, 0);
    }

    private void send(MotionEvent e) {
        view.onTouchEvent(e);
        e.recycle();
    }

    private void more(int tile) {
        view.setOverlaysForTest(false, true);
        tap(view.tileForTest(tile));
        view.setOverlaysForTest(false, false);
    }

    /** NOTES AT ONCE: One plays only the highest key; Many plays every key held. */
    @Test
    public void holdingSeveralKeys() {
        view.setLayoutForTest(GurdyView.LAYOUT_GRID, false, 0);
        float[] a = view.keyPointForTest(0), b = view.keyPointForTest(4);
        int lo = view.keyNoteForTest(0), hi = view.keyNoteForTest(4);
        send(multi(MotionEvent.ACTION_DOWN, new float[][]{a}, t0));
        send(multi(MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), new float[][]{a, b}, t0 + 20));
        assertEquals(1, inst.melody.length);                           // One: highest wins
        assertEquals(Music.hz(hi), inst.melody[0], 0.01f);
        send(multi(MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), new float[][]{a, b}, t0 + 40));
        send(multi(MotionEvent.ACTION_UP, new float[][]{a}, t0 + 60));

        more(GurdyView.S_NOTES);                                       // Many
        float[] c = view.keyPointForTest(9);
        int top = view.keyNoteForTest(9);
        send(multi(MotionEvent.ACTION_DOWN, new float[][]{a}, t0));
        send(multi(MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), new float[][]{a, b}, t0 + 20));
        send(multi(MotionEvent.ACTION_POINTER_DOWN | (2 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), new float[][]{a, b, c}, t0 + 40));
        assertEquals(3, inst.melody.length);
        assertEquals(Music.hz(top), inst.melody[0], 0.01f);
        assertEquals(Music.hz(hi), inst.melody[1], 0.01f);
        assertEquals(Music.hz(lo), inst.melody[2], 0.01f);
        send(multi(MotionEvent.ACTION_POINTER_UP | (2 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), new float[][]{a, b, c}, t0 + 60));
        assertEquals(2, inst.melody.length);                           // let go of one: the others keep sounding
    }

    /** OCTAVE: "2 lower" plays every key two octaves down (a quarter of the frequency). */
    @Test
    public void octaveGoesLower() {
        view.setLayoutForTest(GurdyView.LAYOUT_GRID, false, 0);
        float[] p = view.keyPointForTest(3);
        int note = view.keyNoteForTest(3);
        view.setOverlaysForTest(false, false, true);
        tap(view.octaveChipForTest(0));                                // 2 lower
        tap(view.voiceTileForTest(11));                                // Done
        touch(MotionEvent.ACTION_DOWN, 0, p[0], p[1], t0);
        assertEquals(Music.hz(note) / 4, inst.melody[0], 0.01f);
        touch(MotionEvent.ACTION_UP, 0, p[0], p[1], t0 + 20);
        assertEquals(Music.hz(Music.KEY_ROOTS[0]) / 4, inst.melody[0], 0.01f);  // open string too
    }

    /** SECOND GURDY: two complete instruments; each one's keys and wheel drive only that gurdy. */
    @Test
    public void twoGurdiesPlayTogether() throws Exception {
        for (int l = 0; l < 4; l++) {
            view.setLayoutForTest(l, false, 0);
            if (!view.duoForTest()) more(GurdyView.S_DUO);
            assertTrue(inst.duo);
            int n = view.keyCountForTest();
            assertEquals("layout " + l, l == GurdyView.LAYOUT_PIANO ? 50 : 30, n);  // 15 keys each (Piano: 25)
            int k0 = -1, k1 = -1;
            for (int i = 0; i < n; i++) {
                if (view.keyGurdyForTest(i) == 0 && view.keyNoteForTest(i) == Music.KEY_ROOTS[0] + 7) k0 = i;
                if (view.keyGurdyForTest(i) == 1 && view.keyNoteForTest(i) == Music.KEY_ROOTS[0] + 12) k1 = i;
            }
            float[] a = view.keyPointForTest(k0), b = view.keyPointForTest(k1);
            send(multi(MotionEvent.ACTION_DOWN, new float[][]{a}, t0));
            send(multi(MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), new float[][]{a, b}, t0 + 20));
            assertEquals(Music.hz(Music.KEY_ROOTS[0] + 7), inst.melodies[0][0], 0.01f);
            assertEquals(Music.hz(Music.KEY_ROOTS[0] + 12), inst.melodies[1][0], 0.01f);
            if (l == 0) shot("duo_thumb");
            if (l == 1) shot("duo_grid");
            send(multi(MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), new float[][]{a, b}, t0 + 40));
            send(multi(MotionEvent.ACTION_UP, new float[][]{a}, t0 + 60));
        }
        // each wheel cranks its own gurdy
        for (int g = 0; g < 2; g++) {
            float[] wh = view.wheelForTest(g);
            touch(MotionEvent.ACTION_DOWN, 0, wh[0] + wh[2] * 0.6f, wh[1], t0);
            assertTrue(inst.touchingG[g]);
            assertTrue(!inst.touchingG[1 - g]);
            touch(MotionEvent.ACTION_UP, 0, wh[0] + wh[2] * 0.6f, wh[1], t0 + 30);
        }
        // tapping gurdy 2's name opens its sound panel; voice and harmonics go to gurdy 2 only
        tap(view.labelForTest(1));
        assertTrue(view.soundPanelOpenForTest());
        tap(view.voiceTileForTest(6));                                 // Choir
        tap(view.recipeForTest(1));                                    // Octaves
        tap(view.octaveChipForTest(1));                                // 1 lower
        assertEquals(6, inst.sounds[1]);
        assertEquals(0, inst.sounds[0]);
        assertEquals(0.8f, inst.harmonicsG[1][1], 1e-6f);
        assertEquals(0f, inst.harmonicsG[0][1], 1e-6f);
        assertEquals(Music.hz(Music.KEY_ROOTS[0]) / 2, inst.melodies[1][0], 0.01f);
        shot("duo_sound_panel");
        tap(view.gurdyTabForTest(0));
        tap(view.voiceTileForTest(1));                                 // Electric on gurdy 1
        assertEquals(1, inst.sounds[0]);
        tap(view.voiceTileForTest(11));
        view.setLayoutForTest(GurdyView.LAYOUT_THUMB, true, 0);
        shot("duo_thumb_lefthanded");
        // the second gurdy has no drones of its own; turning duo off silences it
        assertTrue(!inst.droneOnG[1]);
        more(GurdyView.S_DUO);
        assertTrue(!inst.duo);
        assertEquals(15, view.keyCountForTest());
    }
}
