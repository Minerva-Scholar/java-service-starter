package org.minervascholar.starter.access;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;

public class AccessPolicyProvider {

    private static final String INTERNAL_SEGMENT = "/internal/";
    private static final String SPRINGDOC_PACKAGE = "org.springdoc";
    private static final String GET = RequestMethod.GET.name();
    private static final Comparator<AccessPolicyEndpoint> ENDPOINT_ORDER =
            Comparator.comparing(AccessPolicyEndpoint::path).thenComparing(AccessPolicyEndpoint::method);

    private final AccessPolicy policy;

    public AccessPolicyProvider(String service, Map<RequestMappingInfo, HandlerMethod> handlerMethods, boolean docsPublic) {
        this.policy = new AccessPolicy(service, endpoints(service, handlerMethods, docsPublic));
    }

    public AccessPolicy policy() {
        return policy;
    }

    private static List<AccessPolicyEndpoint> endpoints(
            String service,
            Map<RequestMappingInfo, HandlerMethod> handlerMethods,
            boolean docsPublic
    ) {
        String prefix = "/" + service + "/";
        Map<String, AccessPolicyEndpoint> endpoints = new LinkedHashMap<>();

        handlerMethods.forEach((mapping, handlerMethod) -> {
            if (isSpringdoc(handlerMethod)) {
                return;
            }
            EndpointAccess access = EndpointAccess.of(handlerMethod);
            for (String path : mapping.getPatternValues()) {
                if (path.startsWith(prefix) && !path.contains(INTERNAL_SEGMENT)) {
                    for (String method : methods(mapping)) {
                        merge(endpoints, endpoint(method, path, access));
                    }
                }
            }
        });

        put(endpoints, endpoint(GET, prefix + "health", EndpointAccess.PUBLIC));
        if (docsPublic) {
            put(endpoints, endpoint(GET, prefix + "docs/**", EndpointAccess.PUBLIC));
        }
        return endpoints.values().stream().sorted(ENDPOINT_ORDER).toList();
    }

    private static boolean isSpringdoc(HandlerMethod handlerMethod) {
        return handlerMethod.getBeanType().getPackageName().startsWith(SPRINGDOC_PACKAGE);
    }

    private static List<String> methods(RequestMappingInfo mapping) {
        Set<RequestMethod> methods = mapping.getMethodsCondition().getMethods();
        if (methods.isEmpty()) {
            return List.of(AccessPolicyEndpoint.ANY_METHOD);
        }
        return methods.stream().map(RequestMethod::name).sorted().toList();
    }

    private static AccessPolicyEndpoint endpoint(String method, String path, EndpointAccess access) {
        return new AccessPolicyEndpoint(method, path, access.access(), access.scopes());
    }

    private static void merge(Map<String, AccessPolicyEndpoint> endpoints, AccessPolicyEndpoint endpoint) {
        AccessPolicyEndpoint existing = endpoints.putIfAbsent(key(endpoint), endpoint);
        if (existing != null && !existing.equals(endpoint)) {
            throw new IllegalStateException("Endpoints mapped to " + key(endpoint) + " declare different access rules.");
        }
    }

    private static void put(Map<String, AccessPolicyEndpoint> endpoints, AccessPolicyEndpoint endpoint) {
        endpoints.put(key(endpoint), endpoint);
    }

    private static String key(AccessPolicyEndpoint endpoint) {
        return endpoint.method() + " " + endpoint.path();
    }
}
