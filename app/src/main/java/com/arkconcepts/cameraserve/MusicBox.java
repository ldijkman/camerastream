package com.arkconcepts.cameraserve;

/**
 * 2.34: a small music box: old lullabies as notes only (about 100 bytes each), played as plucked steel teeth.
 * No sound files. The melodies are old and free (18th / 19th century, folk songs); the soft notes under them are our own.
 * Only sound below TOP Hz comes out, so the microphone can still hear a crying baby above the music (Above, used by Mic).
 * Plain Java without Android, so it can be tested on a PC.
 */
final class MusicBox {
    static final int RATE = 22050;
    private static final double TOP = 2200;

    /** name, milliseconds per unit, units between the soft notes, lowest note of the chords (MIDI number),
     *  melody = note + length ('A' = C4, one letter per half tone, '-' = silence; '0' + units),
     *  chords = 1, 4, 5 or 0 (none) + length */
    private static final String[][] SONGS = {
            // Johannes Brahms, 1868
            {"Brahms' Lullaby", "288", "2", "60",
                    "Q1Q1T3Q1Q2T4Q1T1Y2X3V1V2T2O1Q1R2O2O1Q1R4O1R1X1V1T2X2Y4M1M1Y4V1R1T4Q1M1R2T2V2T4M1M1Y4V1R1T4Q1M1R2Q2O2M6",
                    "0216161616565656164616461646165616"},
            // old Dutch / German cradle song
            {"Slaap kindje slaap", "417", "1", "60",
                    "Q2O1O1M3M1Q1Q1O1O1M3M1R1R1O1O1T1T1Q1Q1R1R1O1O1T1T1Q2Q2O1O1M3M1Q1Q1O1O1M4",
                    "12521412521454145414125214125214"},
            // French tune, 18th century
            {"Twinkle, twinkle, little star", "300", "2", "60",
                    "M2M2T2T2V2V2T4R2R2Q2Q2O2O2M4T2T2R2R2Q2Q2O4T2T2R2R2Q2Q2O4M2M2T2T2V2V2T4R2R2Q2Q2O2O2M4",
                    "18441444145414144414541444145418441444145414"},
            // old French song
            {"Fr\u00e8re Jacques (Vader Jacob)", "278", "2", "60",
                    "M2O2Q2M2M2O2Q2M2Q2R2T4Q2R2T4T1V1T1R1Q2M2T1V1T1R1Q2M2M2H2M4M2H2M4",
                    "181818181818145418"},
            // Franz Xaver Gruber, 1818
            {"Silent night", "242", "2", "55",
                    "O3Q1O2L6O3Q1O2L6V4V1S1S6T4T1O1O6Q4Q2T3S1Q2O3Q1O2L6Q4Q2T3S1Q2O3Q1O2L6V4V2Y3V1S2T6X4-2T2O2L2O3M1J2H6H4-2",
                    "1<1<5<1<4<1<4<1<5<1<16561<"},
            // Der Mond ist aufgegangen, J.A.P. Schulz, 1790
            {"The moon has risen", "412", "1", "60",
                    "M2O2M2R2Q2O4M2Q2Q2Q2V2T2R4Q2Q2Q2Q2R2Q2O4-2M2O2M2R2Q2O4M2Q2Q2Q2V2T2R4Q2Q2Q2Q2R2Q2O2O2M2-2",
                    "0252124212541412124212541412124212525252125212421254141212421254141212421252521212"},
            // Schlafe, mein Prinzchen, 18th century
            {"Sleep, my little prince", "217", "2", "60",
                    "Q2R2Q2O2M2O2M4-8M2R2R2R2T2V2T4-8O2N2O2O2N2O2Q4-8Q2O2Q2R2Q2R2T4-8V2U2V2V2U2V2Y4-8T2T2T2T2S2T2Y4-8R2T2R2Q2R2T2H4-8Q2R2Q2O2M2O2M6-6",
                    "16561<4<1<5<1<16561<4<4<1<1<56165<16561<"},
            // Sandm\u00e4nnchen, old German song
            {"The little sandman", "338", "1", "60",
                    "H2M3O1Q2O2M4L2M2O1Q1R2Q1O1M2O4-2H2M3O1Q2O2M4L2M2O1Q1R2Q1O1M2O4-2Q1R1T2Q2R2T2V3T1R2O1Q1R2R2Q2T2O6-2T3Q1O4Q3O1M1O1Q1R1T2M1O1Q2O2M4-4",
                    "02145414545414581454145454145814544454541458145418145418"},
            // old German cradle song
            {"Eia popeia", "283", "2", "60",
                    "T3V1T2Q2O2Q2M2L2M2H4-2T3V1T2Q2O2Q2M2L2M2H4-2M3L1M2O3M1O2T2T2T2O4R2Q3O1M1M1O4H2M4M2M6",
                    "16161656161616561656165616561616"},
            // 2.37: Dutch evening prayer song (text after Luise Hensel), old melody, credited to J.G. Witthauer (18th century)
            {"Ik ga slapen, ik ben moe", "395", "2", "60",
                    "M2M2Q2Q2O2O2M4Q2Q2T2T2R2R2Q4O2O2R2R2Q2Q2O4R2R2Q2O2M2L2M4",
                    "185414185414581454441252125214"}
    };
    private static final int[][] CHORD = {null, {0, 4, 7, 4}, null, null, {5, 9, 12, 9}, {-5, 2, 5, 2}};

