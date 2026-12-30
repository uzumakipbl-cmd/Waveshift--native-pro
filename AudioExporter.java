package com.waveshift.nativepro.audio;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Waveshift v4.2 Offline Studio Audio Trimmer & Mode Exporter.
 * Renders any [startMs..endMs] slice of a song through the exact Waveshift v4.2 DSP engine
 * (Slowed+Reverb, Studio Bass, 8D/16D, Echo, 5-Band EQ, etc.) faster than realtime,
 * encodes to 192kbps Stereo AAC (.m4a) (or WAV fallback), and saves directly into
 * Music/Waveshift/ via MediaStore so it appears immediately in Music apps & Alight Motion!
 */
public class AudioExporter {

    public interface ProgressListener {
        void onProgress(int percent);
    }

    public static final class ExportResult {
        public final String displayName;
        public final String relativePath;
        public final String uriString;
        public final long sizeBytes;
        public final int durationMs;

        ExportResult(String displayName, String relativePath, String uriString, long sizeBytes, int durationMs) {
            this.displayName = displayName;
            this.relativePath = relativePath;
            this.uriString = uriString;
            this.sizeBytes = sizeBytes;
            this.durationMs = durationMs;
        }
    }

    public static ExportResult exportClip(
        Context ctx,
        String srcPath,
        long startMs,
        long endMs,
        String outTitle,
        float speed, float reverbAmt, float reverbSec, float bassDb, float trebleDb,
        float lowpassHz, float highpassHz, float echoAmt, float spinHz,
        float makeupGainDb, boolean is16D, float[] eq, float virt, float boost,
        ProgressListener progListener
    ) throws Exception {
        MediaExtractor extractor = null;
        MediaCodec decoder = null;
        File tempPcm = File.createTempFile("ws_exp_", ".pcm", ctx.getCacheDir());
        File tempOut = null;

        int sr = 44100;
        int ch = 2;
        long totalOutFrames = 0;

        try {
            extractor = new MediaExtractor();
            extractor.setDataSource(srcPath);
            int audioIdx = -1;
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat f = extractor.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    audioIdx = i;
                    format = f;
                    break;
                }
            }
            if (audioIdx < 0 || format == null) {
                throw new IllegalStateException("No audio track found in file");
            }
            extractor.selectTrack(audioIdx);
            String mime = format.getString(MediaFormat.KEY_MIME);
            sr = format.containsKey(MediaFormat.KEY_SAMPLE_RATE) ? format.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 44100;
            ch = format.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 2;
            long fileDurMs = format.containsKey(MediaFormat.KEY_DURATION) ? (format.getLong(MediaFormat.KEY_DURATION) / 1000L) : 0L;

            long clampedStartMs = Math.max(0L, startMs);
            long clampedEndMs = (endMs > clampedStartMs) ? endMs : (fileDurMs > clampedStartMs ? fileDurMs : clampedStartMs + 30000L);
            if (fileDurMs > 0 && clampedEndMs > fileDurMs) clampedEndMs = fileDurMs;
            long startUs = clampedStartMs * 1000L;
            long endUs = clampedEndMs * 1000L;
            long clipDurUs = Math.max(100000L, endUs - startUs);

