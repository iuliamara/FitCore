package com.fitcore.config;

import com.fitcore.controller.*;
import com.fitcore.dto.business.BusinessRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class BusinessWebConfiguration implements WebMvcConfigurer {
    private static final Set<Class<?>> BUSINESS = Set.of(AbonamentController.class, ClasaGroupController.class,
            RezervareController.class, ColaborareController.class, PlanAntrenamentController.class, com.fitcore.billing.BillingController.class);
    @Override public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                if (!(handler instanceof HandlerMethod method) || !BUSINESS.contains(method.getBeanType())) return true;
                request.getParameterMap().forEach((field, values) -> {
                    if (method.getBeanType() == ClasaGroupController.class && "GET".equals(request.getMethod())
                            && "trainerId".equals(field)) {
                        if (values.length != 1) throw new BusinessRequest.InvalidRequestException();
                    } else BusinessRequest.rejectField(field);
                });
                return true;
            }
        });
    }
}
