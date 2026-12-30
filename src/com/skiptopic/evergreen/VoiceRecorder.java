package com.skiptopic.evergreen;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.SystemClock;

/**
 * Records mono 16 kHz 16-bit PCM with AudioRecord and wraps it as a WAV file
 * for the DeepSeek ASR endpoint (POST /v1/tools/asr). Only uses AudioRecord
 * APIs available since Android 1.5/2.0 (API 3+), so it works on minSdk 6.
 */
class VoiceRecorder {
    static final int SAMPLE_RATE = 16000;
    // 60 s (1.92 MB PCM at 16 kHz) keeps the WAV + multipart copies comfortable on 2.x heaps.
    static final int MAX_SECONDS = 60;

    private AudioRecord record;
    private Thread thread;
    private final ByteArrayOutputStream pcm = new ByteArrayOutputStream();
    private volatile boolean stopRequested;
    private volatile boolean limitReached;
    private volatile Throwable readError;
    private volatile int samples;
    private int sampleRate = SAMPLE_RATE;
    private int maxSamples = SAMPLE_RATE * MAX_SECONDS;
    private long startedAt;

    /** Throws an Exception with a user-friendly message if the mic cannot be opened. */
    synchronized void start() throws Exception {
        Throwable last = null;
        try {
            openAndStart(SAMPLE_RATE);
        } catch (Throwable t) {
            last = t;
            releaseQuietly();
            // Old 2.x audio HALs / emulators often reject 16 kHz; 8 kHz is supported by ASR too.
            try {
                openAndStart(8000);
            } catch (Throwable t2) {
                releaseQuietly();
                last = t2;
            }
        }
        if (record == null || record.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
            throw new IOException("麦克风不可用（没检测到麦克风，或被其他程序占用）");
        }
        startedAt = SystemClock.elapsedRealtime();
        stopRequested = false;
        limitReached = false;
        readError = null;
        samples = 0;
        pcm.reset();
        thread = new Thread(new Runnable() {
            public void run() {
                readLoop();
            }
        }, "evergreen-recorder");
        try {
            thread.start();
        } catch (Throwable t) {
            releaseQuietly();
            throw new IOException("无法启动录音线程");
        }
    }

    private void openAndStart(int rate) throws Exception {
        sampleRate = rate;
        maxSamples = rate * MAX_SECONDS;
        int minBuf = AudioRecord.getMinBufferSize(rate,
                AudioFormat.CHANNEL_CONFIGURATION_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (minBuf <= 0) minBuf = rate * 2 / 5; // 200 ms fallback
        int bufBytes = Math.max(minBuf * 2, 2048);
        AudioRecord r;
        try {
            r = new AudioRecord(MediaRecorder.AudioSource.MIC, rate,
                    AudioFormat.CHANNEL_CONFIGURATION_MONO, AudioFormat.ENCODING_PCM_16BIT, bufBytes);
        } catch (Throwable t) {
            throw new IOException("无法打开麦克风：" + messageOf(t));
        }
        record = r;
        if (r.getState() != AudioRecord.STATE_INITIALIZED) {
            throw new IOException("麦克风初始化失败");
        }
        try {
            r.startRecording();
        } catch (Throwable t) {
            throw new IOException("无法启动录音：" + messageOf(t));
        }
        if (r.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
            throw new IOException("麦克风启动失败");
        }
    }

    private void readLoop() {
        short[] buf = new short[1024];
        while (!stopRequested) {
            int n;
            try {
                n = record.read(buf, 0, buf.length);
            } catch (Throwable t) {
                readError = t;
                break;
            }
            if (n < 0) {
                readError = new IOException("读取麦克风失败（" + n + "）");
                break;
            }
            if (n == 0) continue;
            synchronized (pcm) {
                for (int i = 0; i < n; i++) {
                    short v = buf[i];
                    pcm.write(v & 0xff);
                    pcm.write((v >> 8) & 0xff);
                }
                samples += n;
            }
            if (samples >= maxSamples) {
                limitReached = true;
                break;
            }
        }
    }

    long elapsedMs() {
        if (startedAt == 0) return 0;
        return SystemClock.elapsedRealtime() - startedAt;
    }

    boolean isLimitReached() {
        return limitReached;
    }

    Throwable getReadError() {
        return readError;
    }

    /** Stops recording and returns WAV bytes (or null if nothing was captured). */
    byte[] stop() {
        stopRequested = true;
        joinThread();
        releaseQuietly();
        byte[] data;
        synchronized (pcm) {
            data = pcm.toByteArray();
        }
        if (data.length < 2) return null;
        return wrapWav(data, sampleRate);
    }

    void cancel() {
        stopRequested = true;
        joinThread();
        releaseQuietly();
    }

    private void joinThread() {
        Thread t = thread;
        thread = null;
        if (t != null) {
            try {
                t.join(1500);
            } catch (InterruptedException ignore) {
            }
        }
    }

    private void releaseQuietly() {
        AudioRecord r = record;
        record = null;
        if (r != null) {
            try { r.stop(); } catch (Throwable ignore) {}
            try { r.release(); } catch (Throwable ignore) {}
        }
    }

    private static byte[] wrapWav(byte[] pcmBytes, int rate) {
        int dataLen = pcmBytes.length;
        byte[] out = new byte[44 + dataLen];
        putAscii(out, 0, "RIFF");
        putIntLE(out, 4, 36 + dataLen);
        putAscii(out, 8, "WAVE");
        putAscii(out, 12, "fmt ");
        putIntLE(out, 16, 16);
        putShortLE(out, 20, 1); // PCM
        putShortLE(out, 22, 1); // mono
        putIntLE(out, 24, rate);
        putIntLE(out, 28, rate * 2);
        putShortLE(out, 32, 2);
        putShortLE(out, 34, 16);
        putAscii(out, 36, "data");
        putIntLE(out, 40, dataLen);
        System.arraycopy(pcmBytes, 0, out, 44, dataLen);
        return out;
    }

    private static void putAscii(byte[] b, int off, String s) {
        for (int i = 0; i < s.length(); i++) b[off + i] = (byte) s.charAt(i);
    }

    private static void putIntLE(byte[] b, int off, int v) {
        b[off] = (byte) (v & 0xff);
        b[off + 1] = (byte) ((v >> 8) & 0xff);
        b[off + 2] = (byte) ((v >> 16) & 0xff);
        b[off + 3] = (byte) ((v >> 24) & 0xff);
    }

    private static void putShortLE(byte[] b, int off, int v) {
        b[off] = (byte) (v & 0xff);
        b[off + 1] = (byte) ((v >> 8) & 0xff);
    }

    private static String messageOf(Throwable t) {
        String m = t.getMessage();
        return m == null || m.length() == 0 ? t.getClass().getSimpleName() : m;
    }
}
