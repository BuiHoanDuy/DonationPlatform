package com.yourname.donation.campaign.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "categories")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Category {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String slug;

    private String description;
    private String icon;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    public static Category create(String name, String slug, String description, String icon, int sortOrder) {
        Category category = new Category();
        category.name = name;
        category.slug = slug;
        category.description = description;
        category.icon = icon;
        category.sortOrder = sortOrder;
        return category;
    }

    public void update(String name, String slug, String description, String icon, int sortOrder, boolean active) {
        this.name = name;
        this.slug = slug;
        this.description = description;
        this.icon = icon;
        this.sortOrder = sortOrder;
        this.active = active;
    }

    public void deactivate() {
        this.active = false;
    }
}
