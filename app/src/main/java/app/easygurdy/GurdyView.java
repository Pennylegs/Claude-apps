package app.easygurdy;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.DisplayMetrics;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Whole-screen instrument UI (landscape). Top: control bar. One side: the key box, in one of
 * four layouts. Other side: the crank wheel. "Swap hands" mirrors the two sides.
 *
 * Key layouts:
 *  THUMB - three curved rows fanned around the bottom corner, where a thumb naturally sweeps
 *          while both hands hold the phone. Notes snake from the inner row outward, so a slide
 *          along a row is a scale run and the next note is always right next to your thumb.
 *  GRID  - 3 x 5 big pads, low row at the bottom: one-hand playing with fingertips.
 *  ROWS  - one long row of scale keys (the classic key box, scale notes only).
 *  PIANO - all 12 notes: scale keys below, the others as raised keys above.
 */
final class GurdyView extends View {
    // ---- colors ----
    private static final int BG = 0xFF140D08;
    private static final int WOOD = 0xFF9A6332;
    private static final int WOOD_LIGHT = 0xFFC88A4E;
    private static final int WOOD_DARK = 0xFF5A3518;
    private static final int EBONY = 0xFF221C19;
    private static final int EBONY_LIGHT = 0xFF3A302B;
    private static final int AMBER = 0xFFFFB347;
    private static final int RED = 0xFFE8553A;
    private static final int CREAM = 0xFFF3E3C3;
    private static final int MUTED = 0xFF8F7C66;

    // ---- keyboard layouts ----
    static final int LAYOUT_THUMB = 0, LAYOUT_GRID = 1, LAYOUT_ROWS = 2, LAYOUT_PIANO = 3;
    private static final String[] LAYOUT_NAMES = {"Thumb", "Grid", "Rows", "Piano"};

    // ---- top bar ----
    private static final int B_SOUND = 0, B_KEY = 1, B_MODE = 2, B_LAYOUT = 3, B_CHORD = 4, B_DOG = 5,
            B_CRANK = 6, B_MORE = 7, NB = 8;
    private static final String[] B_CAPTIONS = {"SOUND", "KEY", "SCALE", "KEYBOARD", "CHORDS", "BUZZ AT",
            "CRANK", ""};
    /** Instrument voices, in the order of kPresets in gurdy_presets.h (checked by a unit test). */
    static final String[] SOUND_NAMES = {"Gurdy", "Electric", "Pipes", "Organ", "Nyckel", "Synth", "Choir",
            "Sitar", "Accordion", "Glass", "Throat"};
    /** Which voices have the trompette's buzzing bridge (preset buzz > 0). */
    static final boolean[] SOUND_BUZZES = {true, true, false, false, false, true, false,
            false, false, false, false};
    static final String[] SPACE_NAMES = {"Voice", "Dry", "Room", "Hall", "Cathedral"};
    /** Harmonic drawbars: sub-octave, then the 2nd..8th harmonics, named by their interval. */
    static final String[] HARM_LABELS = {"½", "2", "3", "4", "5", "6", "7", "8"};
    static final String[] HARM_NAMES = {"sub", "octave", "12th", "2 oct", "17th", "19th", "♭21st", "3 oct"};
    static final String[] RECIPE_NAMES = {"Pure", "Octaves", "Fifths", "Bright", "Bell"};
    static final float[][] RECIPES = {
            {0, 0, 0, 0, 0, 0, 0, 0},
            {0.3f, 0.8f, 0, 0.6f, 0, 0, 0, 0.4f},
            {0.4f, 0, 0.8f, 0, 0, 0.5f, 0, 0},
            {0, 0.5f, 0.5f, 0.5f, 0.4f, 0.35f, 0.3f, 0.3f},
            {0, 0.3f, 0.7f, 0, 0.6f, 0, 0.5f, 0},
    };
    private static final String[] DOG_NAMES = {"Easy", "Med", "Hard"};
    private static final float[] DOG_THRESH = {1.15f, 1.45f, 1.8f};
    private static final String[] CRANK_NAMES = {"Hand", "Flywheel", "Auto"};

    // ---- settings panel tiles ----
    private static final int S_SLIDE = 0, S_DRONE = 1, S_MOUCHE = 2, S_TROMP = 3, S_HANDS = 4, S_HELP = 5, NS = 6;
    private static final String[] S_CAPTIONS = {"SLIDE BETWEEN NOTES", "BOURDON (low drone)",
            "MOUCHE (mid drone)", "TROMPETTE (buzz string)", "CRANK SIDE", "HOW TO PLAY"};

    // ---- key kinds ----
    private static final int K_COLUMN = 0, K_UPPER = 1, K_PAD = 2, K_ARC = 3;

    private static final class Key {
        int midi, kind;
        final RectF rect = new RectF();   // screen coords (COLUMN, UPPER, PAD)
        Path path;                        // screen coords (ARC)
        float r0, r1, a0, a1;             // ARC: radii and angles (radians, measured away from the edge)
        float lx, ly;                     // label position, screen coords
        float size;                       // label size hint
    }

    private final Instrument inst;
    private final SharedPreferences prefs;
    private final float dp, mm;

    // ---- settings ----
    private int keyIdx, modeIdx, chordIdx, dogIdx, layoutIdx, crankMode, soundIdx;
    private boolean glide, droneOn, moucheOn, trompOn, swapHands;
    private boolean showHelp, showSettings, showSound;
    private int spaceIdx;
    private final float[] harm = new float[8];

    // ---- sound panel ----
    private final RectF soundPanel = new RectF();
    private final RectF[] voiceTiles = new RectF[12];   // 11 voices + Done
    private final RectF[] drawbars = new RectF[8];
    private final RectF[] recipeChips = new RectF[5];
    private final RectF[] spaceChips = new RectF[5];
    private final RectF voiceTitle = new RectF(), harmTitle = new RectF(), spaceTitle = new RectF();
    private int drawbarPointer = -1, drawbarIdx = -1;

    // ---- looper strip (above the wheel) ----
    private final RectF loopBar = new RectF();
    private final RectF[] loopButtons = new RectF[4];
    private long clearArmedUntil;

    // ---- layout (screen coords) ----
    private int w, h;
    private final RectF[] buttons = new RectF[NB];
    private final RectF[] tiles = new RectF[NS];
    private final RectF keyRegion = new RectF();   // everything the key box may use
    private final RectF stringArea = new RectF();  // live string display (may be empty)
    private final RectF wheelArea = new RectF();
    private float wheelCx, wheelCy, wheelR;
    private float pivotX, pivotY;                  // THUMB fan center
    private final ArrayList<Key> keys = new ArrayList<>();

    // ---- touch state (indexed by pointer id) ----
    private static final int MAXP = 16;
    private static final int R_NONE = -1, R_WHEEL = -2, R_BUTTON = -3, R_IGNORE = -4;
    private final int[] role = new int[MAXP];
    private float lastAngle;
    private long lastTime;
    private float accAngle;
    private long accTime;
    private float fingerSpeed;
    private long lastMoveNanos;
    private int wheelPointer = -1;
    private int currentMelody = Integer.MIN_VALUE;
    private int currentChordMode = -1;

    private boolean running;
    private final long startNanos = System.nanoTime();
    private final float[] state = new float[Instrument.STATE_SIZE];

    // ---- drawing objects ----
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF tmp = new RectF();
    private Shader wheelShader, boxShader;

