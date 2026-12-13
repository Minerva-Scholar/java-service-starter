package org.minervascholar.starter.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.minervascholar.starter.web.PublicEndpoint;
import org.minervascholar.starter.web.RequireScope;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;

class AccessPolicyProviderTest {

    private static final String SERVICE = "demo";
    private static final String SCOPE_READ = "demo:read";
    private static final String SCOPE_WRITE = "demo:write";
    private static final String GET = "GET";
    private static final String POST = "POST";
    private static final String ANY = AccessPolicyEndpoint.ANY_METHOD;
    private static final String ITEM_PATH = "/demo/v1/items/{id}";
    private static final String ME_PATH = "/demo/v1/me";
    private static final String FORMS_PATH = "/demo/v1/forms";
    private static final String ANY_METHOD_PATH = "/demo/v1/any/**";
    private static final String INTERNAL_PATH = "/demo/v1/internal/sync";
    private static final String OTHER_SERVICE_PATH = "/other/v1/items";
    private static final String LOGIN_PATH = "/demo/v1/login";
    private static final String HEALTH_PATH = "/demo/health";
    private static final String DOCS_PATH = "/demo/docs/**";
    private static final String CONFLICT_PARAM = "mode=full";

    private final SampleController controller = new SampleController();

    @Test
    void listsEveryServiceEndpointWithItsRuleSortedByPathAndMethod() throws Exception {
        Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();
        handlers.put(mapping(ITEM_PATH, RequestMethod.GET), handler("item"));
        handlers.put(mapping(ME_PATH, RequestMethod.GET), handler("me"));
        handlers.put(mapping(FORMS_PATH, RequestMethod.POST, RequestMethod.GET), handler("forms"));
        handlers.put(mapping(ANY_METHOD_PATH), handler("me"));
        handlers.put(mapping(LOGIN_PATH, RequestMethod.POST), handler("login"));

        AccessPolicy policy = new AccessPolicyProvider(SERVICE, handlers, false).policy();

        assertThat(policy.service()).isEqualTo(SERVICE);
        assertThat(policy.endpoints()).containsExactly(
                new AccessPolicyEndpoint(GET, HEALTH_PATH, AccessRule.PUBLIC, List.of()),
                new AccessPolicyEndpoint(ANY, ANY_METHOD_PATH, AccessRule.AUTHENTICATED, List.of()),
                new AccessPolicyEndpoint(GET, FORMS_PATH, AccessRule.SCOPES, List.of(SCOPE_READ, SCOPE_WRITE)),
                new AccessPolicyEndpoint(POST, FORMS_PATH, AccessRule.SCOPES, List.of(SCOPE_READ, SCOPE_WRITE)),
                new AccessPolicyEndpoint(GET, ITEM_PATH, AccessRule.SCOPES, List.of(SCOPE_READ)),
                new AccessPolicyEndpoint(POST, LOGIN_PATH, AccessRule.PUBLIC, List.of()),
                new AccessPolicyEndpoint(GET, ME_PATH, AccessRule.AUTHENTICATED, List.of()));
    }

    @Test
    void leavesOutInternalAndOtherServicePaths() throws Exception {
        Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();
        handlers.put(mapping(INTERNAL_PATH, RequestMethod.GET), handler("me"));
        handlers.put(mapping(OTHER_SERVICE_PATH, RequestMethod.GET), handler("me"));

        AccessPolicy policy = new AccessPolicyProvider(SERVICE, handlers, false).policy();

        assertThat(policy.endpoints()).extracting(AccessPolicyEndpoint::path).containsExactly(HEALTH_PATH);
    }

    @Test
    void publishesServiceHealthEndpointAsPublic() throws Exception {
        Map<RequestMappingInfo, HandlerMethod> handlers = Map.of(mapping(HEALTH_PATH, RequestMethod.GET), handler("me"));

        AccessPolicy policy = new AccessPolicyProvider(SERVICE, handlers, false).policy();

        assertThat(policy.endpoints()).containsExactly(
                new AccessPolicyEndpoint(GET, HEALTH_PATH, AccessRule.PUBLIC, List.of()));
    }

    @Test
    void publishesDocsAsPublicOnlyWhenRequested() {
        AccessPolicy withDocs = new AccessPolicyProvider(SERVICE, Map.of(), true).policy();
        AccessPolicy withoutDocs = new AccessPolicyProvider(SERVICE, Map.of(), false).policy();

        assertThat(withDocs.endpoints()).contains(new AccessPolicyEndpoint(GET, DOCS_PATH, AccessRule.PUBLIC, List.of()));
        assertThat(withoutDocs.endpoints()).extracting(AccessPolicyEndpoint::path).doesNotContain(DOCS_PATH);
    }

    @Test
    void rejectsDifferentRulesForSameMethodAndPath() throws Exception {
        Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();
        handlers.put(mapping(ME_PATH, RequestMethod.GET), handler("me"));
        handlers.put(RequestMappingInfo.paths(ME_PATH).methods(RequestMethod.GET).params(CONFLICT_PARAM).build(),
                handler("item"));

        assertThatThrownBy(() -> new AccessPolicyProvider(SERVICE, handlers, false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(GET + " " + ME_PATH);
    }

    @Test
    void rejectsContradictoryEndpointEvenOutsideServicePrefix() throws Exception {
        Map<RequestMappingInfo, HandlerMethod> handlers = Map.of(
                mapping(INTERNAL_PATH, RequestMethod.GET), handler("contradictory"));

        assertThatThrownBy(() -> new AccessPolicyProvider(SERVICE, handlers, false))
                .isInstanceOf(IllegalStateException.class);
    }

    private static RequestMappingInfo mapping(String path, RequestMethod... methods) {
        return RequestMappingInfo.paths(path).methods(methods).build();
    }

    private HandlerMethod handler(String method) throws NoSuchMethodException {
        return new HandlerMethod(controller, SampleController.class.getDeclaredMethod(method));
    }

    static class SampleController {

        @RequireScope(SCOPE_READ)
        void item() {
        }

        void me() {
        }

        @RequireScope({SCOPE_READ, SCOPE_WRITE})
        void forms() {
        }

        @PublicEndpoint
        void login() {
        }

        @PublicEndpoint
        @RequireScope(SCOPE_READ)
        void contradictory() {
        }
    }
}
