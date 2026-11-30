package com.carecircle.demo;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * GET /api/demo (public): the demo login, so the login page can offer "Try the demo".
 * Says {"enabled": false} when the demo isn't set up (e.g. local development).
 */
@RestController
class DemoController {

    record DemoInfo(boolean enabled, String email, String password) {
    }

    private final boolean enabled;

    DemoController(@Value("${carecircle.demo.enabled:false}") boolean enabled) {
        this.enabled = enabled;
    }

    @GetMapping("/api/demo")
    DemoInfo demo() {
        return enabled ? new DemoInfo(true, DemoAccounts.SARA_EMAIL, DemoAccounts.PASSWORD)
                : new DemoInfo(false, null, null);
    }
}
