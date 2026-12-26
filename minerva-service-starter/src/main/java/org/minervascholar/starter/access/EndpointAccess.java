package org.minervascholar.starter.access;

import java.lang.reflect.AnnotatedElement;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.minervascholar.starter.web.PublicEndpoint;
import org.minervascholar.starter.web.RequireScope;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.method.HandlerMethod;

public record EndpointAccess(AccessRule access, List<String> scopes) {

    public static final EndpointAccess PUBLIC = new EndpointAccess(AccessRule.PUBLIC, List.of());
    public static final EndpointAccess AUTHENTICATED = new EndpointAccess(AccessRule.AUTHENTICATED, List.of());

    public EndpointAccess {
        scopes = List.copyOf(scopes);
    }

    public static EndpointAccess of(HandlerMethod handlerMethod) {
        Class<?> controller = handlerMethod.getBeanType();
        AnnotatedElement method = handlerMethod.getMethod();
        boolean isPublic = AnnotatedElementUtils.hasAnnotation(controller, PublicEndpoint.class)
                || AnnotatedElementUtils.hasAnnotation(method, PublicEndpoint.class);
        RequireScope controllerScopes = AnnotatedElementUtils.findMergedAnnotation(controller, RequireScope.class);
        RequireScope methodScopes = AnnotatedElementUtils.findMergedAnnotation(method, RequireScope.class);

        if (controllerScopes == null && methodScopes == null) {
            return isPublic ? PUBLIC : AUTHENTICATED;
        }
        if (isPublic) {
            throw new IllegalStateException(
                    "Endpoint " + handlerMethod.getShortLogMessage() + " declares both @PublicEndpoint and @RequireScope.");
        }

        Set<String> scopes = new LinkedHashSet<>();
        addScopes(scopes, controllerScopes, handlerMethod);
        addScopes(scopes, methodScopes, handlerMethod);
        return new EndpointAccess(AccessRule.SCOPES, List.copyOf(scopes));
    }

    private static void addScopes(Set<String> scopes, RequireScope requireScope, HandlerMethod handlerMethod) {
        if (requireScope == null) {
            return;
        }
        if (requireScope.value().length == 0) {
            throw invalidScopes(handlerMethod);
        }
        for (String scope : requireScope.value()) {
            if (!StringUtils.hasText(scope)) {
                throw invalidScopes(handlerMethod);
            }
            scopes.add(scope.trim());
        }
    }

    private static IllegalStateException invalidScopes(HandlerMethod handlerMethod) {
        return new IllegalStateException(
                "Endpoint " + handlerMethod.getShortLogMessage() + " declares @RequireScope with an empty scope.");
    }
}
