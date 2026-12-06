package com.spicesfire.sayitenglish.client;

import java.nio.ByteBuffer;

import org.lwjgl.BufferUtils;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.ALC11;

/**
 * The microphone through OpenAL capture, for where Java's own sound API has none: Java launchers on phones
 * (Pojav, Zalith, FoldCraft …) run Minecraft's OpenAL with an Android backend, but javax.sound has no recording
 * line there. Minecraft has already set OpenAL up for its sounds, so only a capture device is opened here.
 *
 * <p>Only the reader thread touches the device: {@link #stop()} just asks it to finish, and the thread closes
 * the device itself ({@link #release()}), so it is never freed in the middle of a read.
 */
final class OpenAlMicrophone implements Microphone.Source {
	private static final int SAMPLES = 1600; // 100 ms at 16 kHz
	private final long device;
	private final ByteBuffer buffer = BufferUtils.createByteBuffer(SAMPLES * 2);
	private volatile boolean running = true;

	private OpenAlMicrophone(long device) {
		this.device = device;
	}

	/** The capture devices OpenAL knows (phones: often a single one); empty when it cannot tell. */
	static java.util.List<String> devices() {
		try {
			java.util.List<String> list = org.lwjgl.openal.ALUtil.getStringList(0L, ALC11.ALC_CAPTURE_DEVICE_SPECIFIER);
			return list == null ? java.util.List.of() : list;
		} catch (Throwable e) {
			return java.util.List.of();
		}
	}

	/** Opens and starts the default capture device; null if OpenAL has none (or is not usable). */
	static OpenAlMicrophone open() {
		return open("");
	}

	/**
	 * Opens the named capture device (empty = the default). If the chosen one does not open, the default is tried,
	 * so a renamed or unplugged device never leaves the player without a microphone.
	 */
	static OpenAlMicrophone open(String name) {
		try {
			// a second of buffer: the reader drains it every 100 ms
			long d = 0;
			if (name != null && !name.isBlank() && devices().contains(name)) {
				d = ALC11.alcCaptureOpenDevice(name, 16000, AL10.AL_FORMAT_MONO16, 16000);
				if (d == 0) {
					com.spicesfire.sayitenglish.SayIt.LOGGER.warn("OpenAL microphone {} did not open, using the default", name);
				}
			}
			if (d == 0) {
				d = ALC11.alcCaptureOpenDevice((CharSequence) null, 16000, AL10.AL_FORMAT_MONO16, 16000);
			}
			if (d == 0) {
				return null;
			}
			ALC11.alcCaptureStart(d);
			return new OpenAlMicrophone(d);
		} catch (Throwable e) { // no ALC capabilities / a missing function on an odd OpenAL build
			com.spicesfire.sayitenglish.SayIt.LOGGER.warn("OpenAL capture unavailable: {}", e.toString());
			return null;
		}
	}

	@Override
	public int read(byte[] chunk) {
		while (running) {
			int ready = ALC10.alcGetInteger(device, ALC11.ALC_CAPTURE_SAMPLES);
			if (ready >= SAMPLES) {
				buffer.clear();
				ALC11.alcCaptureSamples(device, buffer, SAMPLES);
				int n = Math.min(chunk.length, SAMPLES * 2);
				buffer.get(chunk, 0, n);
				return n;
			}
			try {
				Thread.sleep(20);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return -1;
			}
		}
		return -1;
	}

	@Override
	public boolean running() {
		return running;
	}

	@Override
	public void stop() {
		running = false;
	}

	@Override
	public void release() {
		ALC11.alcCaptureStop(device);
		ALC11.alcCaptureCloseDevice(device);
	}
}
