package com.example.winpc.client;

import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.SampleBuffer;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.SourceDataLine;
import java.io.BufferedInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/** Воспроизведение .mp3 с компьютера игрока (в фоновом потоке, через Java Sound). */
public final class Mp3Player {
    public static final Mp3Player INSTANCE = new Mp3Player();

    private volatile int gen = 0;
    private volatile boolean playing = false;
    private volatile boolean paused = false;
    private volatile long playedMs = 0;
    private volatile float volume = 0.8f;
    private volatile String error = "";
    private volatile String name = "";
    private volatile Path path;

    private Mp3Player() { }

    public void play(Path p) {
        path = p;
        name = p.getFileName().toString();
        replay();
    }

    public void replay() {
        Path p = path;
        if (p == null) {
            return;
        }
        gen++;
        final int my = gen;
        playing = true;
        paused = false;
        playedMs = 0;
        error = "";
        Thread t = new Thread(() -> run(p, my), "winpc-mp3");
        t.setDaemon(true);
        t.start();
    }

    public void togglePause() {
        paused = !paused;
    }

    public void stop() {
        gen++;
        playing = false;
        paused = false;
    }

    public boolean hasTrack() {
        return path != null;
    }

    public boolean isPlaying() {
        return playing;
    }

    public boolean isPaused() {
        return paused;
    }

    public String name() {
        return name;
    }

    public long playedMs() {
        return playedMs;
    }

    public float volume() {
        return volume;
    }

    public void changeVolume(float delta) {
        volume = Math.max(0f, Math.min(1f, volume + delta));
    }

    public String error() {
        return error;
    }

    private void applyVolume(SourceDataLine line) {
        try {
            if (line.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                FloatControl c = (FloatControl) line.getControl(FloatControl.Type.MASTER_GAIN);
                float db = (float) (20.0 * Math.log10(Math.max(0.001, volume)));
                c.setValue(Math.max(c.getMinimum(), Math.min(c.getMaximum(), db)));
            }
        } catch (Throwable ignored) {
            // громкость не поддерживается — играем как есть
        }
    }

    private void run(Path p, int my) {
        SourceDataLine line = null;
        try (InputStream in = new BufferedInputStream(Files.newInputStream(p))) {
            Bitstream bs = new Bitstream(in);
            Decoder dec = new Decoder();
            long samples = 0;
            while (my == gen) {
                if (paused) {
                    Thread.sleep(40);
                    continue;
                }
                Header h = bs.readFrame();
                if (h == null) {
                    break;
                }
                SampleBuffer out = (SampleBuffer) dec.decodeFrame(h, bs);
                if (line == null) {
                    AudioFormat fmt = new AudioFormat(out.getSampleFrequency(), 16, out.getChannelCount(), true, false);
                    line = AudioSystem.getSourceDataLine(fmt);
                    line.open(fmt);
                    line.start();
                }
                applyVolume(line);
                short[] pcm = out.getBuffer();
                int len = out.getBufferLength();
                byte[] bytes = new byte[len * 2];
                for (int i = 0; i < len; i++) {
                    bytes[2 * i] = (byte) pcm[i];
                    bytes[2 * i + 1] = (byte) (pcm[i] >> 8);
                }
                line.write(bytes, 0, bytes.length);
                samples += len / Math.max(1, out.getChannelCount());
                playedMs = samples * 1000L / Math.max(1, out.getSampleFrequency());
                bs.closeFrame();
            }
            if (line != null && my == gen) {
                line.drain();
            }
        } catch (Throwable t) {
            if (my == gen) {
                error = t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage());
            }
        } finally {
            if (line != null) {
                line.stop();
                line.close();
            }
            if (my == gen) {
                playing = false;
            }
        }
    }
}
