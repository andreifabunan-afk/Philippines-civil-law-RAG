package com.civillaw.rag.config;

import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Protects /api/documents/** so only requests with the correct
 * X-Admin-Key header can upload documents. Users never see this endpoint.
 */
@Component
public class AdminAuthFilter implements Filter {

    @Value("${app.admin.api-key}")
    private String adminApiKey;

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        HttpServletRequest httpReq = (HttpServletRequest) request;

        if (httpReq.getRequestURI().startsWith("/api/documents") &&
                !httpReq.getRequestURI().equals("/api/documents/list")) {
            String key = httpReq.getHeader("X-Admin-Key");
            if (key == null || !key.equals(adminApiKey)) {
                HttpServletResponse httpRes = (HttpServletResponse) response;
                httpRes.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                httpRes.getWriter().write("{\"error\":\"Unauthorized\"}");
                return;
            }
        }

        chain.doFilter(request, response);
    }
}
