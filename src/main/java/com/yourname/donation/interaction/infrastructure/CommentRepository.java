package com.yourname.donation.interaction.infrastructure;

import com.yourname.donation.interaction.domain.Comment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface CommentRepository extends JpaRepository<Comment, Long> {

    Page<Comment> findByCampaignIdAndParentIdIsNullAndDeletedAtIsNull(Long campaignId, Pageable pageable);

    List<Comment> findByParentIdInAndDeletedAtIsNullOrderByCreatedAtAsc(Collection<Long> parentIds);

    /** Dùng cho giới hạn tốc độ bình luận (BR-IN-1): số bình luận của người dùng trong khoảng thời gian gần đây. */
    long countByUserIdAndCreatedAtAfter(Long userId, Instant since);
}
