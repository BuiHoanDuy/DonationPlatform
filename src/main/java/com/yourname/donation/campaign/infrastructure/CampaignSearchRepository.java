package com.yourname.donation.campaign.infrastructure;

import com.yourname.donation.campaign.CampaignSort;
import com.yourname.donation.campaign.CampaignStatus;
import com.yourname.donation.campaign.CampaignType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Tìm kiếm công khai: full-text search tiếng Việt không dấu bằng tsvector + unaccent (search_vector do trigger ở DB cập nhật),
 * kèm lọc và sắp xếp. Chỉ trả về id theo đúng thứ tự; entity được nạp lại bằng JPA.
 */
@Repository
public class CampaignSearchRepository {

    public record Criteria(String keyword, Long categoryId, String province, CampaignStatus status, CampaignType type,
                           CampaignSort sort, Set<CampaignStatus> visibleStatuses) {
    }

    @PersistenceContext
    private EntityManager em;

    public PageImpl<Long> searchIds(Criteria criteria, Pageable pageable) {
        Map<String, Object> params = new HashMap<>();
        List<String> where = new ArrayList<>();
        where.add("c.deleted_at IS NULL");
        where.add("c.status IN (:statuses)");
        params.put("statuses", (criteria.status() != null ? Set.of(criteria.status()) : criteria.visibleStatuses())
                .stream().map(Enum::name).collect(Collectors.toList()));
        if (criteria.keyword() != null && !criteria.keyword().isBlank()) {
            where.add("c.search_vector @@ plainto_tsquery('simple', unaccent(:keyword))");
            params.put("keyword", criteria.keyword().trim());
        }
        if (criteria.categoryId() != null) {
            where.add("c.category_id = :categoryId");
            params.put("categoryId", criteria.categoryId());
        }
        if (criteria.province() != null && !criteria.province().isBlank()) {
            where.add("unaccent(lower(c.province)) = unaccent(lower(:province))");
            params.put("province", criteria.province().trim());
        }
        if (criteria.type() != null) {
            where.add("c.type = :type");
            params.put("type", criteria.type().name());
        }
        String whereClause = String.join(" AND ", where);

        Query count = em.createNativeQuery("SELECT count(*) FROM campaigns c WHERE " + whereClause);
        params.forEach(count::setParameter);
        long total = ((Number) count.getSingleResult()).longValue();

        Query page = em.createNativeQuery("SELECT c.id FROM campaigns c WHERE " + whereClause
                + " ORDER BY " + criteria.sort().orderBy());
        params.forEach(page::setParameter);
        page.setFirstResult((int) pageable.getOffset());
        page.setMaxResults(pageable.getPageSize());
        @SuppressWarnings("unchecked")
        List<Number> rows = page.getResultList();
        return new PageImpl<>(rows.stream().map(Number::longValue).toList(), pageable, total);
    }
}
