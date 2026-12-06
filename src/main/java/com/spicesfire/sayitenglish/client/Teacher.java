package com.spicesfire.sayitenglish.client;

import java.awt.image.BufferedImage;
import java.io.InputStream;

import javax.imageio.ImageIO;

import com.spicesfire.sayitenglish.Compat;
import com.spicesfire.sayitenglish.Config;
import com.spicesfire.sayitenglish.SayIt;

import net.minecraft.client.Minecraft;
//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} else {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}

/**
 * The teacher: a villager next to the challenge panel. The face is put together from the game's own villager
 * textures (always the original ones, resource packs do not change it) and drawn pixel by pixel. A right answer makes it nod
 * with green sparkles, a wrong one makes it shake its head angrily.
 */
public final class Teacher {
	private Teacher() {
	}

	private static final int W = 8, H = 11, SCALE = 3;
	/** Size on screen (the face, without its dark frame). */
	public static final int WIDTH = W * SCALE, HEIGHT = H * SCALE;
	/** Drawn by the layout screen even while the teacher is turned off. */
	static boolean preview;
	/** ARGB pixels of the face, [row][column]; null until loaded, empty array when it could not be read. */
	private static int[][] face;
	private static int[][] angry, glint;
	private static boolean happy;
	/** Saying the word slowly for the player (a speech bubble instead of a mood). */
	private static long talkingSince;
	/** The voice type the face was made for (a new type, a new face). */
	private static String madeFor = "";
	private static long moodSince;
	/** Where it was last drawn, so it stays there for its reaction after the panel is gone. */
	private static int lastX = -1, lastY;

	/** The teacher helps: says the word slowly (the bubble shows for a few seconds). */
	public static void talk() {
		talkingSince = System.currentTimeMillis();
	}

	private static boolean talking() {
		return talkingSince > 0 && System.currentTimeMillis() - talkingSince < 3500;
	}

	public static void react(boolean ok) {
		happy = ok;
		moodSince = System.currentTimeMillis();
	}

	/** Resource packs reloaded: read the textures again. */
	public static void forget() {
		face = null;
	}

	/** Is it reacting to the last answer right now (shown for a moment after the challenge)? */
	public static boolean reacting() {
		return moodSince > 0 && System.currentTimeMillis() - moodSince < 2600;
	}

