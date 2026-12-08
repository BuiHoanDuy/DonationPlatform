package com.yourname.donation.shared.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HtmlSanitizerTest {

    @Test
    void removesScriptsEventHandlersAndJavascriptLinks() {
        String dirty = "<p onclick=\"steal()\">Xin chào<script>alert(1)</script></p>"
                + "<a href=\"javascript:alert(1)\">bấm</a><img src=x onerror=alert(1)>";

        String clean = HtmlSanitizer.sanitize(dirty);

        assertThat(clean).doesNotContain("script", "onclick", "javascript:", "onerror", "<img");
        assertThat(clean).contains("Xin chào");
    }

    @Test
    void keepsBasicFormattingAndSafeLinks_withNofollow() {
        String clean = HtmlSanitizer.sanitize("<h2>Tiêu đề</h2><p><b>đậm</b> và <i>nghiêng</i></p><ul><li>một</li></ul>"
                + "<a href=\"https://example.com/x\">liên kết</a>");

        assertThat(clean).contains("<h2>", "<b>đậm</b>", "<ul>", "<li>", "href=\"https://example.com/x\"", "nofollow");
    }

    @Test
    void nullAndBlank_becomeEmptyString() {
        assertThat(HtmlSanitizer.sanitize(null)).isEmpty();
        assertThat(HtmlSanitizer.sanitize("   ")).isEmpty();
    }
}
