package com.mynx.myca500.patient_forms.dto;

import org.springframework.data.domain.Page;

import java.util.List;

public record Paginated<T>(List<T> items, long total, int currentPage, int totalPages) {

    public static <T> Paginated<T> of(Page<?> page, List<T> items) {
        return new Paginated<>(items, page.getTotalElements(), page.getNumber() + 1, page.getTotalPages());
    }
}
