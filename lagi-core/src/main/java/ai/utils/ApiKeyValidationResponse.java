package ai.utils;

import ai.common.pojo.Response;

final class ApiKeyValidationResponse {
    private ApiKeyValidationResponse() {
    }

    static boolean isSuccessfulLandingValidation(Response response) {
        return landingKeyState(response) == LandingKeyState.ACTIVE;
    }

    /**
     * The SaaS validation endpoint distinguishes a missing key from a known
     * LinkMind key that was disabled after its balance was exhausted. Keeping
     * that distinction lets the gateway reject the latter before it can be
     * mistaken for a provider-owned BYOK credential.
     */
    static LandingKeyState landingKeyState(Response response) {
        if (response == null || response.getStatus() == null) {
            return LandingKeyState.UNKNOWN;
        }
        if ("success".equalsIgnoreCase(response.getStatus())) {
            return LandingKeyState.ACTIVE;
        }
        if ("failed".equalsIgnoreCase(response.getStatus())) {
            return LandingKeyState.INACTIVE;
        }
        if ("not_found".equalsIgnoreCase(response.getStatus())) {
            return LandingKeyState.NOT_FOUND;
        }
        return LandingKeyState.UNKNOWN;
    }

    enum LandingKeyState {
        ACTIVE,
        INACTIVE,
        NOT_FOUND,
        UNKNOWN
    }
}
