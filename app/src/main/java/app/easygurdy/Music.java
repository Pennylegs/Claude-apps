package app.easygurdy;

/** Scales, keys and chord helpers. Pure Java (no Android dependencies). */
final class Music {
    private Music() {}

    static final String[] NOTE_NAMES = {"C", "C♯", "D", "E♭", "E", "F", "F♯", "G", "A♭", "A", "B♭", "B"};

    /** Selectable keys and the MIDI note of the open melody string for each. */
    static final String[] KEY_NAMES = {"G", "D", "A", "C", "F", "E"};
    static final int[] KEY_ROOTS = {67, 62, 69, 60, 65, 64};

    static final String[] MODE_NAMES = {"Major", "Minor", "Dorian", "Mixo"};
    static final int[][] MODES = {
            {0, 2, 4, 5, 7, 9, 11},
            {0, 2, 3, 5, 7, 8, 10},
            {0, 2, 3, 5, 7, 9, 10},
            {0, 2, 4, 5, 7, 9, 10},
    };

    /** Chord modes: the melody is always the top voice, harmony slides in parallel below it. */
    static final String[] CHORD_NAMES = {"Solo", "Duet", "Triad", "Fifths"};

    static float hz(float midi) {
        return (float) (440.0 * Math.pow(2.0, (midi - 69.0) / 12.0));
    }

    static int mod(int a, int m) {
        int r = a % m;
        return r < 0 ? r + m : r;
    }

    static int floorDiv(int a, int b) {
        int q = a / b;
        if ((a % b != 0) && ((a < 0) != (b < 0))) q--;
        return q;
    }

    static String name(int midi) {
        return NOTE_NAMES[mod(midi, 12)];
    }

    static int degreeOf(int midi, int root, int[] mode) {
        int pc = mod(midi - root, 12);
        for (int i = 0; i < mode.length; i++) if (mode[i] == pc) return i;
        return -1;
    }

    /** Move a note by a number of scale steps (diatonic). Non-scale notes use fixed intervals. */
    static int shift(int midi, int root, int[] mode, int steps) {
        int deg = degreeOf(midi, root, mode);
        if (deg < 0) {
            // chromatic note: major/minor third ~ 4 semitones, fifth = 7
            int semis = steps == -2 ? -4 : steps == -4 ? -7 : steps == 2 ? 4 : steps == 4 ? 7 : 0;
            return midi + semis;
        }
        int oct = floorDiv(midi - root, 12);
        int j = deg + steps;
        oct += floorDiv(j, 7);
        j = mod(j, 7);
        return root + oct * 12 + mode[j];
    }

    /** Notes to sound for a melody note in the given chord mode; index 0 is the melody. */
    static int[] chord(int midi, int root, int[] mode, int chordMode) {
        switch (chordMode) {
            case 1:
                return new int[]{midi, shift(midi, root, mode, -2)};
            case 2:
                return new int[]{midi, shift(midi, root, mode, -2), shift(midi, root, mode, -4)};
            case 3:
                return new int[]{midi, midi - 7};
            default:
                return new int[]{midi};
        }
    }

    /** All scale notes from the root up two octaves (inclusive): 15 keys. */
    static int[] scaleNotes(int root, int[] mode) {
        int[] out = new int[15];
        int n = 0;
        for (int m = root; m <= root + 24; m++) if (degreeOf(m, root, mode) >= 0) out[n++] = m;
        return out;
    }
}
