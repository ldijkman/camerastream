package com.arkconcepts.cameraserve;

/**
 * 2.34: a small music box: old lullabies as notes only (about 100 bytes each), played as plucked steel teeth
 * or (2.37) as a soft organ: long notes that flow into each other, lower (C becomes F).
 * 2.38: more calm styles from the same few sine waves: flute, humming, harp, soft strings (STYLES).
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
            // old Dutch cradle song (2.37: the Dutch melody; before it was the German one)
            {"Slaap kindje slaap", "403", "1", "60",
                    "Q3O2O1M5Q1T2T1R2R1Q5Q1T2T1T1R1Q1R3R2R1Q2Q1Q1O1M1O3O3Q3R2R1T5V1T2R1Q2O1M6",
                    "135316135316131343531313535313431613125116"},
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
            {"Ik ga slapen, ik ben moe", "428", "2", "60",
                    "M2M2Q2Q2O2O2M4Q2Q2T2T2R2R2Q4O2O2R2R2Q2Q2O4R2R2Q2O2M2L2M8",
                    "185414185414581454441252125218"}
    };
    private static final int[][] CHORD = {null, {0, 4, 7, 4}, null, null, {5, 9, 12, 9}, {-5, 2, 5, 2}};
    // held styles: bass and two middle voices, held while the chord stays the same
    private static final int[][] HELD = {null, {0, 4, 7}, null, null, {-7, 5, 9}, {-5, 7, 11}};
    static final int ORGAN = 0, BOX = 1;

    /** 2.38: the sound styles. held = long notes that flow into each other (else plucked, the chords as broken notes),
     *  lower = half tones down, fade in / out (ms), loudness of tone 1..4, how fast each tone dies away (per second; plucked:
     *  faster for high notes), melody loudness, chord loudness (plucked: first and next notes), echo, how long a pluck rings (s) */
    private static final class Style {
        final String name; final boolean held; final int lower, in, out; final double[] tone, die; final float mel, ch1, ch2, echo, ring;
        Style(String name, boolean held, int lower, int in, int out, double[] tone, double[] die, float mel, float ch1, float ch2, float echo, float ring) {
            this.name = name; this.held = held; this.lower = lower; this.in = in; this.out = out; this.tone = tone; this.die = die;
            this.mel = mel; this.ch1 = ch1; this.ch2 = ch2; this.echo = echo; this.ring = ring;
        }
    }
    private static final Style[] STYLES = {
            // a soft stopped pipe: strong first tone, a little of the next ones; steady notes and strong echoes would make some notes louder than others
            new Style("Soft organ", true, 7, 60, 220, new double[]{.91, .255, .09, .09}, new double[]{0, 0, 0, 0}, .5f, .15f, .15f, .4f, 0),
            new Style("Music box", false, 0, 6, 0, new double[]{1, .28}, new double[]{1.5, 3.5}, .62f, .32f, .24f, 1, 3.2f),
            // nearly one pure tone, each note fades a little while it is held
            new Style("Flute", true, 0, 90, 160, new double[]{.95, .14, .05}, new double[]{.5, .8, 1}, .66f, .1f, .1f, .5f, 0),
            // an "mmm" one octave lower: warm, slow in and out
            new Style("Humming", true, 12, 140, 280, new double[]{.75, .5, .25, .12}, new double[]{.25, .35, .45, .55}, .55f, .13f, .13f, .45f, 0),
            // like the music box, but lower, rounder and ringing longer
            new Style("Harp", false, 12, 4, 0, new double[]{1, .2, .07}, new double[]{.7, 1.8, 3}, .42f, .19f, .14f, 1, 5),
            // a slow swell, the chords a bit louder: a soft carpet of sound
            new Style("Soft strings", true, 7, 280, 380, new double[]{.68, .3, .12, .05}, new double[]{0, 0, 0, 0}, .5f, .23f, .23f, .5f, 0),
    };
    static int styles() { return STYLES.length; }
    static String styleName(int i) { return STYLES[i].name; }

    static int count() { return SONGS.length; }
    static String name(int i) { return SONGS[i][0]; }

    // one note = up to four sine waves (fading or steady), made with two multiplications per sample (old phones)
    private static final int VOICES = 28, WAVES = 4;
    private final float[] y1 = new float[VOICES * WAVES], y2 = new float[VOICES * WAVES], c1 = new float[VOICES * WAVES], c2 = new float[VOICES * WAVES];
    private final int[] age = new int[VOICES], life = new int[VOICES], waves = new int[VOICES];
    private final int fadeIn, fadeOut;
    private final boolean organ;   // held notes
    private final Style st;
    private int next = 0;
    private final float[] rise;   // 0 .. 1, a round slope: how a note begins, and backwards how it ends
    private final float echo;

    // a little room around it: three soft echoes
    private final float[] room = new float[RATE * 3 / 10];
    private int at = 0;
    private static final int E1 = RATE * 11 / 100, E2 = RATE * 17 / 100, E3 = RATE * 29 / 100;

    // the notes of this song: start (sample), MIDI number, loudness; sorted by start
    private final long[] start;
    private final int[] note;
    private final float[] loud;
    private final int[] dur;     // organ: how long it is held (samples)
    private int ev = 0;
    private long pos = 0;
    final long length;   // samples, with the last notes ringing out

    MusicBox(int song, int sound) {
        st = STYLES[sound >= 0 && sound < STYLES.length ? sound : ORGAN];
        organ = st.held;
        fadeIn = RATE * st.in / 1000;
        fadeOut = RATE * st.out / 1000;
        echo = st.echo;
        rise = new float[Math.max(fadeIn, fadeOut)];
        for (int i = 0; i < rise.length; i++) rise[i] = (float) (0.5 - 0.5 * Math.cos(Math.PI * i / rise.length));
        String[] s = SONGS[song];
        String mel = s[4], ch = s[5];
        double unit = Integer.parseInt(s[1]) / 1000.0 * RATE;
        int step = Integer.parseInt(s[2]), base = Integer.parseInt(s[3]), total = 0;
        for (int i = 0; i < mel.length(); i += 2) total += mel.charAt(i + 1) - '0';
        int most = mel.length() / 2 + Math.max(total / step, ch.length() * 2) + 4, n = 0, u = 0;
        int[] when = new int[most], end = new int[most], what = new int[most];
        float[] how = new float[most];
        for (int i = 0; i < mel.length(); i += 2) {
            int len = mel.charAt(i + 1) - '0';
            if (mel.charAt(i) != '-') { when[n] = u; end[n] = u + len; what[n] = 60 + mel.charAt(i) - 'A'; how[n++] = st.mel; }
            u += len;
        }
        int[] held = {-1, -1, -1};   // the note of each middle voice that is still sounding
        u = 0;
        for (int i = 0; i < ch.length(); i += 2) {
            int c = ch.charAt(i) - '0', len = ch.charAt(i + 1) - '0';
            if (organ) {
                for (int v = 0; v < 3; v++) {
                    if (c == 0) { held[v] = -1; continue; }
                    int m = base + HELD[c][v];
                    if (held[v] >= 0 && what[held[v]] == m && end[held[v]] - when[held[v]] < 16) end[held[v]] = u + len;   // the same note: held on
                    else { held[v] = n; when[n] = u; end[n] = u + len; what[n] = m; how[n++] = st.ch1; }
                }
            } else if (c > 0) for (int j = 0; j < len / step; j++) { when[n] = u + j * step; what[n] = base + CHORD[c][j % 4]; how[n++] = j == 0 ? st.ch1 : st.ch2; }
            u += len;
        }
        for (int i = 1; i < n; i++) {   // sort by start (small lists)
            int w = when[i], x = what[i], y = end[i], j = i - 1;
            float h = how[i];
            while (j >= 0 && when[j] > w) { when[j + 1] = when[j]; what[j + 1] = what[j]; how[j + 1] = how[j]; end[j + 1] = end[j]; j--; }
            when[j + 1] = w; what[j + 1] = x; how[j + 1] = h; end[j + 1] = y;
        }
        note = new int[n];
        loud = how;
        start = new long[n];
        dur = new int[n];
        int slow = total - 8;   // the last notes a little slower
        for (int i = 0; i < n; i++) {
            note[i] = what[i] - st.lower;
            start[i] = at(when[i], slow, unit);
            if (!organ) continue;
            double gap = 0;
            for (int j = i + 1; j < n && when[j] <= end[i]; j++) if (when[j] == end[i] && what[j] == what[i]) gap = .13;   // the same note again: let go first
            if (end[i] - when[i] >= 4 && how[i] >= st.mel) gap = .16;   // after a long note the singer breathes
            dur[i] = (int) Math.max(RATE / 10, at(end[i], slow, unit) - start[i] - Math.round(gap * RATE));
        }
        length = organ ? at(total, slow, unit) + RATE * 5 / 2 : Math.round((total + 2) * unit) + Math.round(RATE * (st.ring + .3));
    }

    private static long at(int u, int slow, double unit) { return Math.round((u + (u > slow ? (u - slow) * .25 : 0)) * unit); }

    private void play(int e) {
        double f = 440 * Math.pow(2, (note[e] - 69) / 12.0), slow = Math.pow(f / 700, .4);
        int a = next;
        for (int i = 0; i < VOICES && life[a] > 0; i++) a = (a + 1) % VOICES;   // one that is free; if all sound, the oldest
        next = (a + 1) % VOICES;
        age[a] = 0;
        life[a] = organ ? dur[e] + fadeOut : (int) (RATE * st.ring);
        waves[a] = st.tone.length;
        for (int k = 0; k < waves[a]; k++) {
            double w = 2 * Math.PI * f * (k + 1) / RATE;
            double d = Math.exp(-st.die[k] * (organ ? 1 : slow) / RATE);
            double g = f * (k + 1) > TOP ? 0 : loud[e] * st.tone[k];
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
            while (ev < start.length && start[ev] <= pos) play(ev++);
            int m = n - done;
            if (ev < start.length) m = (int) Math.min(m, start[ev] - pos);
            for (int i = done; i < done + m; i++) out[i] = 0;
            for (int a = 0; a < VOICES; a++) {
                if (life[a] <= 0) continue;
                int g = age[a], l = life[a];
                for (int k = 0; k < waves[a]; k++) {
                    int x = a * WAVES + k;
                    float p = y1[x], q = y2[x], b = c1[x], c = c2[x];
                    for (int i = 0; i < m; i++) {
                        float y = b * p + c * q;
                        q = p;
                        p = y;
                        if (g + i < fadeIn) out[done + i] += y * rise[(g + i) * rise.length / fadeIn];
                        else if (l - i >= fadeOut) out[done + i] += y;
                        else if (l - i > 0) out[done + i] += y * rise[(l - i) * rise.length / fadeOut];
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
            out[i] = (x + e * echo) * .42f;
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
