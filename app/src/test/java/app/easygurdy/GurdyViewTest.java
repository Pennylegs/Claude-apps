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
        view.setLayoutForTest(GurdyView.LAYOUT_THUMB, true, 0);        view.setLayoutForTest(GurdyView.LAYOUT_THUMB, true, 0);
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
}
