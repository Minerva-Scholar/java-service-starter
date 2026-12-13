package org.minervascholar.starter.access;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AccessPolicyController {

    public static final String PATH = "/${spring.application.name}/internal/access-policy";

    private final AccessPolicyProvider accessPolicyProvider;

    public AccessPolicyController(AccessPolicyProvider accessPolicyProvider) {
        this.accessPolicyProvider = accessPolicyProvider;
    }

    @GetMapping(PATH)
    public AccessPolicy accessPolicy() {
        return accessPolicyProvider.policy();
    }
}
