package com.spicesfire.sayitenglish;

import java.time.LocalDate;
import java.time.Month;

/**
 * 1.3.6: the winter season (1 December to 6 January), by the computer's own date. In it the teacher dresses as a
 * Santa-style winter teacher and snow falls on SayIt's menus; from 20 December each player is once a day asked a
 * holiday greeting in the learned language ("Happy holidays!", from 31 December "Happy New Year!") and gets a small
 * gift for it. Nothing religious: the greetings are the everyday, secular ones. Settings › Display turns it off.
 */
public final class Holiday {
	private Holiday() {
	}

	public static boolean season() {
		LocalDate d = LocalDate.now();
		return d.getMonth() == Month.DECEMBER || (d.getMonth() == Month.JANUARY && d.getDayOfMonth() <= 6);
	}

	/** The greeting sentence's stem for today ("holidays" or "new_year"), or null outside the greeting days. */
	public static String greeting() {
		LocalDate d = LocalDate.now();
		if (d.getMonth() == Month.JANUARY && d.getDayOfMonth() <= 6 || d.getMonth() == Month.DECEMBER && d.getDayOfMonth() == 31) {
			return "new_year";
		}
		if (d.getMonth() == Month.DECEMBER && d.getDayOfMonth() >= 20) {
			return "holidays";
		}
		return null;
	}

	public static boolean isGreeting(String stem) {
		return "holidays".equals(stem) || "new_year".equals(stem);
	}
}