    GurdyView(Context ctx, Instrument inst) {
        super(ctx);
        this.inst = inst;
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        dp = dm.density;
        float xdpi = dm.xdpi > 50 ? dm.xdpi : 160 * dp;
        mm = xdpi / 25.4f;
        prefs = ctx.getSharedPreferences("gurdy", Context.MODE_PRIVATE);
        keyIdx = prefs.getInt("key", 0);
        modeIdx = prefs.getInt("mode", 0);
        chordIdx = prefs.getInt("chord", 0);
        dogIdx = prefs.getInt("dog", 1);
        layoutIdx = prefs.getInt("layout", LAYOUT_THUMB);
        crankMode = prefs.getInt("crank", Instrument.CRANK_HAND);
        soundIdx = Math.max(0, Math.min(SOUND_NAMES.length - 1, prefs.getInt("sound", 0)));
        spaceIdx = Math.max(0, Math.min(SPACE_NAMES.length - 1, prefs.getInt("space", 0)));
        for (int i = 0; i < harm.length; i++) harm[i] = prefs.getFloat("harm" + i, 0f);
        glide = prefs.getBoolean("glide", false);
        droneOn = prefs.getBoolean("drone", true);
        moucheOn = prefs.getBoolean("mouche", true);
        trompOn = prefs.getBoolean("tromp", true);
        swapHands = prefs.getBoolean("swap", false);
        showHelp = !prefs.getBoolean("helpSeen2", false);
        for (int i = 0; i < NB; i++) buttons[i] = new RectF();
        for (int i = 0; i < NS; i++) tiles[i] = new RectF();
        for (RectF[] arr : new RectF[][]{voiceTiles, drawbars, recipeChips, spaceChips, loopButtons})
            for (int i = 0; i < arr.length; i++) arr[i] = new RectF();
        for (int i = 0; i < MAXP; i++) role[i] = R_NONE;
        stroke.setStyle(Paint.Style.STROKE);
        text.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        text.setTextAlign(Paint.Align.CENTER);
        setHapticFeedbackEnabled(true);
        applySettings();
    }

    void setRunning(boolean r) {
        running = r;
        if (r) postInvalidateOnAnimation();
        else releaseAll();
    }

    // ---- test hooks ----
    void setLayoutForTest(int layout, boolean swap, int chord) {
        layoutIdx = layout;
        swapHands = swap;
        chordIdx = chord;
        showHelp = false;
        applySettings();
    }

    void setOverlaysForTest(boolean help, boolean settings) {
        setOverlaysForTest(help, settings, false);
    }

    void setOverlaysForTest(boolean help, boolean settings, boolean sound) {
        showHelp = help;
        showSettings = settings;
        showSound = sound;
    }

    RectF voiceTileForTest(int i) { return voiceTiles[i]; }
    RectF drawbarForTest(int i) { return drawbars[i]; }
    RectF recipeForTest(int i) { return recipeChips[i]; }
    RectF spaceChipForTest(int i) { return spaceChips[i]; }
    RectF loopButtonForTest(int i) { return loopButtons[i]; }
    boolean soundPanelOpenForTest() { return showSound; }

    float[] soundButtonForTest() {
        return new float[]{buttons[B_SOUND].centerX(), buttons[B_SOUND].centerY()};
    }

    int keyCountForTest() {
        return keys.size();
    }

    /** A point inside key i (its label anchor), in screen coords. */
    float[] keyPointForTest(int i) {
        Key k = keys.get(i);
        return new float[]{k.lx, k.kind == K_COLUMN ? k.rect.centerY() : k.ly};
    }

    int keyNoteForTest(int i) {
        return keys.get(i).midi;
    }

    float[] wheelForTest() {
        return new float[]{wheelCx, wheelCy, wheelR};
    }

    int currentMelodyForTest() {
        return currentMelody;
    }

    private void save() {
        prefs.edit().putInt("key", keyIdx).putInt("mode", modeIdx).putInt("chord", chordIdx)
                .putInt("dog", dogIdx).putInt("layout", layoutIdx).putInt("crank", crankMode).putInt("sound", soundIdx).putInt("space", spaceIdx)
                .putBoolean("glide", glide).putBoolean("drone", droneOn).putBoolean("mouche", moucheOn)
                .putBoolean("tromp", trompOn).putBoolean("swap", swapHands)
                .putBoolean("helpSeen2", !showHelp).apply();
        SharedPreferences.Editor he = prefs.edit();
        for (int k = 0; k < harm.length; k++) he.putFloat("harm" + k, harm[k]);
        he.apply();
    }

    private int root() {
        return Music.KEY_ROOTS[keyIdx];
    }

    private int[] mode() {
        return Music.MODES[modeIdx];
    }

    /** Push settings to the instrument and rebuild the layout. */
    private void applySettings() {
        int r = root();
        inst.setDrones(Music.hz(r - 24), Music.hz(r - 12), Music.hz(r - 5));
        inst.setOptions(droneOn, moucheOn, trompOn, glide, crankMode, DOG_THRESH[dogIdx]);
        inst.setSound(soundIdx);
        inst.setSpace(spaceIdx);
        inst.setHarmonics(harm);
        for (int i = 0; i < MAXP; i++) if (role[i] >= 0) role[i] = R_NONE;
        if (wheelPointer >= 0) {
            wheelPointer = -1;
            inst.setCrank(false, 0, 0);
        }
        doLayout();
        currentMelody = Integer.MIN_VALUE;
        updateMelody(false);
    }

