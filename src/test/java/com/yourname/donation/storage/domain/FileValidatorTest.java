package com.yourname.donation.storage.domain;

import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import com.yourname.donation.support.TestFiles;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FileValidatorTest {

    private static final int FIVE_MB = 5 * 1024 * 1024;

    @Test
    void detectsTypeFromContentNotFromTheFileName() {
        assertThat(FileValidator.validate(TestFiles.png(), true)).isEqualTo(FileSignature.PNG);
        assertThat(FileValidator.validate(TestFiles.jpeg(), true)).isEqualTo(FileSignature.JPEG);
        assertThat(FileValidator.validate(TestFiles.pdf(), true)).isEqualTo(FileSignature.PDF);
    }

    @Test
    void executableDisguisedAsImage_isRejected() {
        assertThatThrownBy(() -> FileValidator.validate(TestFiles.exe(), false))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_FILE));
    }

    @Test
    void htmlDisguisedAsImage_isRejected() {
        assertThatThrownBy(() -> FileValidator.validate(TestFiles.html(), true)).isInstanceOf(BusinessException.class);
    }

    @Test
    void emptyAndTinyFiles_areRejected() {
        assertThatThrownBy(() -> FileValidator.validate(new byte[0], true)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> FileValidator.validate(new byte[]{(byte) 0x89, 'P'}, true)).isInstanceOf(BusinessException.class);
    }

    @Test
    void pdfIsRejectedWhereOnlyImagesAreAllowed() {
        assertThatThrownBy(() -> FileValidator.validate(TestFiles.pdf(), false)).isInstanceOf(BusinessException.class);
    }

    @Test
    void exactly5MB_isAccepted_andOneByteMore_isRejectedAsTooLarge() {
        assertThat(FileValidator.validate(TestFiles.withHeader(TestFiles.png(), FIVE_MB), false)).isEqualTo(FileSignature.PNG);
        assertThatThrownBy(() -> FileValidator.validate(TestFiles.withHeader(TestFiles.png(), FIVE_MB + 1), false))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.FILE_TOO_LARGE));
    }

    @Test
    void sanitizeFileName_stripsDirectoriesAndControlCharacters() {
        assertThat(FileValidator.sanitizeFileName("../../etc/passwd.png")).isEqualTo("passwd.png");
        assertThat(FileValidator.sanitizeFileName("C:\\Users\\x\\anh.jpg")).isEqualTo("anh.jpg");
        assertThat(FileValidator.sanitizeFileName("a\u0000b\n.png")).isEqualTo("ab.png");
        assertThat(FileValidator.sanitizeFileName("   ")).isEqualTo("file");
        assertThat(FileValidator.sanitizeFileName(null)).isEqualTo("file");
        assertThat(FileValidator.sanitizeFileName("x".repeat(400) + ".png")).hasSize(255);
    }
}
