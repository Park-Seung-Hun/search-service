package com.search.dto;

public record SearchHit(
        Long id,
        String name,
        Long byteSize,
        Integer matchCount
) {
}
