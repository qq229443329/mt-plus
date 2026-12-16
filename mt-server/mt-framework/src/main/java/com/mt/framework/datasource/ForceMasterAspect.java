package com.mt.framework.datasource;

import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;

/**
 * {@link ForceMaster} 切面：方法执行期间强制主库，结束后恢复。
 *
 * @author shang
 */
@Slf4j
@Aspect
@Component
public class ForceMasterAspect {

    @Around("@annotation(com.mt.framework.datasource.ForceMaster) "
            + "|| @within(com.mt.framework.datasource.ForceMaster)")
    public Object around(ProceedingJoinPoint joinPoint) throws Throwable {
        boolean previous = RwContext.isForceMaster();
        RwContext.forceMaster(true);
        try {
            return joinPoint.proceed();
        } finally {
            RwContext.forceMaster(previous);
        }
    }
}
