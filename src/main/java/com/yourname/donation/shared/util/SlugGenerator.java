package com.yourname.donation.shared.util;

import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Locale;

/** Tạo slug thân thiện URL từ tiếng Việt: "Xây trường" -> "xay-truong". */
public final class SlugGenerator {

    private static final String FALLBACK = "chien-dich";
    private static final String ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789";
    private static final int SUFFIX_LENGTH = 6;
    private static final int MAX_LENGTH = 250;
    private static final SecureRandom RANDOM = new SecureRandom();

    private SlugGenerator() {
    }

    public static String slugify(String text) {
        if (text == null) {
            return FALLBACK;
        }
        String ascii = Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replace('đ', 'd').replace('Đ', 'D')
                .toLowerCase(Locale.ROOT);
        String slug = ascii.replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return slug.isEmpty() ? FALLBACK : slug;
    }

    /** slug + hậu tố ngẫu nhiên 6 ký tự để hai chiến dịch trùng tiêu đề vẫn có URL khác nhau. */
    public static String generate(String title) {
        String base = slugify(title);
        int maxBase = MAX_LENGTH - SUFFIX_LENGTH - 1;
        if (base.length() > maxBase) {
            base = base.substring(0, maxBase).replaceAll("-+$", "");
        }
        StringBuilder suffix = new StringBuilder();
        for (int i = 0; i < SUFFIX_LENGTH; i++) {
            suffix.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return base + "-" + suffix;
    }
}