    static int count() { return SONGS.length; }
    static String name(int i) { return SONGS[i][0]; }

    // one plucked tooth = two decaying sine waves, made with two multiplications per sample (old phones)
    private static final int VOICES = 28, WAVES = 2;
    private final float[] y1 = new float[VOICES * WAVES], y2 = new float[VOICES * WAVES], c1 = new float[VOICES * WAVES], c2 = new float[VOICES * WAVES];
    private final int[] age = new int[VOICES], life = new int[VOICES];
    private int next = 0;
    private static final int ATTACK = RATE * 6 / 1000;
    private static final float[] RISE = new float[ATTACK];
    static { for (int i = 0; i < ATTACK; i++) RISE[i] = (float) (0.5 - 0.5 * Math.cos(Math.PI * i / ATTACK)); }

    // a little room around it: three soft echoes
    private final float[] room = new float[RATE * 3 / 10];
    private int at = 0;
    private static final int E1 = RATE * 11 / 100, E2 = RATE * 17 / 100, E3 = RATE * 29 / 100;

    // the notes of this song: start (sample), MIDI number, loudness; sorted by start
    private final long[] start;
    private final int[] note;
    private final float[] loud;
    private int ev = 0;
    private long pos = 0;
    final long length;   // samples, with the last notes ringing out

    MusicBox(int song) {
        String[] s = SONGS[song];
        double unit = Integer.parseInt(s[1]) / 1000.0 * RATE;
        int step = Integer.parseInt(s[2]), base = Integer.parseInt(s[3]);
        int total = 0, n = 0;
        for (int i = 0; i < s[4].length(); i += 2) { total += s[4].charAt(i + 1) - '0'; if (s[4].charAt(i) != '-') n++; }
        for (int i = 0; i < s[5].length(); i += 2) if (s[5].charAt(i) != '0') n += (s[5].charAt(i + 1) - '0') / step;
        int[] when = new int[n], what = new int[n];
        float[] how = new float[n];
        int k = 0, u = 0;
        for (int i = 0; i < s[4].length(); i += 2) {
            if (s[4].charAt(i) != '-') { when[k] = u; what[k] = 60 + s[4].charAt(i) - 'A'; how[k++] = .62f; }
            u += s[4].charAt(i + 1) - '0';
        }
        u = 0;
        for (int i = 0; i < s[5].length(); i += 2) {
            int c = s[5].charAt(i) - '0', len = s[5].charAt(i + 1) - '0';
            if (c > 0) for (int j = 0; j < len / step; j++) { when[k] = u + j * step; what[k] = base + CHORD[c][j % 4]; how[k++] = j == 0 ? .32f : .24f; }
            u += len;
        }
        for (int i = 1; i < n; i++) {   // sort by start (small lists)
            int w = when[i], x = what[i], j = i - 1;
            float h = how[i];
            while (j >= 0 && when[j] > w) { when[j + 1] = when[j]; what[j + 1] = what[j]; how[j + 1] = how[j]; j--; }
            when[j + 1] = w; what[j + 1] = x; how[j + 1] = h;
        }
        note = what;
        loud = how;
        start = new long[n];
        int slow = total - 8;   // the last notes a little slower
        for (int i = 0; i < n; i++) start[i] = Math.round((when[i] + (when[i] > slow ? (when[i] - slow) * .25 : 0)) * unit);
        length = Math.round((total + 2) * unit) + RATE * 7 / 2;
    }

