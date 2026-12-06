package com.spicesfire.sayitenglish;

/**
 * Spaced review of learned words: a word comes back after 1 day, then 3 days, a week and a month (real time).
 * A miss steps one gap back; passing the month review means the word is mastered and is not asked again.
 * Reviews never take anything away.
 */
public final class Reviews {
	private Reviews() {
	}

	public static final long DAY = 86_400_000L;
	/** Days until the next review, by step. */
	public static final int[] DAYS = {1, 3, 7, 30};

	/** A word that was just learned: first review tomorrow. */
	public static Progress.Review learned(long now) {
		Progress.Review r = new Progress.Review();
		r.step = 0;
		r.due = now + DAYS[0] * DAY;
		return r;
	}

	public static boolean mastered(Progress.Review r) {
		return r.step >= DAYS.length;
	}

	public static boolean due(Progress.Review r, long now) {
		return !mastered(r) && now >= r.due;
	}

	/** Said right: the next gap is longer. Returns the days until the next review, or -1 once mastered. */
	public static int passed(Progress.Review r, long now) {
		r.step++;
		if (mastered(r)) {
			return -1;
		}
		r.due = now + DAYS[r.step] * DAY;
		return DAYS[r.step];
	}

	/** Missed: one gap back. Returns the days until it comes back. */
	public static int missed(Progress.Review r, long now) {
		r.step = Math.max(0, r.step - 1);
		r.due = now + DAYS[r.step] * DAY;
		return DAYS[r.step];
	}
}
