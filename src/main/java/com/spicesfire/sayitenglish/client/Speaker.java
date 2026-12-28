package com.spicesfire.sayitenglish.client;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import com.spicesfire.sayitenglish.SayIt;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Reads a word aloud with the computer's own voices, so nothing is downloaded and it works offline:
 * Windows speech voices (the same ones Narrator uses), macOS {@code say}, and {@code espeak-ng} / {@code spd-say}
 * on Linux. If the system has no voice for the language, the player is told how to add one.
 *
 * <p>While a word is being read (and a moment after) the microphone's guesses are ignored, so the computer
 * cannot answer the challenge for the player.
 */
public final class Speaker {
	private Speaker() {
	}

	private static volatile boolean speaking;
	private static volatile long quietUntil;
	/**
	 * 1.3.13: is the line being read a question's own word? And a question's word that came while something else was
	 * being read ({text, language}): it is read right after, so a listening question is never left silent and the
	 * teacher never says an older word (a held item, a sentence) over the new question.
	 */
	private static volatile boolean questionNow;
	private static volatile String[] queued;
	/** 1.3.13: the last line read to its end, and how many lines a new question stopped (for the test world). */
	public static volatile String lastRead = "";
	public static volatile int cutCount;
	private static volatile String macVoices;

	/** Installed voices per language code, filled in the background by {@link #loadVoices}. */
	private static final java.util.Map<String, List<String>> VOICES = new java.util.concurrent.ConcurrentHashMap<>();

	/** The voices found for a language so far (empty while still looking, or on Linux). */
	public static List<String> voices(String language) {
		return VOICES.getOrDefault(language, List.of());
	}

