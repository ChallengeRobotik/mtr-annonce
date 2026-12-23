package fr.mtrcityrail.annonces.client;

import javazoom.jl.decoder.*;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.libc.LibCStdlib;
import javax.sound.sampled.*;
import java.io.*;
import java.nio.*;

/** Transforme un fichier MP3, OGG ou WAV en son brut. */
final class AudioDecoder {
    record Pcm(short[] samples, int channels, int rate) {}

    static Pcm decode(byte[] d) throws Exception {
        if (d.length > 4 && d[0] == 'O' && d[1] == 'g' && d[2] == 'g') return ogg(d);
        if (d.length > 4 && d[0] == 'R' && d[1] == 'I' && d[2] == 'F') return wav(d);
        return mp3(d);
    }

    private static Pcm mp3(byte[] data) throws Exception {
        Bitstream in = new Bitstream(new ByteArrayInputStream(data));
        Decoder dec = new Decoder();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int rate = 0, ch = 0;
        for (Header h; (h = in.readFrame()) != null; in.closeFrame()) {
            SampleBuffer s = (SampleBuffer) dec.decodeFrame(h, in);
            rate = s.getSampleFrequency();
            ch = s.getChannelCount();
            for (int i = 0; i < s.getBufferLength(); i++) {
                out.write(s.getBuffer()[i] & 255);
                out.write(s.getBuffer()[i] >> 8 & 255);
            }
        }
        if (rate == 0) throw new IOException("format audio non pris en charge (MP3, OGG ou WAV)");
        return new Pcm(shorts(out.toByteArray()), ch, rate);
    }

    private static Pcm wav(byte[] data) throws Exception {
        try (AudioInputStream src = AudioSystem.getAudioInputStream(new ByteArrayInputStream(data))) {
            AudioFormat f = src.getFormat();
            int ch = Math.min(2, f.getChannels());
            AudioFormat pcm = new AudioFormat(f.getSampleRate(), 16, f.getChannels(), true, false);
            try (AudioInputStream in = AudioSystem.getAudioInputStream(pcm, src)) {
                if (f.getChannels() > 2) throw new IOException("WAV à plus de 2 canaux");
                return new Pcm(shorts(in.readAllBytes()), ch, (int) f.getSampleRate());
            }
        }
    }

    private static Pcm ogg(byte[] data) throws IOException {
        ByteBuffer buf = MemoryUtil.memAlloc(data.length).put(data).flip();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer ch = stack.mallocInt(1), rate = stack.mallocInt(1);
            ShortBuffer res = STBVorbis.stb_vorbis_decode_memory(buf, ch, rate);
            if (res == null) throw new IOException("OGG illisible");
            short[] out = new short[res.remaining()];
            res.get(out);
            res.position(0);
            LibCStdlib.free(res);
            return new Pcm(out, ch.get(0), rate.get(0));
        } finally {
            MemoryUtil.memFree(buf);
        }
    }

    private static short[] shorts(byte[] b) {
        short[] out = new short[b.length / 2];
        ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out);
        return out;
    }

    /** Voix du micro : format µ-law (téléphone) vers son brut. */
    static short[] muLaw(byte[] in) {
        short[] out = new short[in.length];
        for (int i = 0; i < in.length; i++) {
            int u = ~in[i] & 255;
            int v = (((u & 15) << 3) + 132 << ((u >> 4) & 7)) - 132;
            out[i] = (short) ((u & 128) != 0 ? -v : v);
        }
        return out;
    }
}