    private void pluck(int midi, float v) {
        double f = 440 * Math.pow(2, (midi - 69) / 12.0), slow = Math.pow(f / 700, .4);
        int a = next;
        next = (next + 1) % VOICES;
        age[a] = 0;
        life[a] = (int) (RATE * 3.2);
        for (int k = 0; k < WAVES; k++) {
            double w = 2 * Math.PI * f * (k + 1) / RATE, d = Math.exp(-(k == 0 ? 1.5 : 3.5) * slow / RATE), g = f * (k + 1) > TOP ? 0 : v * (k == 0 ? 1 : .28);
            int i = a * WAVES + k;
            c1[i] = (float) (2 * d * Math.cos(w));
            c2[i] = (float) (-d * d);
            y1[i] = 0;                                       // y[0] = 0, y[-1] so that y[1] = g * sin(w)
            y2[i] = (float) (g * Math.sin(w) / (-d * d));
        }
    }

    /** The next piece of sound, about -0.8 .. 0.8. false = the song is over. */
    boolean fill(float[] out, int n) {
        for (int done = 0; done < n; ) {
            while (ev < start.length && start[ev] <= pos) { pluck(note[ev], loud[ev]); ev++; }
            int m = n - done;
            if (ev < start.length) m = (int) Math.min(m, start[ev] - pos);
            for (int i = done; i < done + m; i++) out[i] = 0;
            for (int a = 0; a < VOICES; a++) {
                if (life[a] <= 0) continue;
                int g = age[a];
                for (int k = 0; k < WAVES; k++) {
                    int x = a * WAVES + k;
                    float p = y1[x], q = y2[x], b = c1[x], c = c2[x];
                    for (int i = 0; i < m; i++) {
                        float y = b * p + c * q;
                        q = p;
                        p = y;
                        out[done + i] += g + i < ATTACK ? y * RISE[g + i] : y;
                    }
                    y1[x] = p;
                    y2[x] = q;
                }
                age[a] += m;
                life[a] -= m;
            }
            done += m;
            pos += m;
        }
        for (int i = 0; i < n; i++) {
            float x = out[i];
            int l = room.length;
            float e = .22f * room[(at + l - E1) % l] + .14f * room[(at + l - E2) % l] + .08f * room[(at + l - E3) % l];
            room[at] = x;
            at = (at + 1) % l;
            out[i] = (x + e) * .42f;
        }
        return pos < length;
    }

    /** Only the sound above the music box (from about 2.8 kHz): a crying baby has plenty there, the music nothing. For Mic. */
    static final class Above {
        private final double[] b0 = new double[2], a1 = new double[2], a2 = new double[2], z1 = new double[2], z2 = new double[2];

        Above(int rate) {
            double w = 2 * Math.PI * 2800 / rate, cos = Math.cos(w), sin = Math.sin(w);
            double[] q = {.54119610, 1.30656296};   // Butterworth, 4th order
            for (int k = 0; k < 2; k++) {
                double al = sin / (2 * q[k]), a0 = 1 + al;
                b0[k] = (1 + cos) / 2 / a0;
                a1[k] = -2 * cos / a0;
                a2[k] = (1 - al) / a0;
            }
        }

        double next(double x) {
            for (int k = 0; k < 2; k++) {
                double y = b0[k] * x + z1[k];
                z1[k] = -2 * b0[k] * x - a1[k] * y + z2[k];
                z2[k] = b0[k] * x - a2[k] * y;
                x = y;
            }
            return x;
        }
    }
}