	/** Looks up the installed voices of a language once, on a background thread, then runs {@code done} on the game thread. */
	public static void loadVoices(String language, Runnable done) {
		if (VOICES.containsKey(language)) {
			done.run();
			return;
		}
		Thread t = new Thread(() -> {
			List<String> found = new ArrayList<>();
			try {
				String tag = tag(language);
				if (os().equals("windows")) {
					ProcessBuilder pb = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy",
							"Bypass", "-Command", "-");
					pb.environment().put("SAYIT_LANG", tag);
					pb.redirectErrorStream(true);
					Process p = pb.start();
					p.getOutputStream().write(String.join("\n",
							"try { [Console]::OutputEncoding = [System.Text.Encoding]::UTF8 } catch {}",
							"[void][Windows.Media.SpeechSynthesis.SpeechSynthesizer, Windows.Media.SpeechSynthesis, ContentType = WindowsRuntime]",
							"[Windows.Media.SpeechSynthesis.SpeechSynthesizer]::AllVoices | Where-Object { $_.Language -like ($env:SAYIT_LANG + '*') } | ForEach-Object { 'VOICE:' + $_.DisplayName }",
							// 1.3.7: the "Desktop" voices of a language pack (Microsoft Haruka Desktop…) are only seen by SAPI
							"try { Add-Type -AssemblyName System.Speech; (New-Object System.Speech.Synthesis.SpeechSynthesizer).GetInstalledVoices() | Where-Object { $_.Enabled -and $_.VoiceInfo.Culture.Name -like ($env:SAYIT_LANG + '*') } | ForEach-Object { 'VOICE:' + $_.VoiceInfo.Name } } catch {}")
							.getBytes(StandardCharsets.UTF_8));
					p.getOutputStream().close();
					String out = read(p);
					p.waitFor(20, TimeUnit.SECONDS);
					for (String line : out.split("\n")) {
						String v = line.startsWith("VOICE:") ? line.substring(6).trim() : "";
						if (!v.isEmpty() && !found.contains(v)) {
							found.add(v);
						}
					}
				} else if (os().equals("mac")) {
					found.addAll(macVoicesFor(tag));
				}
			} catch (Exception e) {
				SayIt.LOGGER.warn("Could not list the voices: {}", e.toString());
			}
			VOICES.put(language, found);
			Minecraft.getInstance().execute(done);
		}, "sayitenglish-voices");
		t.setDaemon(true);
		t.start();
	}

	/** The voice the player picked for this language, or "" for the first one found. */
	private static String chosen(String language) {
		String v = com.spicesfire.sayitenglish.Config.get().voices.get(language);
		return v == null ? "" : v;
	}

	/**
	 * 1.3.7: why the last word could not be read (null when it was read). The voice screen shows it, because the
	 * chat message is hidden while a screen is open.
	 */
	public static volatile Component lastProblem;

	/** Is a word being read right now (or was it just read)? */
	public static boolean busy() {
		return speaking || Echo.playing || System.currentTimeMillis() < quietUntil;
	}

	/** Reads the text in the language ({@link com.spicesfire.sayitenglish.Languages} code) on a background thread. */
	public static void say(String text, String language) {
		say(text, language, false);
	}

	/** The same, slowly (the slow-listen key, or a second click on a dictionary word). */
	public static void say(String text, String language, boolean slow) {
		sayWith(text, language, slow, chosen(language));
	}

	/** Reads with a given voice ("" = the first one of the language): the voice button tries a voice before saving it. */
	public static void sayWith(String text, String language, boolean slow, String voice) {
		speak(text, language, slow, voice, false);
	}

	/** Languages this computer could not read last time, and the ones the player was already told about. */
	private static final java.util.Set<String> SILENT = java.util.concurrent.ConcurrentHashMap.newKeySet(),
			TOLD = java.util.concurrent.ConcurrentHashMap.newKeySet();

	/** 1.3.9: was there no voice for this language the last time something was read? */
	public static boolean silent(String language) {
		return SILENT.contains(language);
	}

	/** 1.3.9: a question reads its word by itself: "no voice" is told once per language, not at every question. */
	public static void sayQuestion(String text, String language) {
		speak(text, language, false, chosen(language), true);
	}

	/** 1.3.13: a new question starts: whatever else the teacher is saying stops (it is about something older). */
	static void newQuestion() {
		synchronized (LOCK) {
			queued = null;
			if (speaking && !questionNow) {
				WavPlayer.cut = true;
			}
		}
	}

	/** 1.3.13: speaking, questionNow, queued and WavPlayer.cut change together, under this lock. */
	private static final Object LOCK = new Object();

	private static void speak(String text, String language, boolean slow, String voice, boolean question) {
		if (text == null || text.isBlank()) {
			return;
		}
		synchronized (LOCK) {
			if (speaking) {
				if (question) {
					queued = new String[] {text, language};
					if (!questionNow) {
						WavPlayer.cut = true;
					}
				}
				return;
			}
			speaking = true;
			questionNow = question;
			WavPlayer.cut = false;
		}
		Thread t = new Thread(() -> {
			String result;
			try {
				result = run(text, language, slow, voice == null ? "" : voice);
				if (WavPlayer.cut) {
					cutCount++;
				} else if (result.isEmpty()) {
					lastRead = text;
				}
			} catch (Throwable e) {
				SayIt.LOGGER.warn("Could not read the word aloud: {}", e.toString());
				result = "error";
			} finally {
				String[] next;
				synchronized (LOCK) {
					// cut is cleared here: left set, it silenced the next sound (the player's own echo) as well
					questionNow = false;
					next = queued;
					queued = null;
					WavPlayer.cut = false;
					quietUntil = System.currentTimeMillis() + 900; // room echo
					speaking = false;
				}
				if (next != null) {
					// still the question on screen? then its word is read now
					Minecraft.getInstance().execute(() -> {
						if (ChallengeSession.current != null && ChallengeSession.prompt != null && next[0].equals(ChallengeSession.prompt.target())) {
							sayQuestion(next[0], next[1]);
						}
					});
				}
			}
			lastProblem = null;
			if (result.isEmpty()) {
				SILENT.remove(language);
			} else {
				SILENT.add(language);
			}
			if (!result.isEmpty()) {
				// Cantonese: Piper has no voice, and Windows lists it under its own name (Chinese, Hong Kong)
				String key = !result.equals("novoice") ? "sayitenglish.tts.failed"
						: language.equals("yue") && os().equals("windows") ? "sayitenglish.tts.no_voice_yue.windows"
						: "sayitenglish.tts.no_voice." + os();
				Component note = Component.translatable(key, Component.translatable("sayitenglish.lang." + language));
				lastProblem = note;
				Minecraft mc = Minecraft.getInstance();
				boolean tell = TOLD.add(language) || !question;
				mc.execute(() -> {
					if (tell) {
						SayItClient.message(note, false);
					}
					ChallengeSession.noVoice(language);
				});
			}
		}, "sayitenglish-speaker");
		t.setDaemon(true);
		t.start();
	}

	private static String os() {
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		return os.contains("win") ? "windows" : os.contains("mac") ? "mac" : "linux";
	}

	/** The voice tag of a language: Norwegian voices are "nb". */
	private static String tag(String language) {
		return language.equals("no") ? "nb" : language.equals("yue") ? "zh-HK" : language.equals("zh-TW") ? "zh-TW" : language;
	}

	/** "" when it was read, "novoice" when there is no voice for the language, anything else on failure. */
	private static String run(String text, String language, boolean slow, String voice) throws Exception {
		String engine = com.spicesfire.sayitenglish.Config.get().ttsEngine;
		if (engine.equals("elevenlabs")) {
			String r = ElevenLabs.say(text, language, slow);
			if (r.isEmpty()) {
				return "";
			}
			warnOnce("eleven_" + r);
		} else if (engine.equals("piper") && Piper.supports(language)) {
			try {
				if (Piper.say(text, language, slow).isEmpty()) {
					return "";
				}
			} catch (Exception | LinkageError e) {
				SayIt.LOGGER.warn("The built-in voice failed, the computer's voice reads: {}", e.toString());
			}
		}
		String r = system(text, language, slow, voice);
		// 1.3.7: no computer voice for this language: the built-in voice is offered too (the note still says why
		// it was silent, so it is never quiet without a reason)
		if (r.equals("novoice")) {
			Piper.offer(language);
		}
		return r;
	}

	/** One chat note per problem and game start (no ElevenLabs key, a wrong key, the free characters used up). */
	private static final java.util.Set<String> WARNED = java.util.concurrent.ConcurrentHashMap.newKeySet();

	private static void warnOnce(String what) {
		if (!what.equals("eleven_error") && WARNED.add(what)) {
			Minecraft.getInstance().execute(() -> SayItClient.message(Component.translatable("sayitenglish.tts." + what), false));
		}
	}

	/** The computer's own voices. */
	private static String system(String text, String language, boolean slow, String voice) throws Exception {
		return switch (os()) {
			case "windows" -> windows(text, tag(language), voice, slow);
			case "mac" -> mac(text, tag(language), voice, slow);
			default -> linux(text, tag(language), slow);
		};
	}

	/**
	 * Windows: the WinRT speech synthesizer (it sees the voices added in Settings › Time & language › Speech), and
	 * since 1.3.7 also the classic SAPI voices (the "Desktop" voices of a language pack, like Microsoft Haruka
	 * Desktop, which WinRT does not list). The word is saved to a WAV and played by Java. The text goes in through an
	 * environment variable, so nothing in it can break the script, and a stuck PowerShell is stopped after 30 s.
	 */
	private static String windows(String text, String tag, String chosen, boolean slow) throws Exception {
		Path wav = Files.createTempFile("sayit-voice", ".wav");
		Path log = Files.createTempFile("sayit-voice", ".txt");
		String script = String.join("\n",
				"$ErrorActionPreference = 'Stop'",
				"$ProgressPreference = 'SilentlyContinue'",
				"try { [Console]::OutputEncoding = [System.Text.Encoding]::UTF8 } catch {}",
				"$done = $false",
				"try {",
				"  Add-Type -AssemblyName System.Runtime.WindowsRuntime",
				"  $asTask = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]",
				"  [void][Windows.Media.SpeechSynthesis.SpeechSynthesizer, Windows.Media.SpeechSynthesis, ContentType = WindowsRuntime]",
				"  $all = @([Windows.Media.SpeechSynthesis.SpeechSynthesizer]::AllVoices | Where-Object { $_.Language -like ($env:SAYIT_LANG + '*') })",
				"  $voice = $all | Where-Object { $_.DisplayName -eq $env:SAYIT_VOICE } | Select-Object -First 1",
				// a picked SAPI voice is left to the SAPI part below; otherwise the first fitting WinRT voice reads
				"  $sapiPick = $false",
				"  if (-not $voice -and $env:SAYIT_VOICE -ne '') { try { Add-Type -AssemblyName System.Speech; $sapiPick = @((New-Object System.Speech.Synthesis.SpeechSynthesizer).GetInstalledVoices() | Where-Object { $_.VoiceInfo.Name -eq $env:SAYIT_VOICE -and $_.VoiceInfo.Culture.Name -like ($env:SAYIT_LANG + '*') }).Count -gt 0 } catch {} }",
				"  if (-not $voice -and -not $sapiPick) { $voice = $all | Where-Object { [string]$_.Gender -eq $env:SAYIT_GENDER } | Select-Object -First 1 }",
				"  if (-not $voice -and -not $sapiPick) { $voice = $all | Select-Object -First 1 }",
				"  if ($voice) {",
				"    $s = New-Object Windows.Media.SpeechSynthesis.SpeechSynthesizer",
				"    $s.Voice = $voice",
				"    try { $s.Options.SpeakingRate = [double]$env:SAYIT_RATE } catch {}",
				"    try { $s.Options.AudioPitch = [double]$env:SAYIT_PITCH } catch {}",
				"    $task = $asTask.MakeGenericMethod([Windows.Media.SpeechSynthesis.SpeechSynthesisStream]).Invoke($null, @($s.SynthesizeTextToStreamAsync($env:SAYIT_TEXT)))",
				"    [void]$task.Wait(20000)",
				"    $in = [System.IO.WindowsRuntimeStreamExtensions]::AsStreamForRead($task.Result)",
				"    $out = [System.IO.File]::Create($env:SAYIT_WAV)",
				"    $in.CopyTo($out); $out.Close()",
				"    'VOICE:' + $voice.DisplayName",
				"    $done = $true",
				"  }",
				"} catch { 'WINRT:' + $_.Exception.Message }",
				"if (-not $done) {",
				"  try {",
				"    Add-Type -AssemblyName System.Speech",
				"    $sp = New-Object System.Speech.Synthesis.SpeechSynthesizer",
				"    $list = @($sp.GetInstalledVoices() | Where-Object { $_.Enabled -and $_.VoiceInfo.Culture.Name -like ($env:SAYIT_LANG + '*') })",
				"    $v = $list | Where-Object { $_.VoiceInfo.Name -eq $env:SAYIT_VOICE } | Select-Object -First 1",
				"    if (-not $v) { $v = $list | Where-Object { [string]$_.VoiceInfo.Gender -eq $env:SAYIT_GENDER } | Select-Object -First 1 }",
				"    if (-not $v) { $v = $list | Select-Object -First 1 }",
				"    if ($v) {",
				"      $sp.SelectVoice($v.VoiceInfo.Name)",
				"      $sp.Rate = [int]$env:SAYIT_SAPI_RATE",
				"      $sp.SetOutputToWaveFile($env:SAYIT_WAV)",
				"      $sp.Speak($env:SAYIT_TEXT)",
				"      $sp.SetOutputToNull(); $sp.Dispose()",
				"      'VOICE:' + $v.VoiceInfo.Name",
				"      $done = $true",
				"    }",
				"  } catch { 'SAPI:' + $_.Exception.Message }",
				"}",
				"if ($done) { 'OK' } else { 'NOVOICE' }");
		Process p = null;
		try {
			// a script with blocks over several lines must not go in through "-Command -" (read line by line)
			String encoded = java.util.Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
			ProcessBuilder pb = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy",
					"Bypass", "-EncodedCommand", encoded);
			pb.environment().put("SAYIT_TEXT", text);
			pb.environment().put("SAYIT_LANG", tag);
			pb.environment().put("SAYIT_VOICE", chosen);
			String type = com.spicesfire.sayitenglish.Config.get().voiceType;
			pb.environment().put("SAYIT_GENDER", type.equals("woman") || type.equals("child") ? "Female" : "Male");
			pb.environment().put("SAYIT_PITCH", type.equals("child") ? "1.6" : type.equals("elder") ? "0.75" : "1.0");
			double rate = (slow ? 0.5 : 0.85) * (type.equals("elder") ? 0.85 : 1.0);
			pb.environment().put("SAYIT_RATE", String.format(java.util.Locale.ROOT, "%.2f", rate));
			pb.environment().put("SAYIT_SAPI_RATE", slow ? "-5" : type.equals("elder") ? "-3" : "-1");
			pb.environment().put("SAYIT_WAV", wav.toString());
			pb.redirectErrorStream(true);
			pb.redirectOutput(log.toFile());
			p = pb.start();
			p.getOutputStream().close();
			if (!p.waitFor(30, TimeUnit.SECONDS)) {
				SayIt.LOGGER.warn("Windows speech did not finish in 30 s and was stopped");
				return "error";
			}
			// decoded leniently: a localised Windows error text must not break the reading
			String out = new String(Files.readAllBytes(log), StandardCharsets.UTF_8);
			if (out.contains("NOVOICE")) {
				SayIt.LOGGER.info("Windows speech: no '{}' voice found ({})", tag, out.replace('\n', ' ').trim());
				return "novoice";
			}
			if (!out.contains("OK") || Files.size(wav) < 100) {
				SayIt.LOGGER.warn("Windows speech: {}", out.trim());
				return "error";
			}
			WavPlayer.play(wav);
			return "";
		} finally {
			if (p != null && p.isAlive()) {
				p.destroyForcibly();
			}
			Files.deleteIfExists(wav);
			Files.deleteIfExists(log);
		}
	}

	/** macOS: {@code say} with the first voice of the language ({@code say -v ?} lists "Anna  de_DE  # …"). */
	private static String mac(String text, String tag, String chosen, boolean slow) throws Exception {
		List<String> all = macVoicesFor(tag);
		if (all.isEmpty()) {
			return "novoice";
		}
		String voice = all.contains(chosen) ? chosen : all.get(0);
		Process p = new ProcessBuilder("say", "-v", voice, "-r", slow ? "90" : "150", text).redirectErrorStream(true)
				.redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
		if (!p.waitFor(30, TimeUnit.SECONDS)) {
			p.destroyForcibly();
			return "error";
		}
		return p.exitValue() == 0 ? "" : "error";
	}

	/** The macOS voices of a language ({@code say -v ?} lists "Anna  de_DE  # …"). */
	private static synchronized List<String> macVoicesFor(String tag) throws Exception {
		if (macVoices == null) {
			Process p = new ProcessBuilder("say", "-v", "?").redirectErrorStream(true).start();
			macVoices = read(p);
			p.waitFor(10, TimeUnit.SECONDS);
		}
		List<String> out = new ArrayList<>();
		for (String line : macVoices.split("\n")) {
			int hash = line.indexOf('#');
			String head = (hash < 0 ? line : line.substring(0, hash)).trim();
			int sp = head.lastIndexOf(' ');
			if (sp > 0) {
				String locale = head.substring(sp + 1).toLowerCase(Locale.ROOT);
				if (locale.startsWith(tag + "_") || locale.startsWith(tag + "-")) {
					out.add(head.substring(0, sp).trim());
				}
			}
		}
		return out;
	}

	/** Linux: espeak-ng (or espeak), else speech-dispatcher. None installed = no voice. */
	private static String linux(String text, String tag, boolean slow) throws Exception {
		List<List<String>> tries = new ArrayList<>();
		String speed = slow ? "80" : "140";
		String type = com.spicesfire.sayitenglish.Config.get().voiceType;
		String variant = tag + (type.equals("woman") || type.equals("child") ? "+f3" : "+m3");
		String pitch = type.equals("child") ? "85" : type.equals("elder") ? "25" : "50";
		tries.add(List.of("espeak-ng", "-v", variant, "-s", speed, "-p", pitch, text));
		tries.add(List.of("espeak", "-v", variant, "-s", speed, "-p", pitch, text));
		tries.add(List.of("spd-say", "-w", "-l", tag, "-r", slow ? "-50" : "0", text));
		for (List<String> cmd : tries) {
			try {
				Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
				read(p);
				if (!p.waitFor(30, TimeUnit.SECONDS)) {
					p.destroyForcibly();
					return "error";
				}
				if (p.exitValue() == 0) {
					return "";
				}
			} catch (java.io.IOException notInstalled) {
				// try the next one
			}
		}
		return "novoice";
	}

	private static String read(Process p) throws java.io.IOException {
		StringBuilder b = new StringBuilder();
		try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
			String line;
			while ((line = r.readLine()) != null) {
				b.append(line).append('\n');
			}
		}
		return b.toString();
	}
}
