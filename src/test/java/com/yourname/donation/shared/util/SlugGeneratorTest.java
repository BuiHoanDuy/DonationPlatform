package com.yourname.donation.shared.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SlugGeneratorTest {

    @Test
    void slugify_removesVietnameseDiacritics_andHandlesDWithStroke() {
        assertThat(SlugGenerator.slugify("Xây trường tiểu học Đồng Văn!")).isEqualTo("xay-truong-tieu-hoc-dong-van");
        assertThat(SlugGenerator.slugify("  Thiên tai / Bão lũ  ")).isEqualTo("thien-tai-bao-lu");
    }

    @Test
    void slugify_symbolsOnlyOrEmpty_fallsBackToADefault() {
        assertThat(SlugGenerator.slugify("!!!")).isEqualTo("chien-dich");
        assertThat(SlugGenerator.slugify(null)).isEqualTo("chien-dich");
    }

    @Test
    void generate_appendsARandomSuffix_soTwoSameTitlesDiffer() {
        String a = SlugGenerator.generate("Xây trường");
        String b = SlugGenerator.generate("Xây trường");
        assertThat(a).matches("^xay-truong-[a-z0-9]{6}$");
        assertThat(a).isNotEqualTo(b);
    }

    @Test
    void generate_keepsTheWholeSlugWithin250Characters() {
        assertThat(SlugGenerator.generate("a".repeat(1000)).length()).isLessThanOrEqualTo(250);
    }
}
