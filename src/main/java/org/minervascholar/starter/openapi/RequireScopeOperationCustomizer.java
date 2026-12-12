package org.minervascholar.starter.openapi;

import io.swagger.v3.oas.models.Operation;
import java.util.List;
import org.minervascholar.starter.web.RequireScope;
import org.springdoc.core.customizers.GlobalOperationCustomizer;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;

public class RequireScopeOperationCustomizer implements GlobalOperationCustomizer {

    public static final String REQUIRED_SCOPES_EXTENSION = "x-required-scopes";

    @Override
    public Operation customize(Operation operation, HandlerMethod handlerMethod) {
        RequireScope requireScope = findRequireScope(handlerMethod);
        if (requireScope == null) {
            return operation;
        }
        List<String> scopes = List.of(requireScope.value());
        operation.addExtension(REQUIRED_SCOPES_EXTENSION, scopes);
        operation.setDescription(withScopes(operation.getDescription(), scopes));
        return operation;
    }

    private static RequireScope findRequireScope(HandlerMethod handlerMethod) {
        RequireScope onMethod = AnnotatedElementUtils.findMergedAnnotation(handlerMethod.getMethod(), RequireScope.class);
        return onMethod != null
                ? onMethod
                : AnnotatedElementUtils.findMergedAnnotation(handlerMethod.getBeanType(), RequireScope.class);
    }

    private static String withScopes(String description, List<String> scopes) {
        String scopesLine = "Escopos exigidos: " + String.join(", ", scopes.stream().map(scope -> "`" + scope + "`").toList()) + ".";
        return description == null || description.isBlank() ? scopesLine : description + "\n\n" + scopesLine;
    }
}
