package com.mailook.global.config;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import lombok.extern.slf4j.Slf4j;

/** 요청 안에서 Controller → Service → DAO 호출 순서를 기록한다. 인자와 반환값은 기록하지 않는다. */
@Aspect
@Component
@Slf4j
public class MethodExecutionLogAspect {
    private void write(String phase, String method) {
        int sequence = Integer.parseInt(MDC.get("methodSequence") == null ? "0" : MDC.get("methodSequence")) + 1;
        MDC.put("methodSequence", Integer.toString(sequence));
        log.info("[requestId={} #{}] {} {}", MDC.get("requestId"), sequence, phase, method);
    }

    @Around("execution(public * com.mailook..controller..*(..)) || execution(public * com.mailook..service..*(..)) || execution(public * com.mailook..dao..*(..))")
    public Object trace(ProceedingJoinPoint point) throws Throwable {
        if (MDC.get("requestId") == null) return point.proceed();
        String method = point.getSignature().getDeclaringTypeName() + "." + point.getSignature().getName();
        write("ENTER", method);
        try {
            Object result = point.proceed();
            write("EXIT", method);
            return result;
        } catch (Throwable error) {
            write("ERROR", method + " exception=" + error.getClass().getSimpleName());
            throw error;
        }
    }
}
