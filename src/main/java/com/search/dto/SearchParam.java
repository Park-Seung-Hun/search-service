package com.search.dto;

import java.util.List;

public record SearchParam(
        List<String> keywords,
        boolean caseSensitive,
        boolean exactWord,
        boolean useRegex,
        SortBy sortBy,
        int page,
        int size
) {
    public enum SortBy {SIZE, NAME, MATCH_COUNT}
}
