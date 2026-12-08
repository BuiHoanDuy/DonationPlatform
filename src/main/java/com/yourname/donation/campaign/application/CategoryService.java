package com.yourname.donation.campaign.application;

import com.yourname.donation.campaign.application.CampaignViews.CategoryView;
import com.yourname.donation.campaign.domain.Category;
import com.yourname.donation.campaign.infrastructure.CategoryRepository;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import com.yourname.donation.shared.util.SlugGenerator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** CP-13: danh mục chiến dịch. Danh mục không xóa cứng (chiến dịch đang tham chiếu), chỉ ngừng sử dụng. */
@Service
public class CategoryService {

    private final CategoryRepository categories;

    public CategoryService(CategoryRepository categories) {
        this.categories = categories;
    }

    @org.springframework.cache.annotation.Cacheable("categories")
    @Transactional(readOnly = true)
    public List<CategoryView> listActive() {
        return categories.findByActiveTrueOrderBySortOrderAscNameAsc().stream().map(CategoryService::view).toList();
    }

    @org.springframework.cache.annotation.CacheEvict(value = "categories", allEntries = true)
    @Transactional
    public CategoryView create(String name, String description, String icon, int sortOrder) {
        String slug = SlugGenerator.slugify(name);
        if (categories.existsByNameIgnoreCaseOrSlug(name.trim(), slug)) {
            throw new BusinessException(ErrorCode.DUPLICATE_RESOURCE, "Danh mục đã tồn tại");
        }
        return view(categories.save(Category.create(name.trim(), slug, description, icon, sortOrder)));
    }

    @org.springframework.cache.annotation.CacheEvict(value = "categories", allEntries = true)
    @Transactional
    public CategoryView update(long id, String name, String description, String icon, int sortOrder, boolean active) {
        Category category = categories.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        String slug = SlugGenerator.slugify(name);
        boolean clash = categories.findAll().stream().anyMatch(other -> !other.getId().equals(id)
                && (other.getName().equalsIgnoreCase(name.trim()) || other.getSlug().equals(slug)));
        if (clash) {
            throw new BusinessException(ErrorCode.DUPLICATE_RESOURCE, "Danh mục đã tồn tại");
        }
        category.update(name.trim(), slug, description, icon, sortOrder, active);
        return view(category);
    }

    @org.springframework.cache.annotation.CacheEvict(value = "categories", allEntries = true)
    @Transactional
    public void deactivate(long id) {
        categories.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND)).deactivate();
    }

    private static CategoryView view(Category c) {
        return new CategoryView(c.getId(), c.getName(), c.getSlug(), c.getDescription(), c.getIcon(), c.getSortOrder(),
                c.isActive());
    }
}
