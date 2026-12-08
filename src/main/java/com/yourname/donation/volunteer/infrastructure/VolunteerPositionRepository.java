package com.yourname.donation.volunteer.infrastructure;

import com.yourname.donation.volunteer.domain.VolunteerPosition;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface VolunteerPositionRepository extends JpaRepository<VolunteerPosition, Long> {

    List<VolunteerPosition> findByCampaignIdOrderByStartTimeAsc(Long campaignId);

    /**
     * Giữ chỗ nguyên tử: chỉ tăng approved_count khi còn chỗ. 0 dòng bị ảnh hưởng nghĩa là đã đủ người
     * (spec §9.5). Đủ số lượng thì chuyển trạng thái FULL trong cùng câu lệnh.
     */
    @Modifying
    @Query(nativeQuery = true, value = """
            UPDATE volunteer_positions
            SET approved_count = approved_count + 1,
                status = CASE WHEN approved_count + 1 >= quantity THEN 'FULL' ELSE status END,
                updated_at = now()
            WHERE id = :id AND approved_count < quantity""")
    int reserveSeat(@Param("id") long id);

    @Modifying
    @Query(nativeQuery = true, value = """
            UPDATE volunteer_positions
            SET approved_count = approved_count - 1,
                status = CASE WHEN status = 'FULL' THEN 'OPEN' ELSE status END,
                updated_at = now()
            WHERE id = :id AND approved_count > 0""")
    int releaseSeat(@Param("id") long id);

    /** Đọc lại số chỗ sau khi UPDATE nguyên tử (entity trong cache có thể đã cũ). */
    @Query(nativeQuery = true, value = "SELECT approved_count FROM volunteer_positions WHERE id = :id")
    int approvedCountOf(@Param("id") long id);
}