            if (startUs > 0) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            }

            decoder = MediaCodec.createDecoderByType(mime);
            decoder.configure(format, null, null, 0);
            decoder.start();

            // Setup exact v4.2 Studio DSP Filters
            float curSpeed = Math.max(0.5f, Math.min(1.6f, speed));
            float curRev = Math.max(0f, Math.min(0.95f, reverbAmt));
            float curRevSec = Math.max(0.5f, Math.min(6.0f, reverbSec));
            float curBass = Math.max(0f, Math.min(16f, bassDb));
            float curTreble = Math.max(-10f, Math.min(10f, trebleDb));
            float curLp = Math.max(300f, Math.min(20000f, lowpassHz));
            float curHp = Math.max(20f, Math.min(2000f, highpassHz));
            float curEcho = Math.max(0f, Math.min(0.9f, echoAmt));
            float curSpin = Math.max(0f, Math.min(1.0f, spinHz));
            float curGain = Math.max(-6f, Math.min(10f, makeupGainDb));
            float curVirt = Math.max(0f, Math.min(1000f, virt)) * 0.001f;
            float curBoost = Math.max(0f, Math.min(100f, boost));
            float[] customEq = new float[5];
            if (eq != null) {
                for (int i = 0; i < Math.min(5, eq.length); i++) customEq[i] = Math.max(-10f, Math.min(10f, eq[i]));
            }

            float effBass = Math.max(0f, curBass + Math.max(0f, customEq[0]) * 1.0f);

            PcmDspEngine.Biquad fSubCut = new PcmDspEngine.Biquad();
            PcmDspEngine.Biquad fBassShelf = new PcmDspEngine.Biquad();
            PcmDspEngine.Biquad fSubPunch = new PcmDspEngine.Biquad();
            PcmDspEngine.Biquad fMudCut = new PcmDspEngine.Biquad();
            PcmDspEngine.Biquad fMidClarity = new PcmDspEngine.Biquad();
            PcmDspEngine.Biquad fTreble = new PcmDspEngine.Biquad();
            PcmDspEngine.Biquad fLowPass = new PcmDspEngine.Biquad();
            PcmDspEngine.Biquad fHighPass = new PcmDspEngine.Biquad();
            PcmDspEngine.Biquad[] fEq = new PcmDspEngine.Biquad[]{
                new PcmDspEngine.Biquad(), new PcmDspEngine.Biquad(), new PcmDspEngine.Biquad(),
                new PcmDspEngine.Biquad(), new PcmDspEngine.Biquad()
            };
            float[] EQ_FREQS = new float[]{60f, 230f, 910f, 3600f, 14000f};

            if (effBass >= 1.5f && curHp <= 35f) fSubCut.setHighPass(sr, 32f, 0.707f);
            if (effBass >= 0.5f) {
                fBassShelf.setLowShelf(sr, 110f, Math.min(11.5f, effBass * 0.80f), 0.707f);
                fSubPunch.setPeaking(sr, 65f, Math.min(3.0f, effBass * 0.22f), 0.90f);
                if (effBass >= 5.0f) fMudCut.setPeaking(sr, 220f, -Math.min(1.6f, (effBass - 4.0f) * 0.16f), 1.0f);
            }
            if (effBass >= 5.0f && curHp <= 40f && curLp > 4000f) fMidClarity.setPeaking(sr, 2600f, 2.0f, 1.0f);
            else if (curHp > 100f) fMidClarity.setPeaking(sr, 1400f, 4.2f, 0.9f);
            fTreble.setHighShelf(sr, 6000f, Math.max(-6f, Math.min(7f, curTreble * 0.95f)), 0.707f);
            fLowPass.setLowPass(sr, curLp, 0.707f);
            fHighPass.setHighPass(sr, curHp, 0.707f);
            for (int i = 0; i < 5; i++) {
                float g = (i == 0 && customEq[0] > 0f) ? 0f : customEq[i] * 0.95f;
                fEq[i].setPeaking(sr, EQ_FREQS[i], g, 1.25f);
            }

            // Freeverb + Echo delay buffers
            float scale = sr / 44100.0f;
            int[] cBaseL = {1116, 1188, 1277, 1356};
            int[] cBaseR = {1139, 1211, 1300, 1379};
            int[] aBaseL = {556, 441};
            int[] aBaseR = {579, 464};
            float[][] combBufL = new float[4][], combBufR = new float[4][];
            int[] combIdxL = new int[4], combIdxR = new int[4];
            float[] combStoreL = new float[4], combStoreR = new float[4];
            for (int i = 0; i < 4; i++) {
                combBufL[i] = new float[Math.max(64, Math.round(cBaseL[i] * scale))];
                combBufR[i] = new float[Math.max(64, Math.round(cBaseR[i] * scale))];
            }
            float[][] allpBufL = new float[2][], allpBufR = new float[2][];
            int[] allpIdxL = new int[2], allpIdxR = new int[2];
            for (int i = 0; i < 2; i++) {
                allpBufL[i] = new float[Math.max(32, Math.round(aBaseL[i] * scale))];
                allpBufR[i] = new float[Math.max(32, Math.round(aBaseR[i] * scale))];
            }
            float[] echoBufL = new float[Math.max(1024, Math.round(sr * 0.26f))];
            float[] echoBufR = new float[Math.max(1024, Math.round(sr * 0.34f))];
            int echoIdxL = 0, echoIdxR = 0;

            float shelfDbNow = effBass >= 0.5f ? Math.min(8.2f, effBass * 0.56f) : 0f;
            float bassHeadroom = 1.0f;
            float limAtt = 1.0f - (float) Math.exp(-1.0 / (0.0006 * sr));
            float limRel = 1.0f - (float) Math.exp(-1.0 / (0.055 * sr));
            float limEnv = 0f;
            float totalGainDb = Math.min(5.0f, curGain * 0.75f)
                + (curBoost * 0.075f) + (curRev * 1.1f)
                + (curSpin > 0.005f ? 1.5f : 0f) + (curLp < 5000f ? 1.8f : 0f) + (curHp > 100f ? 2.0f : 0f);
            float masterGain = (float) Math.pow(10.0, totalGainDb / 20.0);
            float combFb = Math.min(0.90f, 0.68f + (curRevSec * 0.040f));
            float damp1 = 0.26f, damp2 = 0.74f;
            float revDry = 1.0f - (curRev * 0.20f), revWet = curRev * 0.68f;
            float echoFb = Math.min(0.60f, 0.32f + curEcho * 0.34f), echoWet = curEcho * 0.50f;
            double panInc1 = (2.0 * Math.PI * curSpin) / sr, panInc2 = panInc1 * 1.6180339;
            double panPhase1 = 0.0, panPhase2 = 0.0;
            float rearLpL = 0f, rearLpR = 0f;

            // Step 1: Decode + Process DSP -> temp raw 16-bit stereo PCM file (0..65% progress)
            int fadeFrames = Math.max(256, sr / 40); // 25ms smooth fade-in / fade-out
            long expectedOutFrames = (long) ((clipDurUs / 1_000_000.0) / curSpeed * sr);
            long tailFrames = (curRev > 0.05f || curEcho > 0.05f) ? (long) (sr * 1.2) : 0L;

            try (FileOutputStream pcmOut = new FileOutputStream(tempPcm)) {
                MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
                boolean inputDone = false, outputDone = false;
                float prevL = 0f, prevR = 0f;
                double fracPos = 0.0;
                float[] inL = new float[8192], inR = new float[8192];
                byte[] outBytes = new byte[32768];
                int lastProg = -1;

                while (!outputDone) {
                    if (!inputDone) {
                        int inIdx = decoder.dequeueInputBuffer(5000);
                        if (inIdx >= 0) {
                            ByteBuffer inBuf = decoder.getInputBuffer(inIdx);
                            int sz = inBuf != null ? extractor.readSampleData(inBuf, 0) : -1;
                            long pts = extractor.getSampleTime();
                            if (sz < 0 || pts > endUs + 200000L) {
                                decoder.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                inputDone = true;
                            } else {
                                decoder.queueInputBuffer(inIdx, 0, sz, pts, 0);
                                extractor.advance();
                            }
                        }
                    }

                    int outIdx = decoder.dequeueOutputBuffer(info, 5000);
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        MediaFormat of = decoder.getOutputFormat();
                        if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    } else if (outIdx >= 0) {
                        boolean inWindow = info.size > 0 && info.presentationTimeUs + 50000L >= startUs && info.presentationTimeUs <= endUs;
                        if (inWindow) {
                            ByteBuffer ob = decoder.getOutputBuffer(outIdx);
                            if (ob != null) {
                                ob.position(info.offset);
                                ob.limit(info.offset + info.size);
                                ByteBuffer le = ob.slice().order(ByteOrder.LITTLE_ENDIAN);
                                int frameCount = (info.size / 2) / Math.max(1, ch);
                                if (frameCount > inL.length) {
                                    inL = new float[frameCount + 256];
                                    inR = new float[frameCount + 256];
                                }
                                if (ch == 1) {
                                    for (int i = 0; i < frameCount; i++) {
                                        float s = le.getShort() * (1.0f / 32768.0f);
                                        inL[i] = s; inR[i] = s;
                                    }
                                } else {
                                    for (int i = 0; i < frameCount; i++) {
                                        inL[i] = le.getShort() * (1.0f / 32768.0f);
                                        inR[i] = le.getShort() * (1.0f / 32768.0f);
                                        for (int c = 2; c < ch; c++) le.getShort();
                                    }
                                }

                                int outPos = 0;
                                while (fracPos < frameCount) {
                                    int idx0 = (int) fracPos;
                                    float frac = (float) (fracPos - idx0);
                                    float s0L = (idx0 == 0) ? prevL : inL[idx0 - 1];
                                    float s0R = (idx0 == 0) ? prevR : inR[idx0 - 1];
                                    float l = s0L + (inL[idx0] - s0L) * frac;
                                    float r = s0R + (inR[idx0] - s0R) * frac;
                                    fracPos += curSpeed;

                                    l = fSubCut.procL(l); r = fSubCut.procR(r);
                                    l = fHighPass.procL(l); r = fHighPass.procR(r);
                                    l *= bassHeadroom; r *= bassHeadroom;
                                    l = fBassShelf.procL(l); r = fBassShelf.procR(r);
                                    l = fSubPunch.procL(l); r = fSubPunch.procR(r);
                                    l = fMudCut.procL(l); r = fMudCut.procR(r);
                                    l = fMidClarity.procL(l); r = fMidClarity.procR(r);
                                    l = fTreble.procL(l); r = fTreble.procR(r);
                                    l = fLowPass.procL(l); r = fLowPass.procR(r);
                                    for (int b = 0; b < 5; b++) {
                                        if (fEq[b].enabled) { l = fEq[b].procL(l); r = fEq[b].procR(r); }
                                    }
                                    if (curEcho > 0.02f) {
                                        float dL = echoBufL[echoIdxL], dR = echoBufR[echoIdxR];
                                        echoBufL[echoIdxL] = l + dR * echoFb;
                                        echoBufR[echoIdxR] = r + dL * echoFb;
                                        if (++echoIdxL >= echoBufL.length) echoIdxL = 0;
                                        if (++echoIdxR >= echoBufR.length) echoIdxR = 0;
                                        l += dL * echoWet; r += dR * echoWet;
                                    }
                                    if (curRev > 0.02f) {
                                        float revInL = l * 0.26f, revInR = r * 0.26f;
                                        float outRL = 0f, outRR = 0f;
                                        for (int c = 0; c < 4; c++) {
                                            int iL = combIdxL[c]; float cL = combBufL[c][iL];
                                            combStoreL[c] = (cL * damp2) + (combStoreL[c] * damp1);
                                            combBufL[c][iL] = revInL + (combStoreL[c] * combFb);
                                            if (++iL >= combBufL[c].length) iL = 0; combIdxL[c] = iL; outRL += cL;
                                            int iR = combIdxR[c]; float cR = combBufR[c][iR];
                                            combStoreR[c] = (cR * damp2) + (combStoreR[c] * damp1);
                                            combBufR[c][iR] = revInR + (combStoreR[c] * combFb);
                                            if (++iR >= combBufR[c].length) iR = 0; combIdxR[c] = iR; outRR += cR;
                                        }
                                        for (int a = 0; a < 2; a++) {
                                            int iL = allpIdxL[a]; float bL = allpBufL[a][iL];
                                            allpBufL[a][iL] = outRL + bL * 0.5f; outRL = bL - outRL;
                                            if (++iL >= allpBufL[a].length) iL = 0; allpIdxL[a] = iL;
                                            int iR = allpIdxR[a]; float bR = allpBufR[a][iR];
                                            allpBufR[a][iR] = outRR + bR * 0.5f; outRR = bR - outRR;
                                            if (++iR >= allpBufR[a].length) iR = 0; allpIdxR[a] = iR;
                                        }
                                        l = l * revDry + outRL * revWet;
                                        r = r * revDry + outRR * revWet;
                                    }
                                    if (curVirt > 0.02f && curSpin <= 0.005f) {
                                        float mid = (l + r) * 0.5f;
                                        float side = (l - r) * 0.5f * (1.0f + curVirt * 0.85f);
                                        l = mid + side; r = mid - side;
                                    }
                                    if (curSpin > 0.005f) {
                                        panPhase1 += panInc1; if (panPhase1 > 6.28318530718) panPhase1 -= 6.28318530718;
                                        double pan = Math.sin(panPhase1), rear = Math.cos(panPhase1);
                                        if (is16D) {
                                            panPhase2 += panInc2; if (panPhase2 > 6.28318530718) panPhase2 -= 6.28318530718;
                                            pan = pan * 0.72 + Math.sin(panPhase2) * 0.28;
                                        }
                                        float angle = (float) ((pan + 1.0) * 0.25 * Math.PI);
                                        float gL = 0.14f + 0.86f * (float) Math.cos(angle);
                                        float gR = 0.14f + 0.86f * (float) Math.sin(angle);
                                        rearLpL += 0.22f * (l - rearLpL); rearLpR += 0.22f * (r - rearLpR);
                                        float rb = rear < 0.0 ? (float) (-rear * 0.45) : 0f;
                                        l = (l * (1f - rb) + rearLpL * rb) * gL;
                                        r = (r * (1f - rb) + rearLpR * rb) * gR;
                                    }

                                    l *= masterGain; r *= masterGain;
                                    float pk = Math.max(Math.abs(l), Math.abs(r));
                                    limEnv += (pk > limEnv ? limAtt : limRel) * (pk - limEnv);
                                    if (limEnv > 0.93f) { float gr = 0.93f / limEnv; l *= gr; r *= gr; }
                                    l = PcmDspEngine.analogSoftClip(l);
                                    r = PcmDspEngine.analogSoftClip(r);

                                    // Smooth 25ms fade-in at start of clip
                                    if (totalOutFrames < fadeFrames) {
                                        float f = (float) totalOutFrames / fadeFrames;
                                        l *= f; r *= f;
                                    }
                                    totalOutFrames++;

                                    if (outPos + 4 > outBytes.length) outBytes = Arrays.copyOf(outBytes, outBytes.length * 2);
                                    short sl = (short) (l * 32767.0f);
                                    short srS = (short) (r * 32767.0f);
                                    outBytes[outPos++] = (byte) (sl & 0xFF);
                                    outBytes[outPos++] = (byte) ((sl >> 8) & 0xFF);
                                    outBytes[outPos++] = (byte) (srS & 0xFF);
                                    outBytes[outPos++] = (byte) ((srS >> 8) & 0xFF);
                                }
                                fracPos -= frameCount;
                                if (frameCount > 0) { prevL = inL[frameCount - 1]; prevR = inR[frameCount - 1]; }
                                if (outPos > 0) pcmOut.write(outBytes, 0, outPos);

                                if (progListener != null && expectedOutFrames > 0) {
                                    int p = (int) Math.min(65, (totalOutFrames * 65L) / expectedOutFrames);
                                    if (p != lastProg) { lastProg = p; progListener.onProgress(p); }
                                }
                            }
                        }
                        decoder.releaseOutputBuffer(outIdx, false);
                        if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 || info.presentationTimeUs > endUs) {
                            outputDone = true;
                        }
                    }
                }

                // Append smooth reverb/echo decay tail (1.2s) with fade-out so clip ends like a studio master
                if (tailFrames > 0) {
                    byte[] tailBuf = new byte[4096];
                    int tp = 0;
                    for (long t = 0; t < tailFrames; t++) {
                        float l = 0f, r = 0f;
                        if (curEcho > 0.02f) {
                            float dL = echoBufL[echoIdxL], dR = echoBufR[echoIdxR];
                            echoBufL[echoIdxL] = dR * echoFb;
                            echoBufR[echoIdxR] = dL * echoFb;
                            if (++echoIdxL >= echoBufL.length) echoIdxL = 0;
                            if (++echoIdxR >= echoBufR.length) echoIdxR = 0;
                            l += dL * echoWet; r += dR * echoWet;
                        }
                        if (curRev > 0.02f) {
                            float outRL = 0f, outRR = 0f;
                            for (int c = 0; c < 4; c++) {
                                int iL = combIdxL[c]; float cL = combBufL[c][iL];
                                combStoreL[c] = (cL * damp2) + (combStoreL[c] * damp1);
                                combBufL[c][iL] = combStoreL[c] * combFb;
                                if (++iL >= combBufL[c].length) iL = 0; combIdxL[c] = iL; outRL += cL;
                                int iR = combIdxR[c]; float cR = combBufR[c][iR];
                                combStoreR[c] = (cR * damp2) + (combStoreR[c] * damp1);
                                combBufR[c][iR] = combStoreR[c] * combFb;
                                if (++iR >= combBufR[c].length) iR = 0; combIdxR[c] = iR; outRR += cR;
                            }
                            for (int a = 0; a < 2; a++) {
                                int iL = allpIdxL[a]; float bL = allpBufL[a][iL];
                                allpBufL[a][iL] = outRL + bL * 0.5f; outRL = bL - outRL;
                                if (++iL >= allpBufL[a].length) iL = 0; allpIdxL[a] = iL;
                                int iR = allpIdxR[a]; float bR = allpBufR[a][iR];
                                allpBufR[a][iR] = outRR + bR * 0.5f; outRR = bR - outRR;
                                if (++iR >= allpBufR[a].length) iR = 0; allpIdxR[a] = iR;
                            }
                            l += outRL * revWet; r += outRR * revWet;
                        }
                        float fade = 1.0f - ((float) t / tailFrames);
                        l *= masterGain * fade; r *= masterGain * fade;
                        if (l > 0.96f) l = 0.96f; else if (l < -0.96f) l = -0.96f;
                        if (r > 0.96f) r = 0.96f; else if (r < -0.96f) r = -0.96f;
                        short sl = (short) (l * 32767.0f), srS = (short) (r * 32767.0f);
                        tailBuf[tp++] = (byte) (sl & 0xFF); tailBuf[tp++] = (byte) ((sl >> 8) & 0xFF);
                        tailBuf[tp++] = (byte) (srS & 0xFF); tailBuf[tp++] = (byte) ((srS >> 8) & 0xFF);
                        totalOutFrames++;
                        if (tp >= tailBuf.length) { pcmOut.write(tailBuf, 0, tp); tp = 0; }
                    }
                    if (tp > 0) pcmOut.write(tailBuf, 0, tp);
                }
            }

            if (totalOutFrames <= 0) {
                throw new IllegalStateException("No audio frames decoded in selected range");
            }

            // Step 2: Encode PCM -> 192kbps Stereo AAC (.m4a) via MediaCodec + MediaMuxer (fallback: WAV)
            String safeBase = sanitizeFilename(outTitle);
            String ext = ".m4a";
            String outMime = "audio/mp4";
            tempOut = File.createTempFile("ws_m4a_", ".m4a", ctx.getCacheDir());
            boolean encodedM4a = false;
            try {
                encodePcmToM4a(tempPcm, tempOut, sr, totalOutFrames, progListener);
                encodedM4a = tempOut.exists() && tempOut.length() > 1024;
            } catch (Exception ignored) { }

            if (!encodedM4a) {
                ext = ".wav";
                outMime = "audio/wav";
                if (tempOut != null) tempOut.delete();
                tempOut = File.createTempFile("ws_wav_", ".wav", ctx.getCacheDir());
                writeWavFromPcm(tempPcm, tempOut, sr, totalOutFrames);
            }
            if (progListener != null) progListener.onProgress(95);

            // Step 3: Save to Music/Waveshift/ via MediaStore (visible immediately in Music apps & Alight Motion!)
            String fileName = safeBase + ext;
            String uriStr = saveToMusicLibrary(ctx, tempOut, fileName, outMime, safeBase, (int) ((totalOutFrames * 1000L) / sr));
            if (progListener != null) progListener.onProgress(100);

            return new ExportResult(
                fileName,
                "Music/Waveshift/" + fileName,
                uriStr,
                tempOut.length(),
                (int) ((totalOutFrames * 1000L) / sr)
            );
        } finally {
            try { if (decoder != null) { decoder.stop(); decoder.release(); } } catch (Exception ignored) { }
            try { if (extractor != null) extractor.release(); } catch (Exception ignored) { }
            if (tempPcm != null) try { tempPcm.delete(); } catch (Exception ignored) { }
            if (tempOut != null) try { tempOut.delete(); } catch (Exception ignored) { }
        }
    }

    private static void encodePcmToM4a(File pcmFile, File outFile, int sr, long totalFrames, ProgressListener prog) throws Exception {
        MediaCodec enc = null;
        MediaMuxer muxer = null;
        boolean muxerStarted = false;
        int trackIdx = -1;
        try {
            MediaFormat fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sr, 2);
            fmt.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            fmt.setInteger(MediaFormat.KEY_BIT_RATE, 192000);
            fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);

            enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
            enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            enc.start();

            muxer = new MediaMuxer(outFile.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            byte[] buf = new byte[8192];
            long framesFed = 0;
            boolean inDone = false, outDone = false;

            try (FileInputStream fis = new FileInputStream(pcmFile)) {
                while (!outDone) {
                    if (!inDone) {
                        int inIdx = enc.dequeueInputBuffer(5000);
                        if (inIdx >= 0) {
                            ByteBuffer ib = enc.getInputBuffer(inIdx);
                            if (ib != null) {
                                ib.clear();
                                int maxRead = Math.min(buf.length, ib.remaining());
                                int n = fis.read(buf, 0, maxRead);
                                if (n < 0) {
                                    enc.queueInputBuffer(inIdx, 0, 0, (framesFed * 1_000_000L) / sr, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                    inDone = true;
                                } else {
                                    ib.put(buf, 0, n);
                                    long pts = (framesFed * 1_000_000L) / sr;
                                    framesFed += n / 4;
                                    enc.queueInputBuffer(inIdx, 0, n, pts, 0);
                                    if (prog != null && totalFrames > 0) {
                                        int p = 65 + (int) Math.min(28, (framesFed * 28L) / totalFrames);
                                        prog.onProgress(p);
                                    }
                                }
                            }
                        }
                    }

                    int outIdx = enc.dequeueOutputBuffer(info, 5000);
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        trackIdx = muxer.addTrack(enc.getOutputFormat());
                        muxer.start();
                        muxerStarted = true;
                    } else if (outIdx >= 0) {
                        ByteBuffer ob = enc.getOutputBuffer(outIdx);
                        if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                            info.size = 0;
                        }
                        if (info.size > 0 && muxerStarted && ob != null) {
                            ob.position(info.offset);
                            ob.limit(info.offset + info.size);
                            muxer.writeSampleData(trackIdx, ob, info);
                        }
                        enc.releaseOutputBuffer(outIdx, false);
                        if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outDone = true;
                        }
                    }
                }
            }
        } finally {
            try { if (enc != null) { enc.stop(); enc.release(); } } catch (Exception ignored) { }
            try { if (muxer != null) { if (muxerStarted) muxer.stop(); muxer.release(); } } catch (Exception ignored) { }
        }
    }

    private static void writeWavFromPcm(File pcmFile, File wavFile, int sr, long totalFrames) throws Exception {
        long dataLen = totalFrames * 4L;
        byte[] hdr = new byte[44];
        ByteBuffer b = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()); b.putInt((int) (36 + dataLen)); b.put("WAVE".getBytes());
        b.put("fmt ".getBytes()); b.putInt(16); b.putShort((short) 1); b.putShort((short) 2);
        b.putInt(sr); b.putInt(sr * 4); b.putShort((short) 4); b.putShort((short) 16);
        b.put("data".getBytes()); b.putInt((int) dataLen);
        try (FileOutputStream fos = new FileOutputStream(wavFile); FileInputStream fis = new FileInputStream(pcmFile)) {
            fos.write(hdr);
            byte[] buf = new byte[16384];
            int n;
            while ((n = fis.read(buf)) > 0) fos.write(buf, 0, n);
        }
    }

    private static String saveToMusicLibrary(Context ctx, File srcFile, String fileName, String mime, String title, int durMs) throws Exception {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentResolver cr = ctx.getContentResolver();
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Audio.Media.DISPLAY_NAME, fileName);
            cv.put(MediaStore.Audio.Media.TITLE, title);
            cv.put(MediaStore.Audio.Media.ARTIST, "Waveshift Studio");
            cv.put(MediaStore.Audio.Media.ALBUM, "Waveshift Exports");
            cv.put(MediaStore.Audio.Media.MIME_TYPE, mime);
            cv.put(MediaStore.Audio.Media.IS_MUSIC, 1);
            cv.put(MediaStore.Audio.Media.DURATION, durMs);
            cv.put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/Waveshift");
            cv.put(MediaStore.Audio.Media.IS_PENDING, 1);

            Uri uri = cr.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) throw new IllegalStateException("MediaStore insert failed");
            try (OutputStream os = cr.openOutputStream(uri); FileInputStream fis = new FileInputStream(srcFile)) {
                if (os == null) throw new IllegalStateException("Cannot open MediaStore output stream");
                byte[] buf = new byte[16384];
                int n;
                while ((n = fis.read(buf)) > 0) os.write(buf, 0, n);
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.Audio.Media.IS_PENDING, 0);
            cr.update(uri, done, null, null);
            return uri.toString();
        } else {
            File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Waveshift");
            if (!dir.exists()) dir.mkdirs();
            File dest = new File(dir, fileName);
            try (FileOutputStream fos = new FileOutputStream(dest); FileInputStream fis = new FileInputStream(srcFile)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = fis.read(buf)) > 0) fos.write(buf, 0, n);
            }
            MediaScannerConnection.scanFile(ctx, new String[]{dest.getAbsolutePath()}, new String[]{mime}, null);
            return dest.getAbsolutePath();
        }
    }

    private static String sanitizeFilename(String s) {
        if (s == null || s.trim().isEmpty()) return "Waveshift_Clip_" + (System.currentTimeMillis() % 100000);
        String cleaned = s.trim().replaceAll("[\\\\/:*?\"<>|]", "_").replaceAll("\\s+", " ");
        if (cleaned.length() > 64) cleaned = cleaned.substring(0, 64).trim();
        return cleaned.isEmpty() ? "Waveshift_Clip" : cleaned;
    }
}
