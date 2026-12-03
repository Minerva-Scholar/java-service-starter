package org.minervascholar.starter.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

public class RequireScopeInterceptor implements HandlerInterceptor {

    private final RequestContextExtractor requestContextExtractor;

    public RequireScopeInterceptor(RequestContextExtractor requestContextExtractor) {
        this.requestContextExtractor = requestContextExtractor;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }

        RequireScope requireScope = resolveAnnotation(handlerMethod);
        if (requireScope == null) {
            return true;
        }

        RequestContext context = requestContextExtractor.extract(request);
        for (String scope : requireScope.value()) {
            if (!context.hasScope(scope)) {
                throw new ForbiddenScopeException(scope);
            }
        }
        return true;
    }

    private RequireScope resolveAnnotation(HandlerMethod handlerMethod) {
        RequireScope methodAnnotation = handlerMethod.getMethodAnnotation(RequireScope.class);
        if (methodAnnotation != null) {
            return methodAnnotation;
        }
        return AnnotationUtils.findAnnotation(handlerMethod.getBeanType(), RequireScope.class);
    }
}
