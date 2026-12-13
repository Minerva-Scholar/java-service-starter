package org.minervascholar.starter.openapi;

import io.swagger.v3.oas.models.Operation;
import java.util.ArrayList;
import java.util.List;
import org.minervascholar.starter.access.AccessRule;
import org.minervascholar.starter.access.EndpointAccess;
import org.springdoc.core.customizers.GlobalOperationCustomizer;
import org.springframework.web.method.HandlerMethod;

public class EndpointAccessOperationCustomizer implements GlobalOperationCustomizer {

    public static final String REQUIRED_SCOPES_EXTENSION = "x-required-scopes";

    @Override
    public Operation customize(Operation operation, HandlerMethod handlerMethod) {
        EndpointAccess access = EndpointAccess.of(handlerMethod);
        if (access.access() == AccessRule.PUBLIC) {
            operation.setSecurity(new ArrayList<>());
        } else if (access.access() == AccessRule.SCOPES) {
            operation.addExtension(REQUIRED_SCOPES_EXTENSION, access.scopes());
            operation.setDescription(withScopes(operation.getDescription(), access.scopes()));
        }
        return operation;
    }

    private static String withScopes(String description, List<String> scopes) {
        String scopesLine = "Escopos exigidos: " + String.join(", ", scopes.stream().map(scope -> "`" + scope + "`").toList()) + ".";
        return description == null || description.isBlank() ? scopesLine : description + "\n\n" + scopesLine;
    }
}
