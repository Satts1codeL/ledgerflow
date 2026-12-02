package com.ledgerflow.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RequestCorrelationFilterTest {

    private final RequestCorrelationFilter filter = new RequestCorrelationFilter();

    @AfterEach
    void cleanupMdc() {
        MDC.clear();
    }

    @Test
    void setsMdcAndResponseHeaderAndClearsMdcAfterSuccess() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/workspaces");
        request.addHeader(RequestCorrelationFilter.HEADER_NAME, "client-trace_01.a");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> observedMdc = new AtomicReference<>();

        FilterChain chain = (req, res) -> observedMdc.set(MDC.get(RequestCorrelationFilter.MDC_KEY));

        filter.doFilter(request, response, chain);

        assertThat(observedMdc.get()).isEqualTo("client-trace_01.a");
        assertThat(response.getHeader(RequestCorrelationFilter.HEADER_NAME)).isEqualTo("client-trace_01.a");
        assertThat(MDC.get(RequestCorrelationFilter.MDC_KEY)).isNull();
    }

    @Test
    void clearsRequestIdFromMdcWhenDownstreamThrowsAndPreservesOtherKeys() {
        MDC.put("otherKey", "keep-me");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/workspaces");
        request.addHeader(RequestCorrelationFilter.HEADER_NAME, "bad\nvalue");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> observedMdc = new AtomicReference<>();

        FilterChain throwingChain = (req, res) -> {
            observedMdc.set(MDC.get(RequestCorrelationFilter.MDC_KEY));
            throw new IllegalStateException("boom");
        };

        assertThatThrownBy(() -> filter.doFilter(request, response, throwingChain))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("boom");

        assertThat(observedMdc.get()).isNotBlank().isNotEqualTo("bad\nvalue");
        assertThat(UUID.fromString(observedMdc.get())).isNotNull();
        assertThat(response.getHeader(RequestCorrelationFilter.HEADER_NAME)).isEqualTo(observedMdc.get());
        assertThat(MDC.get(RequestCorrelationFilter.MDC_KEY)).isNull();
        assertThat(MDC.get("otherKey")).isEqualTo("keep-me");
    }
}
