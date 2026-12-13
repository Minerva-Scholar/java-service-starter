package org.minervascholar.starter.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.minervascholar.starter.web.PublicEndpoint;
import org.minervascholar.starter.web.RequireScope;
import org.springframework.web.method.HandlerMethod;

class EndpointAccessTest {

    private static final String SCOPE_READ = "demo:read";
    private static final String SCOPE_WRITE = "demo:write";
    private static final String SCOPE_ADMIN = "demo:admin";

    @Test
    void requiresOnlyLoginWithoutAnnotations() throws Exception {
        EndpointAccess access = EndpointAccess.of(handler(new PlainController(), "plain"));

        assertThat(access).isEqualTo(EndpointAccess.AUTHENTICATED);
    }

    @Test
    void readsPublicEndpointOnMethod() throws Exception {
        EndpointAccess access = EndpointAccess.of(handler(new PlainController(), "open"));

        assertThat(access).isEqualTo(EndpointAccess.PUBLIC);
    }

    @Test
    void readsPublicEndpointOnController() throws Exception {
        EndpointAccess access = EndpointAccess.of(handler(new PublicController(), "anything"));

        assertThat(access).isEqualTo(EndpointAccess.PUBLIC);
    }

    @Test
    void readsAllScopesDeclaredOnMethod() throws Exception {
        EndpointAccess access = EndpointAccess.of(handler(new PlainController(), "readAndWrite"));

        assertThat(access.access()).isEqualTo(AccessRule.SCOPES);
        assertThat(access.scopes()).containsExactly(SCOPE_READ, SCOPE_WRITE);
    }

    @Test
    void combinesControllerAndMethodScopes() throws Exception {
        EndpointAccess access = EndpointAccess.of(handler(new ScopedController(), "administer"));

        assertThat(access.access()).isEqualTo(AccessRule.SCOPES);
        assertThat(access.scopes()).containsExactly(SCOPE_READ, SCOPE_ADMIN);
    }

    @Test
    void inheritsControllerScopesWhenMethodHasNone() throws Exception {
        EndpointAccess access = EndpointAccess.of(handler(new ScopedController(), "read"));

        assertThat(access.scopes()).containsExactly(SCOPE_READ);
    }

    @Test
    void doesNotRepeatScopeDeclaredOnControllerAndMethod() throws Exception {
        EndpointAccess access = EndpointAccess.of(handler(new ScopedController(), "readAgain"));

        assertThat(access.scopes()).containsExactly(SCOPE_READ);
    }

    @Test
    void rejectsPublicEndpointWithScopesOnSameMethod() throws Exception {
        HandlerMethod handler = handler(new PlainController(), "contradictory");

        assertThatThrownBy(() -> EndpointAccess.of(handler))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("@PublicEndpoint")
                .hasMessageContaining("@RequireScope");
    }

    @Test
    void rejectsPublicEndpointInsideScopedController() throws Exception {
        HandlerMethod handler = handler(new ScopedController(), "open");

        assertThatThrownBy(() -> EndpointAccess.of(handler))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectsRequireScopeWithoutScopes() throws Exception {
        HandlerMethod handler = handler(new PlainController(), "empty");

        assertThatThrownBy(() -> EndpointAccess.of(handler))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("empty scope");
    }

    private static HandlerMethod handler(Object controller, String method) throws NoSuchMethodException {
        return new HandlerMethod(controller, controller.getClass().getDeclaredMethod(method));
    }

    static class PlainController {

        void plain() {
        }

        @PublicEndpoint
        void open() {
        }

        @RequireScope({SCOPE_READ, SCOPE_WRITE})
        void readAndWrite() {
        }

        @PublicEndpoint
        @RequireScope(SCOPE_READ)
        void contradictory() {
        }

        @RequireScope({})
        void empty() {
        }
    }

    @PublicEndpoint
    static class PublicController {

        void anything() {
        }
    }

    @RequireScope(SCOPE_READ)
    static class ScopedController {

        void read() {
        }

        @RequireScope(SCOPE_ADMIN)
        void administer() {
        }

        @RequireScope(SCOPE_READ)
        void readAgain() {
        }

        @PublicEndpoint
        void open() {
        }
    }
}
