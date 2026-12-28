package com.spicesfire.sayitenglish.client;

import java.nio.file.Path;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;

/** Plays a WAV file through Java's sound output and returns when it is done (called on the speaker's thread). */
final class WavPlayer {
	private WavPlayer() {
	}

	/**
	 * 1.3.13: stop the line being played now (a new question came while the teacher was saying something else, so
	 * the old word must not sound over the new one). Cleared when the next line starts.
	 */
	static volatile boolean cut;

	static void play(Path wav) throws Exception {
		play(wav, 1f);
	}

	/** Played {@code pitch} times faster: higher and quicker (a child), or lower and slower (an old man). */
	static void play(Path wav, float pitch) throws Exception {
		if (cut) {
			return;
		}
		try (AudioInputStream in = AudioSystem.getAudioInputStream(wav.toFile())) {
			AudioFormat o = in.getFormat();
			AudioFormat f = new AudioFormat(o.getEncoding(), o.getSampleRate() * pitch, o.getSampleSizeInBits(),
					o.getChannels(), o.getFrameSize(), o.getFrameRate() * pitch, o.isBigEndian());
			DataLine.Info info = new DataLine.Info(SourceDataLine.class, f);
			// some sound devices take only common rates: then the voice is played at its own rate (no pitch change)
			if (pitch != 1f && !AudioSystem.isLineSupported(info)) {
				f = o;
				info = new DataLine.Info(SourceDataLine.class, f);
			}
			SourceDataLine line = (SourceDataLine) AudioSystem.getLine(info);
			try {
				line.open(f);
				line.start();
				byte[] buf = new byte[8192];
				int n;
				while (!cut && (n = in.read(buf)) > 0) {
					line.write(buf, 0, n);
				}
				if (cut) {
					line.flush();
				} else {
					line.drain();
				}
			} finally {
				line.close(); // never left open: a busy device would silence every later word
			}
		}
	}

	/** Raw 16-bit mono PCM as a WAV file's bytes (ElevenLabs sends raw PCM). */
	static byte[] wav(byte[] pcm, int rate) {
		java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(44 + pcm.length).order(java.nio.ByteOrder.LITTLE_ENDIAN);
		b.put("RIFF".getBytes()).putInt(36 + pcm.length).put("WAVE".getBytes());
		b.put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1).putInt(rate).putInt(rate * 2)
				.putShort((short) 2).putShort((short) 16);
		b.put("data".getBytes()).putInt(pcm.length).put(pcm);
		return b.array();
	}
}
