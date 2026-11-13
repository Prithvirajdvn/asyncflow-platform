package com.asyncflow.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.asyncflow.common.exception.ApiException;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;

class PageRequestsTest {

    private static final Set<String> ALLOWED = Set.of("title", "createdAt");

    @Test
    void buildsAPageWithTheRequestedSortAndAnIdTieBreakerInTheSameDirection() {
        Pageable pageable = PageRequests.of(2, 10, "title,desc", ALLOWED);

        assertThat(pageable.getPageNumber()).isEqualTo(2);
        assertThat(pageable.getPageSize()).isEqualTo(10);
        assertThat(pageable.getSort().getOrderFor("title").getDirection()).isEqualTo(Sort.Direction.DESC);
        assertThat(pageable.getSort().getOrderFor("id").getDirection()).isEqualTo(Sort.Direction.DESC);
    }

    @Test
    void theDirectionDefaultsToAscendingAndIsCaseInsensitive() {
        assertThat(PageRequests.of(0, 20, "title", ALLOWED).getSort().getOrderFor("title").getDirection())
                .isEqualTo(Sort.Direction.ASC);
        assertThat(PageRequests.of(0, 20, "title,DESC", ALLOWED).getSort().getOrderFor("title").getDirection())
                .isEqualTo(Sort.Direction.DESC);
    }

    @Test
    void theMaximumPageSizeIsAccepted() {
        assertThat(PageRequests.of(0, PageRequests.MAX_SIZE, "title", ALLOWED).getPageSize()).isEqualTo(100);
    }

    @Test
    void aNegativePageIsRejected() {
        assertBadRequest(() -> PageRequests.of(-1, 20, "title", ALLOWED), "page");
    }

    @Test
    void aPageSizeOutsideTheLimitsIsRejected() {
        assertBadRequest(() -> PageRequests.of(0, 0, "title", ALLOWED), "size");
        assertBadRequest(() -> PageRequests.of(0, 101, "title", ALLOWED), "size");
    }

    @Test
    void aSortFieldThatIsNotWhitelistedIsRejectedAndTheAllowedOnesAreListed() {
        assertBadRequest(() -> PageRequests.of(0, 20, "passwordHash,asc", ALLOWED), "[createdAt, title]");
    }

    @Test
    void aSortDirectionOtherThanAscOrDescIsRejected() {
        assertBadRequest(() -> PageRequests.of(0, 20, "title,sideways", ALLOWED), "direction");
    }

    private static void assertBadRequest(Runnable call, String messagePart) {
        assertThatThrownBy(call::run)
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.BAD_REQUEST)
                .hasMessageContaining(messagePart);
    }
}
