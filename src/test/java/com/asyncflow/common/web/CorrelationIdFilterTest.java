package com.asyncflow.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.ServletException;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CorrelationIdFilterTest {

    private static final String UUID_PATTERN = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    @AfterEach
    void clearLoggingContext() {
        MDC.clear();
    }

    @Test
    void generatesAnIdWhenTheClientSendsNone() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> seenInsideTheRequest = new AtomicReference<>();

        filter.doFilter(new MockHttpServletRequest(), response,
                (req, res) -> seenInsideTheRequest.set(MDC.get(CorrelationIdFilter.MDC_KEY)));

        String id = response.getHeader(CorrelationIdFilter.HEADER);
        assertThat(id).matches(UUID_PATTERN);
        assertThat(seenInsideTheRequest.get()).isEqualTo(id);
        assertThat(MDC.get(CorrelationIdFilter.MDC_KEY)).isNull();
    }

    @Test
    void usesASafeIdSentByTheClient() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(CorrelationIdFilter.HEADER, "client-id_1.2");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> seenInsideTheRequest = new AtomicReference<>();

        filter.doFilter(request, response, (req, res) -> seenInsideTheRequest.set(MDC.get(CorrelationIdFilter.MDC_KEY)));

        assertThat(response.getHeader(CorrelationIdFilter.HEADER)).isEqualTo("client-id_1.2");
        assertThat(seenInsideTheRequest.get()).isEqualTo("client-id_1.2");
    }

    @Test
    void replacesAnUnsafeOrTooLongIdWithAGeneratedOne() throws Exception {
        for (String unsafe : new String[] {"has spaces!", "x".repeat(65), "<script>"}) {
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.addHeader(CorrelationIdFilter.HEADER, unsafe);
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(request, response, (req, res) -> { });

            assertThat(response.getHeader(CorrelationIdFilter.HEADER)).matches(UUID_PATTERN);
        }
    }

    @Test
    void clearsTheLoggingContextEvenWhenTheRequestFails() {
        assertThatThrownBy(() -> filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(),
                (req, res) -> {
                    throw new ServletException("request failed");
                }))
                .isInstanceOf(ServletException.class);

        assertThat(MDC.get(CorrelationIdFilter.MDC_KEY)).isNull();
    }
}