    // ================================================================== layout

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        w = nw;
        h = nh;
        doLayout();
    }

    /** Mirror a logical x (key box on the left) to the screen when hands are swapped. */
    private float sx(float x) {
        return swapHands ? w - x : x;
    }

    private void mirrorRect(RectF r) {
        if (!swapHands) return;
        float l = w - r.right, rr = w - r.left;
        r.left = l;
        r.right = rr;
    }

    private void doLayout() {
        if (w <= 0 || h <= 0) return;
        float pad = 6 * dp;
        float barH = Math.max(50 * dp, h * 0.13f);
        float bw = (w - pad) / NB;
        for (int i = 0; i < NB; i++) buttons[i].set(pad + i * bw, pad, pad + (i + 1) * bw - pad, barH);

        // settings tiles: 3 x 2
        float pw = Math.min(w * 0.8f, 640 * dp), ph = Math.min(h * 0.62f, 300 * dp);
        float px = (w - pw) / 2, py = (h - ph) / 2 + barH * 0.3f;
        float tw = pw / 3, th = ph / 2;
        for (int i = 0; i < NS; i++) {
            int c = i % 3, rw = i / 3;
            tiles[i].set(px + c * tw + pad, py + rw * th + pad, px + (c + 1) * tw - pad, py + (rw + 1) * th - pad);
        }

        // logical layout: keys on the left, wheel on the right
        float top = barH + pad * 1.5f;
        float bodyH = h - pad - top;
        float wheelW = Math.min(w * 0.36f, bodyH * 1.05f);
        float kbRight = w - wheelW - pad;
        keyRegion.set(pad, top, kbRight, h - pad);
        wheelArea.set(kbRight + pad, top, w - pad, h - pad);
        // looper strip on top of the wheel area
        float loopH = Math.max(46 * dp, h * 0.11f);
        loopBar.set(wheelArea.left, wheelArea.top, wheelArea.right, wheelArea.top + loopH);
        float lbw = loopBar.width() / 4;
        for (int i = 0; i < 4; i++)
            loopButtons[i].set(loopBar.left + i * lbw + pad / 2, loopBar.top, loopBar.left + (i + 1) * lbw - pad / 2,
                    loopBar.bottom - 7 * dp);
        wheelArea.top = loopBar.bottom + pad;
        wheelR = Math.min(wheelArea.width(), wheelArea.height()) * 0.43f;
        // sit the wheel low, where a right thumb rests
        wheelCx = wheelArea.centerX();
        wheelCy = Math.min(wheelArea.bottom - wheelR * 1.12f, wheelArea.centerY() + wheelR * 0.1f);
        wheelCy = Math.max(wheelCy, wheelArea.top + wheelR * 1.12f);

        keys.clear();
        stringArea.setEmpty();
        switch (layoutIdx) {
            case LAYOUT_THUMB: layoutThumb(); break;
            case LAYOUT_GRID: layoutGrid(); break;
            default: layoutRows(layoutIdx == LAYOUT_PIANO); break;
        }

        layoutSoundPanel(pad, barH);

        // mirror to screen space
        mirrorRect(loopBar);
        for (RectF r : loopButtons) mirrorRect(r);
        mirrorRect(keyRegion);
        mirrorRect(wheelArea);
        mirrorRect(stringArea);
        wheelCx = sx(wheelCx);
        Matrix m = null;
        if (swapHands) {
            m = new Matrix();
            m.setScale(-1, 1, w / 2f, 0);
        }
        for (Key k : keys) {
            if (k.kind == K_ARC) {
                if (m != null) k.path.transform(m);
            } else {
                mirrorRect(k.rect);
            }
            k.lx = sx(k.lx);
        }
        pivotX = sx(pivotX);
        boxShader = null;
        wheelShader = null;
    }

    private void layoutSoundPanel(float pad, float barH) {
        soundPanel.set(w * 0.025f, h * 0.05f, w * 0.975f, h * 0.95f);
        RectF p = soundPanel;
        float titleH = Math.max(26 * dp, p.height() * 0.08f);
        float split = p.left + p.width() * 0.5f;
        // left: voices (4 x 3, last cell = Done), then SPACE
        float spaceH = Math.max(44 * dp, p.height() * 0.15f);
        voiceTitle.set(p.left + pad * 2, p.top + pad, split - pad, p.top + pad + titleH);
        float gTop = voiceTitle.bottom, gBottom = p.bottom - spaceH - titleH - pad * 2;
        float cw = (split - pad - (p.left + pad * 2)) / 4, rh = (gBottom - gTop) / 3;
        for (int i = 0; i < 12; i++) {
            int c = i % 4, r = i / 4;
            float l = p.left + pad * 2 + c * cw, t = gTop + r * rh;
            voiceTiles[i].set(l + pad / 2, t + pad / 2, l + cw - pad / 2, t + rh - pad / 2);
        }
        spaceTitle.set(voiceTitle.left, gBottom + pad, split - pad, gBottom + pad + titleH);
        float sw = (split - pad - voiceTitle.left) / 5;
        for (int i = 0; i < 5; i++)
            spaceChips[i].set(voiceTitle.left + i * sw + pad / 2, spaceTitle.bottom, voiceTitle.left + (i + 1) * sw - pad / 2,
                    p.bottom - pad * 2);
        // right: harmonic drawbars, then recipes
        harmTitle.set(split + pad * 2, p.top + pad, p.right - pad * 2, p.top + pad + titleH);
        float chipsH = spaceH;
        float bTop = harmTitle.bottom + titleH * 0.9f, bBottom = p.bottom - chipsH - titleH * 1.1f - pad * 2;
        float bw = (harmTitle.width()) / 8;
        for (int i = 0; i < 8; i++) {
            float cx = harmTitle.left + (i + 0.5f) * bw;
            drawbars[i].set(cx - bw * 0.3f, bTop, cx + bw * 0.3f, bBottom);
        }
        float rw = harmTitle.width() / 5;
        for (int i = 0; i < 5; i++)
            recipeChips[i].set(harmTitle.left + i * rw + pad / 2, p.bottom - chipsH - pad * 2,
                    harmTitle.left + (i + 1) * rw - pad / 2, p.bottom - pad * 2);
    }

    private float stringStripHeight(RectF region) {
        return Math.max(42 * dp, region.height() * 0.16f);
    }

    private void layoutRows(boolean piano) {
        float gap = 3 * dp;
        float strH = stringStripHeight(keyRegion);
        stringArea.set(keyRegion.left, keyRegion.bottom - strH, keyRegion.right, keyRegion.bottom);
        RectF area = new RectF(keyRegion.left, keyRegion.top, keyRegion.right, keyRegion.bottom - strH - gap * 2);
        int[] scale = Music.scaleNotes(root(), mode());
        float kw = area.width() / scale.length;
        if (piano) {
            for (int m = root(); m <= root() + 24; m++) {
                if (Music.degreeOf(m, root(), mode()) >= 0) continue;
                int below = 0;
                for (int i = 0; i < scale.length; i++) if (scale[i] < m) below = i;
                float cx = area.left + (below + 1) * kw, hw = kw * 0.34f;
                Key k = new Key();
                k.midi = m;
                k.kind = K_UPPER;
                k.rect.set(cx - hw, area.top, cx + hw, area.top + area.height() * 0.56f);
                k.lx = cx;
                k.ly = area.top + area.height() * 0.3f;
                k.size = Math.min(kw * 0.42f, 22 * dp);
                keys.add(k);
            }
        }
        for (int i = 0; i < scale.length; i++) {
            Key k = new Key();
            k.midi = scale[i];
            k.kind = K_COLUMN;
            k.rect.set(area.left + i * kw + gap / 2, area.top, area.left + (i + 1) * kw - gap / 2, area.bottom);
            k.lx = k.rect.centerX();
            k.ly = area.bottom - area.height() * 0.08f;
            k.size = Math.min(kw * 0.42f, 22 * dp);
            keys.add(k);
        }
    }

    private void layoutGrid() {
        float gap = 5 * dp;
        float strH = stringStripHeight(keyRegion);
        stringArea.set(keyRegion.left, keyRegion.bottom - strH, keyRegion.right, keyRegion.bottom);
        RectF area = new RectF(keyRegion.left, keyRegion.top, keyRegion.right, keyRegion.bottom - strH - gap);
        int[] scale = Music.scaleNotes(root(), mode());
        int cols = 5, rows = 3;
        float cw = area.width() / cols, rh = area.height() / rows;
        for (int i = 0; i < scale.length; i++) {
            int r = i / cols, c = i % cols;
            Key k = new Key();
            k.midi = scale[i];
            k.kind = K_PAD;
            float bottom = area.bottom - r * rh;
            k.rect.set(area.left + c * cw + gap / 2, bottom - rh + gap / 2, area.left + (c + 1) * cw - gap / 2,
                    bottom - gap / 2);
            k.lx = k.rect.centerX();
            k.ly = k.rect.centerY();
            k.size = Math.min(Math.min(cw, rh) * 0.34f, 26 * dp);
            keys.add(k);
        }
    }

    /** Three rings of keys fanned around the bottom (outer) corner, sized in millimetres for a thumb. */
    private void layoutThumb() {
        RectF a = keyRegion;
        float maxR = 92 * mm;
        float R = Math.min(Math.min(a.height() / 0.96f, a.width() / 0.96f), maxR);
        float off = 0.05f * R;
        pivotX = a.left - off;
        pivotY = a.bottom + off;
        float[] radii = {0.27f * R, 0.505f * R, 0.75f * R, R};
        int[] counts = {4, 5, 6};
        int[] scale = Music.scaleNotes(root(), mode());
        int n = 0;
        float gapR = 2.5f * dp;
        for (int ring = 0; ring < 3; ring++) {
            float r0 = radii[ring], r1 = radii[ring + 1];
            float amin = (float) Math.asin(Math.min(0.95f, off / r0)) + 0.03f;
            float amax = (float) (Math.PI / 2) - amin;
            int cnt = counts[ring];
            float span = (amax - amin) / cnt;
            for (int j = 0; j < cnt; j++, n++) {
                // serpentine: rings alternate direction so neighbouring notes stay neighbours
                int slot = (ring % 2 == 0) ? j : cnt - 1 - j;
                Key k = new Key();
                k.midi = scale[n];
                k.kind = K_ARC;
                k.r0 = r0;
                k.r1 = r1;
                k.a0 = amin + slot * span;
                k.a1 = k.a0 + span;
                // logical path (mirrored later if hands are swapped)
                float gapA = gapR / ((r0 + r1) / 2);
                float s0 = k.a0 + gapA / 2, s1 = k.a1 - gapA / 2;
                Path p = new Path();
                RectF outer = new RectF(pivotX - r1 + gapR / 2, pivotY - r1 + gapR / 2, pivotX + r1 - gapR / 2,
                        pivotY + r1 - gapR / 2);
                RectF inner = new RectF(pivotX - r0 - gapR / 2, pivotY - r0 - gapR / 2, pivotX + r0 + gapR / 2,
                        pivotY + r0 + gapR / 2);
                p.arcTo(outer, (float) -Math.toDegrees(s0), (float) -Math.toDegrees(s1 - s0), true);
                p.arcTo(inner, (float) -Math.toDegrees(s1), (float) Math.toDegrees(s1 - s0), false);
                p.close();
                k.path = p;
                float mid = (k.a0 + k.a1) / 2, rm = (r0 + r1) / 2;
                k.lx = pivotX + (float) Math.cos(mid) * rm;
                k.ly = pivotY - (float) Math.sin(mid) * rm;
                k.size = Math.min(Math.min((r1 - r0) * 0.34f, rm * span * 0.4f), 24 * dp);
                keys.add(k);
            }
        }
        // live string display in the free corner opposite the fan
        float left = a.left + R * 0.8f;
        if (a.right - left > 140 * dp) stringArea.set(left, a.top, a.right, a.top + Math.min(a.height() * 0.34f, 120 * dp));
    }

    // ================================================================== hit testing

    private int hitKey(float x, float y) {
        for (int i = 0; i < keys.size(); i++) {
            Key k = keys.get(i);
            switch (k.kind) {
                case K_UPPER:
                case K_PAD:
                    if (k.rect.contains(x, y)) return i;
                    break;
                case K_COLUMN:
                    if (x >= k.rect.left - 2 * dp && x <= k.rect.right + 2 * dp && y >= keyRegion.top - 10 * dp
                            && y <= keyRegion.bottom) return i;
                    break;
                case K_ARC: {
                    float dx = swapHands ? pivotX - x : x - pivotX, dy = pivotY - y;
                    float r = (float) Math.sqrt(dx * dx + dy * dy);
                    float ang = (float) Math.atan2(dy, dx);
                    if (r >= k.r0 && r < k.r1 && ang >= k.a0 && ang < k.a1) return i;
                    break;
                }
            }
        }
        return -1;
    }

    private int hitIndex(RectF[] rs, float x, float y) {
        for (int i = 0; i < rs.length; i++) if (rs[i].contains(x, y)) return i;
        return -1;
    }

    // ================================================================== melody

    private void updateMelody(boolean haptic) {
        int best = Integer.MIN_VALUE;
        for (int i = 0; i < MAXP; i++) {
            int r = role[i];
            if (r >= 0 && r < keys.size() && keys.get(r).midi > best) best = keys.get(r).midi;
        }
        // like a real gurdy: the key nearest the wheel (highest) wins; no key = open string
        int note = best == Integer.MIN_VALUE ? root() : best;
        if (note == currentMelody && chordIdx == currentChordMode) return;
        if (haptic && note != currentMelody && best != Integer.MIN_VALUE)
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        currentMelody = note;
        currentChordMode = chordIdx;
        int[] notes = Music.chord(note, root(), mode(), chordIdx);
        float[] hz = new float[notes.length];
        for (int i = 0; i < notes.length; i++) hz[i] = Music.hz(notes[i]);
        inst.setMelody(hz);
    }

    private boolean isPressed(int keyIndex) {
        for (int i = 0; i < MAXP; i++) if (role[i] == keyIndex) return true;
        return false;
    }

    // ================================================================== touch

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (showHelp) {
            if (action == MotionEvent.ACTION_UP) {
                showHelp = false;
                save();
            }
            return true;
        }
        if (showSound) {
            soundTouch(e);
            return true;
        }
        if (showSettings) {
            if (action == MotionEvent.ACTION_UP) {
                int t = hitIndex(tiles, e.getX(), e.getY());
                if (t >= 0) pressTile(t);
                else showSettings = false;
            }
            return true;
        }
        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                int idx = e.getActionIndex();
                pointerDown(e.getPointerId(idx), e.getX(idx), e.getY(idx), e.getEventTime());
                break;
            }
            case MotionEvent.ACTION_MOVE:
                for (int p = 0; p < e.getPointerCount(); p++) pointerMove(e, p);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP: {
                int idx = e.getActionIndex();
                pointerUp(e.getPointerId(idx), e.getX(idx), e.getY(idx));
                break;
            }
            case MotionEvent.ACTION_CANCEL:
                releaseAll();
                break;
        }
        return true;
    }

    private void soundTouch(MotionEvent e) {
        int action = e.getActionMasked();
        int idx = e.getActionIndex();
        int id = e.getPointerId(idx);
        float x = e.getX(idx), y = e.getY(idx);
        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                int k = hitDrawbar(x, y);
                if (k >= 0 && drawbarPointer < 0) {
                    drawbarPointer = id;
                    drawbarIdx = k;
                    setDrawbar(k, y);
                }
                break;
            }
            case MotionEvent.ACTION_MOVE:
                if (drawbarPointer >= 0) {
                    int pi = e.findPointerIndex(drawbarPointer);
                    if (pi >= 0) setDrawbar(drawbarIdx, e.getY(pi));
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                if (id == drawbarPointer) {
                    drawbarPointer = -1;
                    save();
                    break;
                }
                int v = hitIndex(voiceTiles, x, y);
                if (v == 11) {
                    showSound = false;
                } else if (v >= 0) {
                    soundIdx = v;
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                } else if ((v = hitIndex(recipeChips, x, y)) >= 0) {
                    System.arraycopy(RECIPES[v], 0, harm, 0, harm.length);
                } else if ((v = hitIndex(spaceChips, x, y)) >= 0) {
                    spaceIdx = v;
                } else if (!soundPanel.contains(x, y)) {
                    showSound = false;
                } else {
                    break;
                }
                applySettings();
                save();
                break;
            case MotionEvent.ACTION_CANCEL:
                drawbarPointer = -1;
                break;
        }
    }

    /** Drawbars are easy to grab: anywhere in their column, a little above and below. */
    private int hitDrawbar(float x, float y) {
        for (int i = 0; i < drawbars.length; i++) {
            RectF r = drawbars[i];
            float half = r.width() * 0.8f;
            if (x >= r.centerX() - half && x <= r.centerX() + half && y >= r.top - 20 * dp && y <= r.bottom + 20 * dp)
                return i;
        }
        return -1;
    }

    private void setDrawbar(int k, float y) {
        RectF r = drawbars[k];
        float v = (r.bottom - y) / r.height();
        v = v < 0.03f ? 0f : Math.min(1f, v);
        if (v != harm[k]) {
            harm[k] = v;
            inst.setHarmonics(harm);
        }
    }

    /** Looper buttons act on press, not release, so a loop closes exactly on the beat. */
    private void pressLoop(int b) {
        int st = (int) state[4];
        switch (b) {
            case 0: inst.loop(Instrument.LOOP_TAP); break;
            case 1: inst.loop(Instrument.LOOP_PLAY_STOP); break;
            case 2: inst.loop(Instrument.LOOP_UNDO); break;
            case 3:
                if (st == Instrument.LOOP_EMPTY) break;
                long now = System.nanoTime();
                if (now < clearArmedUntil) {
                    inst.loop(Instrument.LOOP_CLEAR);
                    clearArmedUntil = 0;
                } else {
                    clearArmedUntil = now + 2_500_000_000L;  // tap again to confirm
                }
                break;
        }
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
    }

    private void pointerDown(int id, float x, float y, long t) {
        if (id >= MAXP) return;
        if (hitIndex(buttons, x, y) >= 0) {
            role[id] = R_BUTTON;
            return;
        }
        int lb = hitIndex(loopButtons, x, y);
        if (lb >= 0) {
            role[id] = R_IGNORE;
            pressLoop(lb);
            return;
        }
        if (wheelArea.contains(x, y)) {
            if (crankMode == Instrument.CRANK_AUTO) {
                // tap the wheel = a "coup": a quick burst of speed that makes the dog buzz
                inst.coup(System.nanoTime() + 130_000_000L);
                role[id] = R_IGNORE;
                return;
            }
            if (wheelPointer < 0) {
                wheelPointer = id;
                role[id] = R_WHEEL;
                lastAngle = (float) Math.atan2(y - wheelCy, x - wheelCx);
                lastTime = t;
                accAngle = 0;
                accTime = 0;
                fingerSpeed = 0;
                lastMoveNanos = System.nanoTime();
                inst.setCrank(true, 0, lastMoveNanos);
            } else {
                role[id] = R_IGNORE;
            }
            return;
        }
        int k = hitKey(x, y);
        role[id] = k >= 0 ? k : R_NONE;
        if (k >= 0) updateMelody(true);
    }

    private void pointerMove(MotionEvent e, int p) {
        int id = e.getPointerId(p);
        if (id >= MAXP) return;
        int r = role[id];
        if (r == R_WHEEL && id == wheelPointer) {
            int hs = e.getHistorySize();
            for (int hh = 0; hh <= hs; hh++) {
                float x = hh < hs ? e.getHistoricalX(p, hh) : e.getX(p);
                float y = hh < hs ? e.getHistoricalY(p, hh) : e.getY(p);
                long t = hh < hs ? e.getHistoricalEventTime(hh) : e.getEventTime();
                crankSample(x, y, t);
            }
        } else if (r >= 0 || r == R_NONE) {
            float x = e.getX(p), y = e.getY(p);
            int k = hitKey(x, y);
            // sticky: a slide that drifts into a gap or past the edge of the key box keeps its note
            if (k < 0 && r >= 0 && keyRegion.contains(x, y)) k = r;
            if (k != r) {
                role[id] = k >= 0 ? k : R_NONE;
                updateMelody(true);
            }
        }
    }

    private void crankSample(float x, float y, long t) {
        float dx = x - wheelCx, dy = y - wheelCy;
        float dist = (float) Math.sqrt(dx * dx + dy * dy);
        float a = (float) Math.atan2(dy, dx);
        if (dist < wheelR * 0.12f) { // too close to the axle to read an angle
            lastAngle = a;
            lastTime = t;
            return;
        }
        float d = a - lastAngle;
        while (d > Math.PI) d -= 2 * Math.PI;
        while (d < -Math.PI) d += 2 * Math.PI;
        accAngle += Math.abs(d);
        accTime += t - lastTime;
        lastAngle = a;
        lastTime = t;
        if (Math.abs(d) > 0.0005f) lastMoveNanos = System.nanoTime();
        if (accTime >= 10) {
            float rev = (float) (accAngle / (2 * Math.PI));
            float speed = Math.min(rev / (accTime / 1000f), 6f);
            fingerSpeed = fingerSpeed * 0.45f + speed * 0.55f;
            accAngle = 0;
            accTime = 0;
        }
        inst.setCrank(true, fingerSpeed, lastMoveNanos);
    }

    private void pointerUp(int id, float x, float y) {
        if (id >= MAXP) return;
        int r = role[id];
        role[id] = R_NONE;
        if (r == R_BUTTON) {
            int b = hitIndex(buttons, x, y);
            if (b >= 0) pressButton(b);
        } else if (r == R_WHEEL && id == wheelPointer) {
            wheelPointer = -1;
            inst.setCrank(false, fingerSpeed, lastMoveNanos);
        } else if (r >= 0) {
            updateMelody(false);
        }
    }

    private void releaseAll() {
        for (int i = 0; i < MAXP; i++) role[i] = R_NONE;
        wheelPointer = -1;
        inst.setCrank(false, 0, 0);
        updateMelody(false);
    }

    private void pressButton(int b) {
        switch (b) {
            case B_KEY: keyIdx = (keyIdx + 1) % Music.KEY_NAMES.length; break;
            case B_MODE: modeIdx = (modeIdx + 1) % Music.MODE_NAMES.length; break;
            case B_LAYOUT: layoutIdx = (layoutIdx + 1) % LAYOUT_NAMES.length; break;
            case B_CHORD: chordIdx = (chordIdx + 1) % Music.CHORD_NAMES.length; break;
            case B_DOG: dogIdx = (dogIdx + 1) % DOG_NAMES.length; break;
            case B_CRANK: crankMode = (crankMode + 1) % CRANK_NAMES.length; break;
            case B_SOUND: showSound = true; break;
            case B_MORE: showSettings = true; break;
        }
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        applySettings();
        save();
    }

    private void pressTile(int t) {
        switch (t) {
            case S_SLIDE: glide = !glide; break;
            case S_DRONE: droneOn = !droneOn; break;
            case S_MOUCHE: moucheOn = !moucheOn; break;
            case S_TROMP: trompOn = !trompOn; break;
            case S_HANDS: swapHands = !swapHands; break;
            case S_HELP: showSettings = false; showHelp = true; break;
        }
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        applySettings();
        save();
    }

    private String buttonValue(int b) {
        switch (b) {
            case B_KEY: return Music.KEY_NAMES[keyIdx];
            case B_MODE: return Music.MODE_NAMES[modeIdx];
            case B_LAYOUT: return LAYOUT_NAMES[layoutIdx];
            case B_CHORD: return Music.CHORD_NAMES[chordIdx];
            case B_DOG: return SOUND_BUZZES[soundIdx] ? DOG_NAMES[dogIdx] : "—";
            case B_CRANK: return CRANK_NAMES[crankMode];
            case B_SOUND: return SOUND_NAMES[soundIdx];
            default: return "";
        }
    }

    private String tileValue(int t) {
        switch (t) {
            case S_SLIDE: return glide ? "Smooth" : "Steps";
            case S_DRONE: return droneOn ? "On" : "Off";
            case S_MOUCHE: return moucheOn ? "On" : "Off";
            case S_TROMP: return trompOn ? "On" : "Off";
            case S_HANDS: return swapHands ? "Left" : "Right";
            default: return "?";
        }
    }

    private boolean tileLit(int t) {
        switch (t) {
            case S_SLIDE: return glide;
            case S_DRONE: return droneOn;
            case S_MOUCHE: return moucheOn;
            case S_TROMP: return trompOn;
            case S_HANDS: return swapHands;
            default: return false;
        }
    }

    // ================================================================== drawing

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(BG);
        float t = (System.nanoTime() - startNanos) / 1e9f;
        inst.readState(state);
        float speed = state[0], angle = state[1], level = state[2], buzz = state[3];
        if (!SOUND_BUZZES[soundIdx]) buzz = 0; // this voice has no buzzing bridge

        drawButtons(c);
        drawKeys(c);
        if (!stringArea.isEmpty()) drawStrings(c, t, level, buzz);
        drawWheel(c, speed, angle, buzz);
        drawLooper(c);
        if (showSettings) drawSettings(c);
        if (showSound) drawSoundPanel(c);
        if (showHelp) drawHelp(c);

        if (running) postInvalidateOnAnimation();
    }

    private void drawPanelButton(Canvas c, RectF r, boolean lit, String caption, String value) {
        fill.setShader(null);
        fill.setColor(lit ? 0xFF4A3015 : 0xFF241811);
        c.drawRoundRect(r, 10 * dp, 10 * dp, fill);
        stroke.setStrokeWidth(1.5f * dp);
        stroke.setColor(lit ? AMBER : WOOD_DARK);
        c.drawRoundRect(r, 10 * dp, 10 * dp, stroke);
        text.setColor(MUTED);
        text.setTextSize(Math.min(r.height() * 0.22f, r.width() * 0.11f));
        fitText(caption, r.width() * 0.92f);
        c.drawText(caption, r.centerX(), r.top + r.height() * 0.36f, text);
        text.setColor(lit ? AMBER : CREAM);
        text.setTextSize(Math.min(r.height() * 0.36f, r.width() * 0.2f));
        fitText(value, r.width() * 0.92f);
        c.drawText(value, r.centerX(), r.top + r.height() * 0.78f, text);
    }

    private void fitText(String s, float maxW) {
        float tw = text.measureText(s);
        if (tw > maxW) text.setTextSize(text.getTextSize() * maxW / tw);
    }

    private void drawButtons(Canvas c) {
        for (int i = 0; i < NB; i++) {
            RectF r = buttons[i];
            if (i == B_MORE) {
                drawPanelButton(c, r, showSettings, "MORE", "☰");
                continue;
            }
            boolean lit = (i == B_CHORD && chordIdx != 0) || (i == B_CRANK && crankMode != Instrument.CRANK_HAND)
                    || (i == B_SOUND && soundIdx != 0);
            drawPanelButton(c, r, lit, B_CAPTIONS[i], buttonValue(i));
        }
    }

    private void drawKeys(Canvas c) {
        int root = root();
        int[] mode = mode();
        if (layoutIdx != LAYOUT_THUMB) {
            if (boxShader == null)
                boxShader = new LinearGradient(0, keyRegion.top, 0, keyRegion.bottom, WOOD_DARK, 0xFF3A2210,
                        Shader.TileMode.CLAMP);
            fill.setShader(boxShader);
            tmp.set(keyRegion.left - 3 * dp, keyRegion.top - 3 * dp, keyRegion.right + 3 * dp, keyRegion.bottom + 3 * dp);
            c.drawRoundRect(tmp, 12 * dp, 12 * dp, fill);
            fill.setShader(null);
        } else {
            // a faint thumb-reach guide behind the fan
            fill.setShader(null);
            fill.setColor(0xFF22160D);
            float R = keys.isEmpty() ? 0 : keys.get(keys.size() - 1).r1;
            c.drawCircle(pivotX, pivotY, R + 6 * dp, fill);
        }
        int[] chord = chordIdx != 0 && currentMelody != Integer.MIN_VALUE
                ? Music.chord(currentMelody, root, mode, chordIdx) : null;

        // raised (Piano) keys come first in the list so they win hit tests, but must be drawn last
        for (int pass = 0; pass < 2; pass++)
        for (int i = 0; i < keys.size(); i++) {
            Key k = keys.get(i);
            if ((k.kind == K_UPPER) != (pass == 1)) continue;
            boolean pressed = isPressed(i);
            boolean sounding = k.midi == currentMelody;
            boolean isRoot = Music.mod(k.midi - root, 12) == 0;
            boolean upper = k.kind == K_UPPER;
            int base = upper ? 0xFF120E0C : (isRoot ? 0xFF3B2A1E : EBONY);
            fill.setColor(pressed ? AMBER : (sounding ? 0xFF6B4A22 : base));
            stroke.setStrokeWidth(1.2f * dp);
            stroke.setColor(pressed ? 0xFFFFE0A0 : (isRoot ? WOOD : 0xFF0A0706));
            if (k.kind == K_ARC) {
                c.drawPath(k.path, fill);
                c.drawPath(k.path, stroke);
            } else {
                c.drawRoundRect(k.rect, 8 * dp, 8 * dp, fill);
                if (!pressed) {
                    fill.setColor(upper ? 0xFF2A2320 : EBONY_LIGHT);
                    tmp.set(k.rect.left + 3 * dp, k.rect.top + 3 * dp, k.rect.right - 3 * dp, k.rect.top + 9 * dp);
                    c.drawRoundRect(tmp, 4 * dp, 4 * dp, fill);
                }
                c.drawRoundRect(k.rect, 8 * dp, 8 * dp, stroke);
            }

            // label: note name, scale degree above it
            float ts = k.size;
            text.setTextSize(ts);
            text.setColor(pressed ? 0xFF2A1A08 : (isRoot ? AMBER : CREAM));
            float nameY = k.kind == K_COLUMN || upper ? k.ly : k.ly + ts * 0.62f;
            c.drawText(Music.name(k.midi), k.lx, nameY, text);
            if (!upper) {
                int deg = Music.degreeOf(k.midi, root, mode);
                text.setTextSize(ts * 0.6f);
                text.setColor(pressed ? 0xFF5A3A10 : MUTED);
                c.drawText(String.valueOf(deg + 1), k.lx, nameY - ts * 1.1f, text);
            }

            // harmony markers: which notes the chord voices are playing
            if (chord != null) {
                for (int v = 1; v < chord.length; v++) {
                    if (chord[v] != k.midi) continue;
                    fill.setColor(0xCCE8553A);
                    float my = k.kind == K_COLUMN ? k.rect.top + k.rect.height() * 0.2f
                            : (upper ? k.rect.top + k.rect.height() * 0.62f : nameY + ts * 0.55f);
                    c.drawCircle(k.lx, my, 5 * dp, fill);
                }
            }
        }
    }

    private void drawStrings(Canvas c, float t, float level, float buzz) {
        RectF a = stringArea;
        fill.setShader(null);
        fill.setColor(0xFF1E140C);
        c.drawRoundRect(a, 10 * dp, 10 * dp, fill);
        String[] names = {"melody", "bourdon", "mouche", "trompette"};
        boolean[] on = {true, droneOn, moucheOn, trompOn};
        float rowH = a.height() / 4f;
        float labelW = 72 * dp;
        text.setTextAlign(Paint.Align.LEFT);
        for (int s = 0; s < 4; s++) {
            float y = a.top + rowH * (s + 0.5f);
            text.setTextSize(Math.min(rowH * 0.62f, 13 * dp));
            text.setColor(on[s] ? CREAM : 0xFF5A4A3A);
            String label = names[s];
            if (s == 0 && currentMelody != Integer.MIN_VALUE) label = Music.name(currentMelody) + " melody";
            c.drawText(label, a.left + 8 * dp, y + text.getTextSize() * 0.35f, text);
            float x0 = a.left + labelW + 10 * dp, x1 = a.right - 8 * dp;
            float amp = on[s] ? level * rowH * 0.32f : 0f;
            boolean buzzing = s == 3 && buzz > 0.05f && on[3];
            stroke.setStrokeWidth((s == 1 ? 2.6f : s == 3 ? 2.0f : 1.6f) * dp);
            stroke.setColor(buzzing ? RED : (on[s] ? 0xFFD9C19A : 0xFF4A3B2E));
            path.reset();
            int steps = 48;
            float freq = 2f + s;
            for (int k = 0; k <= steps; k++) {
                float u = (float) k / steps;
                float env = (float) Math.sin(Math.PI * u);
                float wob = (float) Math.sin(t * (40 + s * 9) + u * Math.PI * freq);
                if (buzzing) wob += (((k * 7 + (int) (t * 60)) % 3) - 1) * 0.9f * buzz;
                float xx = x0 + (x1 - x0) * u, yy = y + env * amp * wob;
                if (k == 0) path.moveTo(xx, yy);
                else path.lineTo(xx, yy);
            }
            c.drawPath(path, stroke);
        }
        text.setTextAlign(Paint.Align.CENTER);
    }

    private void drawWheel(Canvas c, float speed, float ang, float buzz) {
        float cx = wheelCx, cy = wheelCy, R = wheelR;

        // speed meter arc around the wheel
        float meterR = R * 1.1f;
        tmp.set(cx - meterR, cy - meterR, cx + meterR, cy + meterR);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeWidth(7 * dp);
        stroke.setColor(0xFF2A1D14);
        c.drawArc(tmp, 135, 270, false, stroke);
        float maxS = 2.4f;
        float sweep = Math.min(speed / maxS, 1f) * 270f;
        boolean buzzing = buzz > 0.05f && trompOn;
        stroke.setColor(buzzing ? RED : AMBER);
        if (sweep > 0.5f) c.drawArc(tmp, 135, sweep, false, stroke);
        if (trompOn && SOUND_BUZZES[soundIdx]) { // buzz threshold tick
            double rad = Math.toRadians(135 + Math.min(DOG_THRESH[dogIdx] / maxS, 1f) * 270f);
            stroke.setStrokeWidth(3 * dp);
            stroke.setColor(RED);
            c.drawLine(cx + (float) Math.cos(rad) * (meterR - 9 * dp), cy + (float) Math.sin(rad) * (meterR - 9 * dp),
                    cx + (float) Math.cos(rad) * (meterR + 9 * dp), cy + (float) Math.sin(rad) * (meterR + 9 * dp), stroke);
        }
        stroke.setStrokeCap(Paint.Cap.BUTT);

        // wheel disc
        if (wheelShader == null)
            wheelShader = new RadialGradient(cx - R * 0.3f, cy - R * 0.3f, R * 1.4f, WOOD_LIGHT, WOOD_DARK,
                    Shader.TileMode.CLAMP);
        fill.setShader(wheelShader);
        c.drawCircle(cx, cy, R, fill);
        fill.setShader(null);
        stroke.setStrokeWidth(4 * dp);
        stroke.setColor(0xFF2A170A);
        c.drawCircle(cx, cy, R, stroke);
        stroke.setStrokeWidth(1.5f * dp);
        stroke.setColor(0x55FFE0B0);
        c.drawCircle(cx, cy, R * 0.93f, stroke);

        stroke.setStrokeWidth(5 * dp); // rotating spokes
        stroke.setColor(0xAA3A2210);
        for (int i = 0; i < 6; i++) {
            double a = ang + i * Math.PI / 3;
            c.drawLine(cx + (float) Math.cos(a) * R * 0.16f, cy + (float) Math.sin(a) * R * 0.16f,
                    cx + (float) Math.cos(a) * R * 0.86f, cy + (float) Math.sin(a) * R * 0.86f, stroke);
        }
        fill.setColor(0xFF2A1A0E); // hub
        c.drawCircle(cx, cy, R * 0.16f, fill);
        fill.setColor(0xFF9A9088);
        c.drawCircle(cx, cy, R * 0.06f, fill);

        // crank handle
        float hx = cx + (float) Math.cos(ang) * R * 0.72f, hy = cy + (float) Math.sin(ang) * R * 0.72f;
        stroke.setStrokeWidth(7 * dp);
        stroke.setColor(0xFF6F6760);
        c.drawLine(cx, cy, hx, hy, stroke);
        fill.setColor(0xFF3A2010);
        c.drawCircle(hx, hy, R * 0.12f, fill);
        fill.setColor(0xFF6A3E1C);
        c.drawCircle(hx - R * 0.03f, hy - R * 0.03f, R * 0.07f, fill);

        text.setColor(buzzing ? RED : CREAM);
        text.setTextSize(Math.min(18 * dp, R * 0.16f));
        String status = buzzing ? "BZZZ!" : (speed < 0.12f
                ? (crankMode == Instrument.CRANK_AUTO ? "tap: buzz" : crankMode == Instrument.CRANK_FLYWHEEL
                ? "flick me" : "spin me") : "");
        if (status.length() > 0) {
            float sy = cy - R * 0.32f, tw = text.measureText(status) / 2 + 10 * dp, th = text.getTextSize();
            tmp.set(cx - tw, sy - th * 1.05f, cx + tw, sy + th * 0.4f);
            fill.setColor(0xCC140D08);
            c.drawRoundRect(tmp, th * 0.5f, th * 0.5f, fill);
            c.drawText(status, cx, sy, text);
        }
        text.setColor(MUTED);
        text.setTextSize(Math.min(12 * dp, R * 0.11f));
        c.drawText(String.format(Locale.US, "%.1f turns/s", speed), cx, Math.min(cy + meterR + 16 * dp, h - 4 * dp), text);
    }

    private static final String[] LOOP_MAIN = {"Record", "Close loop", "Add layer", "Stop layer", "Add layer"};
    private static final int GREEN = 0xFF6FCF6B;

    private void drawLooper(Canvas c) {
        int st = (int) state[4];
        float pos = state[5], secs = state[6];
        int layers = (int) state[7];
        boolean has = st != Instrument.LOOP_EMPTY;
        int mainColor = st == Instrument.LOOP_RECORDING ? RED : st == Instrument.LOOP_OVERDUBBING ? AMBER
                : st == Instrument.LOOP_PLAYING ? GREEN : 0;
        drawLoopButton(c, loopButtons[0], "LOOP", LOOP_MAIN[Math.max(0, Math.min(4, st))], mainColor, true);
        drawLoopButton(c, loopButtons[1], "PLAYBACK", st == Instrument.LOOP_STOPPED || !has ? "Play" : "Stop", 0,
                has && st != Instrument.LOOP_RECORDING);
        drawLoopButton(c, loopButtons[2], "LAYER", "Undo", 0, has);
        boolean armed = System.nanoTime() < clearArmedUntil;
        drawLoopButton(c, loopButtons[3], "LOOP", armed ? "Sure?" : "Clear", armed ? RED : 0, has);

        // progress strip: where the loop is, how long, how many layers
        float y = loopBar.bottom - 3 * dp;
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeWidth(4 * dp);
        stroke.setColor(0xFF2A1D14);
        c.drawLine(loopBar.left + 4 * dp, y, loopBar.right - 4 * dp, y, stroke);
        if (has) {
            stroke.setColor(mainColor != 0 ? mainColor : MUTED);
            float x1 = loopBar.left + 4 * dp + (loopBar.width() - 8 * dp) * Math.max(0f, Math.min(1f, pos));
            c.drawLine(loopBar.left + 4 * dp, y, Math.max(x1, loopBar.left + 5 * dp), y, stroke);
            text.setTextSize(Math.min(11 * dp, loopBar.height() * 0.22f));
            text.setColor(MUTED);
            String info = st == Instrument.LOOP_RECORDING ? String.format(Locale.US, "recording %.1f s", secs)
                    : String.format(Locale.US, "%.1f s · %d layer%s", secs, layers, layers == 1 ? "" : "s");
            // in the free top corner of the wheel area, clear of the speed ring
            boolean leftCorner = !swapHands;
            text.setTextAlign(leftCorner ? Paint.Align.LEFT : Paint.Align.RIGHT);
            c.drawText(info, leftCorner ? wheelArea.left + 4 * dp : wheelArea.right - 4 * dp,
                    wheelArea.top + text.getTextSize() * 1.3f, text);
            text.setTextAlign(Paint.Align.CENTER);
        }
        stroke.setStrokeCap(Paint.Cap.BUTT);
    }

    private void drawLoopButton(Canvas c, RectF r, String caption, String value, int color, boolean enabled) {
        fill.setShader(null);
        fill.setColor(color != 0 ? (color & 0x00FFFFFF) | 0x55000000 : 0xFF241811);
        c.drawRoundRect(r, 9 * dp, 9 * dp, fill);
        stroke.setStrokeWidth(1.5f * dp);
        stroke.setColor(color != 0 ? color : WOOD_DARK);
        c.drawRoundRect(r, 9 * dp, 9 * dp, stroke);
        text.setColor(MUTED);
        text.setTextSize(Math.min(r.height() * 0.24f, r.width() * 0.13f));
        fitText(caption, r.width() * 0.9f);
        c.drawText(caption, r.centerX(), r.top + r.height() * 0.37f, text);
        text.setColor(!enabled ? 0xFF5A4A3A : color != 0 ? color : CREAM);
        text.setTextSize(Math.min(r.height() * 0.36f, r.width() * 0.2f));
        fitText(value, r.width() * 0.9f);
        c.drawText(value, r.centerX(), r.top + r.height() * 0.8f, text);
    }

    private void drawSoundPanel(Canvas c) {
        fill.setShader(null);
        fill.setColor(0xE80C0805);
        c.drawRect(0, 0, w, h, fill);
        fill.setColor(0xFF1E140C);
        c.drawRoundRect(soundPanel, 16 * dp, 16 * dp, fill);
        stroke.setStrokeWidth(2 * dp);
        stroke.setColor(WOOD_DARK);
        c.drawRoundRect(soundPanel, 16 * dp, 16 * dp, stroke);

        drawTitle(c, voiceTitle, "VOICE");
        for (int i = 0; i < 12; i++) {
            boolean done = i == 11;
            String cap = done ? "" : (SOUND_BUZZES[i] ? "buzz" : "");
            drawPanelButton(c, voiceTiles[i], !done && i == soundIdx, cap, done ? "Done ✓" : SOUND_NAMES[i]);
        }
        drawTitle(c, spaceTitle, "SPACE (room around the sound)");
        for (int i = 0; i < 5; i++) drawPanelButton(c, spaceChips[i], i == spaceIdx, "", SPACE_NAMES[i]);

        drawTitle(c, harmTitle, "HARMONICS added to the melody (drag the bars)");
        for (int i = 0; i < 8; i++) {
            RectF r = drawbars[i];
            fill.setColor(0xFF120C08);
            c.drawRoundRect(r, r.width() / 2, r.width() / 2, fill);
            stroke.setStrokeWidth(1.2f * dp);
            stroke.setColor(WOOD_DARK);
            c.drawRoundRect(r, r.width() / 2, r.width() / 2, stroke);
            if (harm[i] > 0) {
                tmp.set(r.left, r.bottom - Math.max(r.width(), r.height() * harm[i]), r.right, r.bottom);
                fill.setColor(i == 0 ? WOOD_LIGHT : AMBER);
                c.drawRoundRect(tmp, r.width() / 2, r.width() / 2, fill);
            }
            text.setColor(harm[i] > 0 ? AMBER : CREAM);
            text.setTextSize(Math.min(18 * dp, r.width() * 0.9f));
            c.drawText(HARM_LABELS[i], r.centerX(), r.top - 8 * dp, text);
            text.setColor(MUTED);
            text.setTextSize(Math.min(11 * dp, r.width() * 0.55f));
            fitText(HARM_NAMES[i], r.width() * 1.6f);
            c.drawText(HARM_NAMES[i], r.centerX(), r.bottom + text.getTextSize() * 1.3f, text);
        }
        for (int i = 0; i < 5; i++) {
            boolean match = true;
            for (int k = 0; k < 8; k++) if (Math.abs(RECIPES[i][k] - harm[k]) > 0.01f) match = false;
            drawPanelButton(c, recipeChips[i], match, "", RECIPE_NAMES[i]);
        }
    }

    private void drawTitle(Canvas c, RectF r, String t) {
        text.setTextAlign(Paint.Align.LEFT);
        text.setColor(AMBER);
        text.setTextSize(Math.min(15 * dp, r.height() * 0.6f));
        fitText(t, r.width());
        c.drawText(t, r.left, r.bottom - r.height() * 0.28f, text);
        text.setTextAlign(Paint.Align.CENTER);
    }

    private void drawSettings(Canvas c) {
        fill.setShader(null);
        fill.setColor(0xDD0C0805);
        c.drawRect(0, 0, w, h, fill);
        text.setColor(MUTED);
        text.setTextSize(13 * dp);
        c.drawText("tap outside to close", w / 2f, tiles[NS - 1].bottom + 22 * dp, text);
        for (int i = 0; i < NS; i++) drawPanelButton(c, tiles[i], tileLit(i), S_CAPTIONS[i], tileValue(i));
    }

    private void drawHelp(Canvas c) {
        fill.setShader(null);
        fill.setColor(0xEE0C0805);
        c.drawRect(0, 0, w, h, fill);
        float pw = Math.min(w * 0.9f, 760 * dp);
        tmp.set((w - pw) / 2, h * 0.04f, (w + pw) / 2, h * 0.96f);
        fill.setColor(0xFF24180F);
        c.drawRoundRect(tmp, 16 * dp, 16 * dp, fill);
        stroke.setStrokeWidth(2 * dp);
        stroke.setColor(WOOD);
        c.drawRoundRect(tmp, 16 * dp, 16 * dp, stroke);

        String side = swapHands ? "LEFT" : "RIGHT", other = swapHands ? "RIGHT" : "LEFT";
        String[] lines = {
                "#Easy Gurdy: how to play",
                "Hold the phone sideways in both hands and play with your thumbs.",
                side + " THUMB: circle on the wheel. No spin = no sound; faster = louder.",
                "  CRANK: Hand (stops when you stop), Flywheel (flick it, it keeps going), Auto.",
                other + " THUMB: the fan of keys. Sweep along a curve for a scale run;",
                "  the next row out continues where the last one ended. Highest key wins.",
                "SLIDING CHORDS: set CHORDS to Duet/Triad/Fifths and slide along the keys.",
                "BUZZ: spin faster than the red tick (or tap the wheel in Auto) to buzz.",
                "SOUND: 11 voices, the room (SPACE), and HARMONICS: drag the bars to add overtones.",
                "LOOP (above the wheel): Record, then Close loop; Add layer to stack more on top.",
                "KEYBOARD: Thumb fan, Grid pads, Rows, or Piano (all 12 notes).",
                "MORE: drones on/off, smooth slides, crank on the left side.",
                "#Tap anywhere to start",
        };
        float ts = Math.min(19 * dp, tmp.height() / (lines.length * 1.75f));
        float y = tmp.top + ts * 2.1f;
        text.setTextAlign(Paint.Align.LEFT);
        for (String l : lines) {
            boolean head = l.startsWith("#");
            String s = head ? l.substring(1) : l;
            text.setTextSize(head ? ts * 1.25f : ts);
            text.setColor(head ? AMBER : CREAM);
            if (head) {
                text.setTextAlign(Paint.Align.CENTER);
                c.drawText(s, tmp.centerX(), y, text);
                text.setTextAlign(Paint.Align.LEFT);
            } else {
                fitText(s, tmp.width() - 40 * dp);
                c.drawText(s, tmp.left + 20 * dp, y, text);
            }
            y += ts * (head ? 1.9f : 1.55f);
        }
        text.setTextAlign(Paint.Align.CENTER);
    }
}
