package com.club.hud;

/**
 * Число и цвет «Здоровья цели» по здоровью существа — без игры, общий код обеих версий.
 * Число — здоровье, округлённое вверх (13,5 — «14», 0,5 — «1»); поглощение (золотые сердца) не входит.
 * Цвет — от наибольшего здоровья: больше половины — зелёный, больше четверти — жёлтый, иначе красный.
 * Сравнивается показанное число: у моба с 40 HP «21» зелёное, «20» жёлтое.
 */
public record HealthLabel(int value, int color) {
	public static final int GREEN = 0xFF55FF55;
	public static final int YELLOW = 0xFFFFFF55;
	public static final int RED = 0xFFFF5555;

	/** Что показать, или {@code null}: здоровье 0 и меньше (умер или сервер не прислал) — числа нет. */
	public static HealthLabel of(float health, float maxHealth) {
		if (!(health > 0)) {
			return null;
		}
		int value = ceil(health);
		int color = value * 2L > maxHealth ? GREEN : value * 4L > maxHealth ? YELLOW : RED;
		return new HealthLabel(value, color);
	}

	/** Округление вверх, как Mth.ceil в игре. */
	static int ceil(float value) {
		int whole = (int) value;
		return value > whole && whole < Integer.MAX_VALUE ? whole + 1 : whole;
	}
}
