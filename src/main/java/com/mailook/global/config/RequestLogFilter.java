package com.mailook.global.config;

import java.io.IOException;
import java.util.UUID;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import lombok.extern.slf4j.Slf4j;

@Component
@Slf4j
public class RequestLogFilter extends OncePerRequestFilter {
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        MDC.put("requestId", UUID.randomUUID().toString().substring(0, 8));
        MDC.put("methodSequence", "0");
        try {
            log.info("[requestId={}] {} {} 요청 시작", MDC.get("requestId"), request.getMethod(), request.getRequestURI());
            chain.doFilter(request, response);
        } finally {
            log.info("[requestId={}] 요청 종료 HTTP {}", MDC.get("requestId"), response.getStatus());
            MDC.remove("requestId");
            MDC.remove("methodSequence");
        }
    }
}
