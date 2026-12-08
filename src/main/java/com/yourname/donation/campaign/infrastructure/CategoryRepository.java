package com.yourname.donation.campaign.infrastructure;

import com.yourname.donation.campaign.domain.Category;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    List<Category> findByActiveTrueOrderBySortOrderAscNameAsc();

    boolean existsByNameIgnoreCaseOrSlug(String name, String slug);

    boolean existsByIdAndActiveTrue(Long id);
}
