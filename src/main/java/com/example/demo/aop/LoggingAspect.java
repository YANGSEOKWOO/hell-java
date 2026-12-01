package com.example.demo.aop;

import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.stereotype.Component;

@Aspect
@Component
public class LoggingAspect {

    @Before("execution(* com.example.demo.service.BoardService.*(..))")
    public void logBefore(){
        System.out.println("[AOP] Servcie 메서드 실행 전");
    }
}