	private static int[][] read(String path, int u, int v, int w, int h) {
		// the game's own texture, not a resource pack's: the stack is lowest priority first, so the first one is
		// vanilla. Packs that repaint villagers (winter, HD, cartoon) made the teacher look broken.
		var stack = Minecraft.getInstance().getResourceManager().getResourceStack(Compat.mc("textures/" + path + ".png"));
		if (stack.isEmpty()) {
			return null;
		}
		try (InputStream in = stack.get(0).open()) {
			BufferedImage img = ImageIO.read(in);
			// textures may be any multiple of their normal size (HD resource packs): sample at the normal grid
			int k = Math.max(1, img.getWidth() / (path.startsWith("entity") ? 64 : 8));
			int[][] out = new int[h][w];
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					out[y][x] = img.getRGB((u + x) * k, (v + y) * k);
				}
			}
			return out;
		} catch (Exception e) {
			return null;
		}
	}

	/** Lays the second picture over the first where it is not transparent. */
	private static void over(int[][] base, int[][] top, int dx, int dy) {
		if (top == null) {
			return;
		}
		for (int y = 0; y < top.length; y++) {
			for (int x = 0; x < top[y].length; x++) {
				if ((top[y][x] >>> 24) > 16 && y + dy < H && x + dx < W) {
					base[y + dy][x + dx] = top[y][x] | 0xFF000000;
				}
			}
		}
	}

	/** Each voice type its own villager: a librarian (woman), a farmer (man), a child, a white-bearded cleric. */
	private static String profession(String type) {
		return switch (type) {
			case "man" -> "farmer";
			case "elder" -> "cleric";
			case "child" -> null;
			default -> "librarian";
		};
	}

	/** 1.3.6: the winter look (Santa-style hat and beard) in the season, when holidays are on. */
	private static boolean winter() {
		return Config.get().holidays && com.spicesfire.sayitenglish.Holiday.season();
	}

	private static String key() {
		return Config.get().voiceType + (winter() ? "+winter" : "");
	}

	private static void load() {
		String type = Config.get().voiceType;
		madeFor = key();
		String job = profession(type);
		// head front: base villager, plains clothes, the job's clothes, then the hat layers; the nose last
		int[][] f = read("entity/villager/villager", 8, 8, W, 10);
		if (f == null) {
			face = new int[0][0];
			SayIt.LOGGER.warn("The teacher's face could not be read from the villager textures");
			return;
		}
		int[][] out = new int[H][W];
		over(out, f, 0, 0);
		over(out, read("entity/villager/type/plains", 8, 8, W, 10), 0, 0);
		if (job != null) {
			over(out, read("entity/villager/profession/" + job, 8, 8, W, 10), 0, 0);
		}
		over(out, read("entity/villager/type/plains", 40, 8, W, 10), 0, 0);
		if (job != null) {
			over(out, read("entity/villager/profession/" + job, 40, 8, W, 10), 0, 0);
		}
		over(out, read("entity/villager/villager", 26, 2, 2, 4), 3, 6);
		if (type.equals("elder")) {
			// white eyebrows and beard
			int white = 0xFFE8E8E8, grey = 0xFFC8C8C8;
			for (int c : new int[] {1, 2, 5, 6}) {
				out[3][c] = white;
				out[8][c] = grey;
				out[9][c] = white;
			}
			out[9][0] = grey;
			out[9][7] = grey;
		}
		if (winter()) {
			// 1.3.6: the winter teacher: a red hat with a white brim, a white beard around the nose
			int red = 0xFFC8202A, dark = 0xFF961820, white = 0xFFF2F2F2, grey = 0xFFD4D4DC;
			for (int c = 0; c < W; c++) {
				out[0][c] = c < 2 ? dark : red;
				out[1][c] = c == 0 ? dark : red;
				out[2][c] = (c & 1) == 0 ? white : grey;
			}
			for (int r = 7; r < H; r++) {
				for (int c = 0; c < W; c++) {
					boolean nose = (c == 3 || c == 4) && r <= 8;
					if (!nose && (r > 7 || c < 2 || c > 5)) {
						out[r][c] = ((r + c) & 1) == 0 ? white : grey;
					}
				}
			}
		}
		face = out;
		angry = read("particle/angry", 0, 0, 8, 8);
		glint = read("particle/glint", 0, 0, 8, 8);
	}

	//? if >=26.1 {
	public static void draw(GuiGraphicsExtractor g, int x, int y) {
	//?} else {
	/*public static void draw(GuiGraphics g, int x, int y) {
	*///?}
		if (!Config.get().teacher && !preview) {
			return;
		}
		if (x < 0) {
			if (lastX < 0 || !reacting()) {
				return;
			}
			x = lastX;
			y = lastY;
		}
		lastX = x;
		lastY = y;
		if (face == null || !madeFor.equals(key())) {
			load();
		}
		if (face.length == 0) {
			return;
		}
		long age = System.currentTimeMillis() - moodSince;
		boolean mood = reacting();
		// angry: shakes its head; happy: nods
		int dx = mood && !happy ? (int) Math.round(Math.sin(age / 45.0) * 2) : 0;
		int dy = mood && happy && age < 900 ? (int) Math.round(Math.abs(Math.sin(age / 110.0)) * 2) : 0;
		ClientCompat.fill(g, x - 2, y - 2, x + W * SCALE + 2, y + H * SCALE + 2, 0xD0181A26);
		// a child is a small villager with a big head: drawn smaller, at the bottom of the frame
		int scale = madeFor.startsWith("child") ? 2 : SCALE;
		x += (SCALE - scale) * W / 2;
		y += (SCALE - scale) * H;
		if (talking()) {
			// talking: the head bobs a little with the words
			dy = (int) Math.round(Math.sin((System.currentTimeMillis() - talkingSince) / 90.0));
		}
		for (int r = 0; r < H; r++) {
			for (int c = 0; c < W; c++) {
				int px = face[r][c];
				if ((px >>> 24) == 0) {
					continue;
				}
				if (mood && !happy) {
					// red in the face
					int red = Math.min(255, ((px >> 16) & 0xFF) + 60);
					px = (px & 0xFF00FFFF) | (red << 16);
				}
				int sx = x + dx + c * scale, sy = y + dy + r * scale;
				ClientCompat.fill(g, sx, sy, sx + scale, sy + scale, px | 0xFF000000);
			}
		}
		if (madeFor.endsWith("+winter")) {
			// the hat's white pompom, hanging over the side of the frame
			ClientCompat.fill(g, x + dx + W * scale - 1, y + dy - 3, x + dx + W * scale + 4, y + dy + 2, 0xFFF2F2F2);
		}
		if (talking()) {
			// a little speech bubble with three dots that come one by one
			int bx = lastX + W * SCALE - 4, by = lastY - 12;
			ClientCompat.fill(g, bx, by, bx + 18, by + 9, 0xFFF4F4F4);
			ClientCompat.fill(g, bx + 2, by + 9, bx + 5, by + 11, 0xFFF4F4F4);
			int dots = (int) ((System.currentTimeMillis() - talkingSince) / 300 % 4);
			for (int i = 0; i < Math.min(3, dots); i++) {
				ClientCompat.fill(g, bx + 3 + i * 5, by + 4, bx + 5 + i * 5, by + 6, 0xFF303040);
			}
		}
		if (mood) {
			int[][] icon = happy ? glint : angry;
			if (icon != null) {
				float up = Math.min(1f, age / 600f) * 6;
				int ix = x + W * SCALE - 6, iy = y - 8 - (int) up;
				for (int r = 0; r < 8; r++) {
					for (int c = 0; c < 8; c++) {
						int px = icon[r][c];
						if ((px >>> 24) > 16) {
							ClientCompat.fill(g, ix + c * 2 - 4, iy + r * 2 - 4, ix + c * 2 - 2, iy + r * 2 - 2,
									happy ? 0xFF5BE37D : (px | 0xFF000000));
						}
					}
				}
			}
		}
	}
}
