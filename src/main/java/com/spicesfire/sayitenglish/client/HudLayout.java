package com.spicesfire.sayitenglish.client;

import com.spicesfire.sayitenglish.Config;

/**
 * Where the challenge panel and the teacher go on a screen of a given size: one of the presets, or wherever the
 * player dragged them (stored as a fraction of the free room, so it stays on screen at any size and GUI scale).
 * The teacher either sits next to the panel (on the side with room) or on a spot of its own.
 */
final class HudLayout {
	private HudLayout() {
	}

	/** Top-left corner of a panel of size w × h. */
	static int[] panel(Config c, int sw, int sh, int w, int h) {
		int x = 8, y = 8;
		switch (c.hudPosition) {
			case "custom" -> {
				x = Math.round(c.hudX * Math.max(0, sw - w));
				y = Math.round(c.hudY * Math.max(0, sh - h));
			}
			case "top_center" -> x = (sw - w) / 2;
			case "top_right" -> x = sw - w - 8;
			case "middle_left" -> y = (sh - h) / 2 - 20;
			case "middle_right" -> {
				x = sw - w - 8;
				y = (sh - h) / 2 - 20;
			}
			default -> {
			}
		}
		// an attached teacher on the left needs room
		if (attachedLeft(c, sw, x, w)) {
			x = Math.max(x, Teacher.WIDTH + 10);
		}
		return new int[] {Math.max(0, Math.min(x, sw - w)), Math.max(0, Math.min(y, sh - h))};
	}

	/** Does an attached teacher go to the left of the panel (no room on the right)? */
	private static boolean attachedLeft(Config c, int sw, int x, int w) {
		return !c.teacherFree && c.teacher && x + w + 8 + Teacher.WIDTH > sw;
	}

	/** Top-left corner of the teacher's face, for a panel at x, y of width w. */
	static int[] teacher(Config c, int sw, int sh, int x, int y, int w) {
		if (c.teacherFree) {
			return free(c, sw, sh);
		}
		return attachedLeft(c, sw, x, w) ? new int[] {x - Teacher.WIDTH - 6, y + 2} : new int[] {x + w + 6, y + 2};
	}

	/** The teacher's own spot, when it is not attached to the panel. */
	static int[] free(Config c, int sw, int sh) {
		return new int[] {2 + Math.round(c.teacherX * Math.max(0, sw - Teacher.WIDTH - 4)),
				2 + Math.round(c.teacherY * Math.max(0, sh - Teacher.HEIGHT - 4))};
	}
}
