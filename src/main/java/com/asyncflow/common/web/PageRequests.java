package com.asyncflow.common.web;

import com.asyncflow.common.exception.ApiException;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** Builds a validated Pageable from query parameters; only whitelisted sort fields are accepted. */
public final class PageRequests {

    public static final int MAX_SIZE = 100;

    private PageRequests() { }

    public static Pageable of(int page, int size, String sort, Set<String> allowedSortFields) {
        if (page < 0) {
            throw ApiException.badRequest("page must be 0 or greater");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw ApiException.badRequest("size must be between 1 and " + MAX_SIZE);
        }
        String[] parts = sort.split(",");
        String field = parts[0].trim();
        if (!allowedSortFields.contains(field)) {
            throw ApiException.badRequest("Cannot sort by '" + field + "'. Allowed: " + new TreeSet<>(allowedSortFields));
        }
        Sort.Direction direction = Sort.Direction.ASC;
        if (parts.length > 1) {
            String dir = parts[1].trim().toLowerCase(Locale.ROOT);
            if (dir.equals("desc")) {
                direction = Sort.Direction.DESC;
            } else if (!dir.equals("asc")) {
                throw ApiException.badRequest("Sort direction must be 'asc' or 'desc'");
            }
        }
        // The id tie-breaker (same direction as the main sort) keeps page boundaries stable
        // and keeps "newest first" correct when rows share the same timestamp.
        return PageRequest.of(page, size, Sort.by(direction, field).and(Sort.by(direction, "id")));
    }
}
