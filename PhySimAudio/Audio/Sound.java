package Audio;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.concurrent.CopyOnWriteArrayList;

// PhySim's sound: a mixer outside the scenes. Scripts (triggers) start and stop
// voices; the mixer adds them up on its own thread and sends them to the speakers.
// It never touches the simulation.
//
//   s.onCondition(() -> starterOn, e -> Sound.play(starterVoice));
//   s.onCondition(() -> !starterOn, e -> Sound.stop(starterVoice));
//   s.onCollision(ball, "wall", e -> Sound.click());
//
// No audio device: it stays silent (one message), nothing breaks.
// Sound.record() sends everything to a recording instead (for tests, or a .wav).
public class Sound {
    public static final int RATE = 44100;
    static final AudioFormat FORMAT = new AudioFormat(RATE, 16, 1, true, false);
    public static float master = 0.6f;

    static Sound current = new Sound(true);

    final boolean live;
    final CopyOnWriteArrayList<Voice> voices = new CopyOnWriteArrayList<>();
    Thread thread;
    boolean failed = false;
    ByteArrayOutputStream recording;

    Sound(boolean live) { this.live = live; }

    // ---- for scripts ----

    public static void play(Voice v) { current.add(v); }

    public static void stop(Voice v) { if (v != null) v.stopping = true; }

    // a short tone (e.g. a warning)
    public static void beep(double freq, double seconds) { play(new Beep(freq, seconds)); }

    // a short mechanical click (a relay, a switch, a hit)
    public static void click() { play(new Click()); }

    // from now on, sound goes to a recording instead of the speakers
    public static Sound record() {
        current = new Sound(false);
        current.recording = new ByteArrayOutputStream();
        return current;
    }

    // ---- mixer ----

    void add(Voice v) {
        if (v.playing && !v.stopping) return;      // already sounding
        v.stopping = false;
        if (!v.playing) {
            v.fade = 0;
            v.playing = true;
            voices.add(v);
        }
        if (live && thread == null && !failed) startLine();
    }

    // mixes the next n samples into out
    public void mix(short[] out, int n) {
        for (int i = 0; i < n; i++) {
            double sum = 0;
            for (Voice v : voices) sum += v.sample();
            out[i] = (short) (Math.tanh(sum * master) * 32000);   // soft limit
        }
        for (Voice v : voices) {
            if (v.done()) {
                v.playing = false;
                voices.remove(v);
            }
        }
    }

    // recording: mixes "seconds" more of sound into it
    public void advance(double seconds) {
        int n = (int) Math.round(seconds * RATE);
        short[] buf = new short[n];
        mix(buf, n);
        byte[] b = new byte[2 * n];
        for (int i = 0; i < n; i++) {
            b[2 * i] = (byte) buf[i];
            b[2 * i + 1] = (byte) (buf[i] >> 8);
        }
        recording.write(b, 0, b.length);
    }

    public void saveWav(String path) throws Exception {
        byte[] b = recording.toByteArray();
        AudioInputStream in = new AudioInputStream(new ByteArrayInputStream(b), FORMAT, b.length / 2);
        AudioSystem.write(in, AudioFileFormat.Type.WAVE, new File(path));
    }

    void startLine() {
        try {
            SourceDataLine line = AudioSystem.getSourceDataLine(FORMAT);
            line.open(FORMAT, 4096);
            line.start();
            thread = new Thread(() -> {
                short[] buf = new short[512];
                byte[] b = new byte[1024];
                while (true) {
                    mix(buf, buf.length);
                    for (int i = 0; i < buf.length; i++) {
                        b[2 * i] = (byte) buf[i];
                        b[2 * i + 1] = (byte) (buf[i] >> 8);
                    }
                    line.write(b, 0, b.length);    // blocks: keeps the pace of the speakers
                }
            }, "PhySim sound");
            thread.setDaemon(true);
            thread.start();
        } catch (Exception e) {
            failed = true;
            System.err.println("PhySim: no audio device, sound is off (" + e.getMessage() + ")");
        }
    }
}
